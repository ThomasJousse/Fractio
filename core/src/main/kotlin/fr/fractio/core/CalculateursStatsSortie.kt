package fr.fractio.core

import kotlin.math.abs
import kotlin.math.roundToInt

/** Suivi de l'altitude lissée (EMA + hystérésis) et du dénivelé cumulé pendant une sortie. */
internal class SuiviDenivele(etatInitial: EtatStatsSortie? = null) {
    var altitudeLissee: Double? = etatInitial?.altitudeLissee
        private set
    var altitudeReference: Double? = etatInitial?.altitudeReference
        private set
    var denivelePositif: Double = etatInitial?.denivelePositif?.coerceAtLeast(0.0) ?: 0.0
        private set
    var deniveleNegatif: Double = etatInitial?.deniveleNegatif?.coerceAtLeast(0.0) ?: 0.0
        private set
    var altitudeDebutKm: Double? = etatInitial?.altitudeDebutKm
        private set

    fun mettreAJour(altitudeMetres: Double?, precisionMetres: Float) {
        if (altitudeMetres == null || !altitudeMetres.isFinite() || precisionMetres > PRECISION_ALTITUDE_MAX_M) return
        val precLissee = altitudeLissee
        val nouvelleLissee = if (precLissee == null) altitudeMetres else precLissee * 0.75 + altitudeMetres * 0.25
        altitudeLissee = nouvelleLissee
        val ref = altitudeReference
        if (ref == null) {
            altitudeReference = nouvelleLissee
            altitudeDebutKm = nouvelleLissee
        } else {
            val delta = nouvelleLissee - ref
            if (abs(delta) >= SEUIL_DENIVELE_M) {
                if (delta > 0) denivelePositif += delta else deniveleNegatif += -delta
                altitudeReference = nouvelleLissee
            }
        }
    }

    /** Calcule le dénivelé du kilomètre qui vient de se terminer et mémorise la nouvelle altitude de référence. */
    fun consommerDeniveleKm(): Int? {
        val altActuelle = altitudeLissee
        val altDeb = altitudeDebutKm
        val dAlt = if (altActuelle != null && altDeb != null) (altActuelle - altDeb).roundToInt() else null
        altitudeDebutKm = altActuelle
        return dAlt
    }

    companion object {
        private const val PRECISION_ALTITUDE_MAX_M = 20f
        private const val SEUIL_DENIVELE_M = 4.0
    }
}

/** Suivi par fenêtre glissante de la pointe de vitesse réaliste (filtre les pics GPS ponctuels). */
internal class SuiviPointeVitesse(vitesseInitialeKmh: Double? = null) {
    private data class SegmentGlissant(val distanceM: Double, val dureeS: Double)

    private val fenetre = ArrayDeque<SegmentGlissant>()

    var vitesseMaxKmh: Double? = vitesseInitialeKmh
        private set

    fun enregistrerSegment(distanceM: Double, dureeS: Double) {
        fenetre.addLast(SegmentGlissant(distanceM, dureeS))
        var sumT = fenetre.sumOf { it.dureeS }
        while (fenetre.size > 1 && sumT - fenetre.first().dureeS >= FENETRE_POINTE_S) {
            sumT -= fenetre.removeFirst().dureeS
        }
        val sumD = fenetre.sumOf { it.distanceM }
        if (sumT >= FENETRE_POINTE_S && sumD >= DISTANCE_MIN_POINTE_M) {
            val vKmh = (sumD / sumT) * 3.6
            if (vKmh <= VITESSE_MAX_AFFICHEE_KMH) {
                val actuelle = vitesseMaxKmh
                if (actuelle == null || vKmh > actuelle) vitesseMaxKmh = vKmh
            }
        }
    }

    companion object {
        private const val VITESSE_MAX_AFFICHEE_KMH = 26.0
        private const val FENETRE_POINTE_S = 12.0
        private const val DISTANCE_MIN_POINTE_M = 25.0
    }
}

internal data class ResultatAlluresProgramme(
    val etapesTerminees: Int,
    val parAllure: List<StatAllure>,
)

/** Calcule le nombre d'étapes achevées et la répartition par allure (programme + mesures GPS). */
internal fun calculerStatsAllures(
    programme: Programme,
    dureeEffective: Int,
    complete: Boolean,
    distParAllure: Map<Allure, Double>,
    tempsGpsParAllure: Map<Allure, Double>,
): ResultatAlluresProgramme {
    val tempsProgrammeParAllure = LinkedHashMap<Allure, Int>()
    var etapesTerminees = 0
    for (e in programme.etapes) {
        if (complete || dureeEffective >= e.finSecondes) {
            etapesTerminees++
            tempsProgrammeParAllure[e.allure] = (tempsProgrammeParAllure[e.allure] ?: 0) + e.dureeSecondes
        } else if (dureeEffective > e.debutSecondes) {
            val partiel = dureeEffective - e.debutSecondes
            tempsProgrammeParAllure[e.allure] = (tempsProgrammeParAllure[e.allure] ?: 0) + partiel
        }
    }

    val parAllure = Allure.entries.mapNotNull { allure ->
        val duree = tempsProgrammeParAllure[allure] ?: return@mapNotNull null
        if (duree <= 0) return@mapNotNull null
        val dGps = distParAllure[allure]
        val tGps = tempsGpsParAllure[allure]
        val distM = dGps?.takeIf { it >= 25.0 }?.roundToInt()
        val vit = if (dGps != null && tGps != null && tGps >= 15.0 && dGps >= 25.0) {
            ((dGps / tGps) * 3.6 * 10.0).roundToInt() / 10.0
        } else {
            null
        }
        StatAllure(allure = allure, dureeSecondes = duree, distanceMetres = distM, vitesseKmh = vit)
    }
    return ResultatAlluresProgramme(etapesTerminees = etapesTerminees, parAllure = parAllure)
}
