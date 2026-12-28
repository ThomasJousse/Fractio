package fr.fractio.core

import kotlinx.serialization.Serializable

/**
 * Vitesses estimées (en km/h) pour chacune des 5 allures Fractio.
 * Sert à convertir une séance minutée en distance de boucle cible, et s'affine
 * automatiquement au fil des sorties GPS réelles.
 */
@Serializable
data class ProfilVitesses(
    val kmh: Map<Allure, Double> = DEFAUT,
) {
    fun vitesseKmh(allure: Allure): Double =
        (kmh[allure] ?: DEFAUT.getValue(allure)).coerceIn(VITESSE_MIN_KMH, VITESSE_MAX_KMH)

    fun vitesseMs(allure: Allure): Double = vitesseKmh(allure) / 3.6

    fun avecVitesse(allure: Allure, nouvelleKmh: Double): ProfilVitesses =
        copy(kmh = kmh + (allure to nouvelleKmh.coerceIn(VITESSE_MIN_KMH, VITESSE_MAX_KMH)))

    /**
     * Distance totale estimée (en mètres) pour parcourir les étapes restantes de [etapes]
     * à partir de [depuisSecondes] (compté depuis le début de la séance).
     */
    fun distanceEstimeeMetres(etapes: List<EtapePlanifiee>, depuisSecondes: Int = 0): Double {
        var total = 0.0
        for (e in etapes) {
            if (e.finSecondes <= depuisSecondes) continue
            val debutEffectif = maxOf(e.debutSecondes, depuisSecondes)
            val duree = (e.finSecondes - debutEffectif).coerceAtLeast(0)
            total += duree * vitesseMs(e.allure)
        }
        return total
    }

    /**
     * Met à jour progressivement le profil avec les vitesses réellement observées (en km/h)
     * par moyenne glissante pondérée ([poidsNouveau] = 0,25 par défaut).
     */
    fun calibrer(observeesKmh: Map<Allure, Double>, poidsNouveau: Double = 0.25): ProfilVitesses {
        if (observeesKmh.isEmpty()) return this
        val p = poidsNouveau.coerceIn(0.05, 0.5)
        val maj = kmh.toMutableMap()
        for ((allure, mesure) in observeesKmh) {
            val bornes = bornesPlausibles(allure)
            if (mesure !in bornes) continue
            val actuelle = vitesseKmh(allure)
            val lissee = ((1.0 - p) * actuelle + p * mesure)
            // Arrondi au dixième de km/h pour garder des valeurs propres à l'écran.
            maj[allure] = kotlin.math.round(lissee * 10.0) / 10.0
        }
        return copy(kmh = maj)
    }

    companion object {
        const val VITESSE_MIN_KMH = 2.0
        const val VITESSE_MAX_KMH = 25.0

        /** Valeurs par défaut adaptées d'un profil débutant. */
        val DEFAUT: Map<Allure, Double> = mapOf(
            Allure.MARCHE to 5.0,
            Allure.FOOTING to 8.0,
            Allure.TEMPO to 9.5,
            Allure.VITE to 11.0,
            Allure.SPRINT to 13.0,
        )

        fun bornesPlausibles(allure: Allure): ClosedFloatingPointRange<Double> = when (allure) {
            Allure.MARCHE -> 2.5..8.0
            Allure.FOOTING -> 5.0..15.0
            Allure.TEMPO -> 6.5..18.0
            Allure.VITE -> 7.5..22.0
            Allure.SPRINT -> 9.0..25.0
        }
    }
}

/** Instantané sérialisable de [AccumulateurCalibration] pour reprendre une sortie sans perte. */
@Serializable
data class EtatCalibration(
    val distanceParAllure: Map<Allure, Double> = emptyMap(),
    val tempsParAllure: Map<Allure, Double> = emptyMap(),
)

/**
 * Accumule pendant une sortie les segments GPS propres par allure afin de calibrer
 * [ProfilVitesses] en fin de sortie sans être biaisé par un feu rouge ou un saut GPS.
 */
class AccumulateurCalibration(etatInitial: EtatCalibration? = null) {
    private val distanceParAllure = mutableMapOf<Allure, Double>()
    private val tempsParAllure = mutableMapOf<Allure, Double>()

    init {
        if (etatInitial != null) {
            distanceParAllure.putAll(etatInitial.distanceParAllure)
            tempsParAllure.putAll(etatInitial.tempsParAllure)
        }
    }

    fun exporterEtat(): EtatCalibration = EtatCalibration(
        distanceParAllure = distanceParAllure.toMap(),
        tempsParAllure = tempsParAllure.toMap(),
    )

    fun enregistrerSegment(allure: Allure, distanceMetres: Double, dureeSecondes: Double, precisionMetres: Float) {
        if (precisionMetres > PRECISION_MAX_M) return
        if (dureeSecondes < 1.0 || dureeSecondes > 20.0) return
        val vitesseKmh = (distanceMetres / dureeSecondes) * 3.6
        if (vitesseKmh !in ProfilVitesses.bornesPlausibles(allure)) return
        distanceParAllure[allure] = (distanceParAllure[allure] ?: 0.0) + distanceMetres
        tempsParAllure[allure] = (tempsParAllure[allure] ?: 0.0) + dureeSecondes
    }

    /** Retourne les vitesses moyennes (km/h) pour les allures ayant au moins [dureeMinSecondes] propres. */
    fun vitessesObservees(dureeMinSecondes: Double = 45.0): Map<Allure, Double> = buildMap {
        for ((allure, temps) in tempsParAllure) {
            if (temps >= dureeMinSecondes) {
                val d = distanceParAllure[allure] ?: continue
                put(allure, (d / temps) * 3.6)
            }
        }
    }

    companion object {
        private const val PRECISION_MAX_M = 20f
    }
}
