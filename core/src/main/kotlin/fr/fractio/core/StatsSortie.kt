package fr.fractio.core

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Temps (et éventuellement distance/vitesse GPS) passé dans une allure lors d'une sortie. */
@Serializable
data class StatAllure(
    val allure: Allure,
    val dureeSecondes: Int,
    val distanceMetres: Int? = null,
    val vitesseKmh: Double? = null,
)

/** Temps, vitesse et dénivelé observés sur un kilomètre complet de la sortie. */
@Serializable
data class PassageKm(
    val numero: Int,
    val dureeSecondes: Int,
    val vitesseKmh: Double,
    val deniveleMetres: Int? = null,
)

/** Ensemble des statistiques détaillées d'une sortie du journal. */
@Serializable
data class StatsSortie(
    val dureePrevueSecondes: Int,
    val etapesTerminees: Int,
    val etapesTotales: Int,
    val parAllure: List<StatAllure> = emptyList(),
    val vitesseMaxKmh: Double? = null,
    val denivelePositifMetres: Int? = null,
    val deniveleNegatifMetres: Int? = null,
    val kilometres: List<PassageKm> = emptyList(),
    val caloriesEstimees: Int? = null,
    val trace: List<PointGps> = emptyList(),
    val avecGuidageGps: Boolean = false,
    val recalculsGps: Int = 0,
    val parcoursGuide: ParcoursBoucle? = null,
)

/** Calculs et formatages dérivés pour afficher les stats d'une sortie (y compris anciennes sorties sans StatsSortie). */
object FormateurStats {

    private const val POIDS_REFERENCE_KG = 70.0

    fun vitesseMoyenneKmh(distanceMetres: Int?, dureeSecondes: Int): Double? {
        if (distanceMetres == null || distanceMetres < 50 || dureeSecondes < 10) return null
        return (distanceMetres.toDouble() / dureeSecondes) * 3.6
    }

    fun formaterVitesse(kmh: Double): String =
        String.format(Locale.FRANCE, "%.1f km/h", kmh)

    /** Formate une vitesse en allure « 5:14 /km ». */
    fun formaterAllure(kmh: Double): String? {
        if (kmh < 1.5 || kmh > 40.0) return null
        val secParKm = (3600.0 / kmh).roundToInt()
        val m = secParKm / 60
        val s = secParKm % 60
        return String.format(Locale.FRANCE, "%d:%02d /km", m, s)
    }

    fun formaterAllureDepuisDistance(distanceMetres: Int?, dureeSecondes: Int): String? {
        val v = vitesseMoyenneKmh(distanceMetres, dureeSecondes) ?: return null
        return formaterAllure(v)
    }

    fun formaterAllureKm(dureeSecondes: Int): String {
        val s = dureeSecondes.coerceAtLeast(1)
        val m = s / 60
        val r = s % 60
        return String.format(Locale.FRANCE, "%d:%02d /km", m, r)
    }

    fun pourcentageAccompli(dureeSecondes: Int, dureePrevueSecondes: Int, terminee: Boolean): Int {
        if (terminee) return 100
        if (dureePrevueSecondes <= 0) return 0
        return ((dureeSecondes.toDouble() / dureePrevueSecondes) * 100.0).roundToInt().coerceIn(0, 100)
    }

    /** Estimation indicative des kilocalories dépensées (base 70 kg). */
    fun estimerCalories(
        distanceMetres: Int?,
        dureeSecondes: Int,
        parAllure: List<StatAllure> = emptyList(),
        denivelePositifMetres: Int? = null,
    ): Int? {
        if (dureeSecondes < 30) return null
        if (distanceMetres != null && distanceMetres >= 200) {
            val km = distanceMetres / 1000.0
            val bonusDenivele = (denivelePositifMetres ?: 0).coerceAtLeast(0) * 0.12
            return (km * POIDS_REFERENCE_KG * 0.98 + bonusDenivele).roundToInt().coerceAtLeast(1)
        }
        val kcal = if (parAllure.isNotEmpty()) {
            parAllure.sumOf { metAllure(it.allure) * POIDS_REFERENCE_KG * (it.dureeSecondes / 3600.0) }
        } else {
            8.0 * POIDS_REFERENCE_KG * (dureeSecondes / 3600.0)
        }
        return kcal.roundToInt().coerceAtLeast(1)
    }

    private fun metAllure(allure: Allure): Double = when (allure) {
        Allure.MARCHE -> 3.8
        Allure.FOOTING -> 8.3
        Allure.TEMPO -> 10.2
        Allure.VITE -> 11.8
        Allure.SPRINT -> 13.8
    }
}

/** Instantané sérialisable de [AccumulateurStatsSortie] pour reprendre une sortie sans perte. */
@Serializable
data class EtatStatsSortie(
    val distanceTotaleM: Double = 0.0,
    val vitesseMaxKmh: Double? = null,
    val altitudeLissee: Double? = null,
    val altitudeReference: Double? = null,
    val denivelePositif: Double = 0.0,
    val deniveleNegatif: Double = 0.0,
    val altitudeDebutKm: Double? = null,
    val prochainKm: Int = 1,
    val tempsDebutKmS: Double = 0.0,
    val kilometres: List<PassageKm> = emptyList(),
    val distParAllure: Map<Allure, Double> = emptyMap(),
    val tempsGpsParAllure: Map<Allure, Double> = emptyMap(),
    val pointsTrace: List<PointGps> = emptyList(),
    val recalculsGps: Int = 0,
)

/**
 * Accumule en direct toutes les métriques d'une sortie (distance GPS, pointe de vitesse lissée,
 * dénivelé filtré, passages au kilomètre, vitesse par allure et tracé simplifié).
 */
class AccumulateurStatsSortie(
    private val programme: Programme,
    private val avecGuidageGps: Boolean,
    etatInitial: EtatStatsSortie? = null,
) {
    private data class SegmentGlissant(val distanceM: Double, val dureeS: Double)

    private var dernierPoint: PointGps? = null
    private var dernierInstantMs: Long = -1L
    private var dernierEcouleSeanceS: Double = -1.0
    private var distanceTotaleM: Double = 0.0

    // Fenêtre glissante pour une vitesse max réaliste (sans pic GPS ponctuel)
    private val fenetreVitesse = ArrayDeque<SegmentGlissant>()
    private var vitesseMaxKmh: Double? = null

    // Altitude lissée par EMA + hystérésis pour éliminer le bruit barométrique/GPS
    private var altitudeLissee: Double? = null
    private var altitudeReference: Double? = null
    private var denivelePositif: Double = 0.0
    private var deniveleNegatif: Double = 0.0
    private var altitudeDebutKm: Double? = null

    // Passages par kilomètre
    private var prochainKm = 1
    private var tempsDebutKmS: Double = 0.0
    private val kilometres = mutableListOf<PassageKm>()

    // Métriques GPS par allure
    private val distParAllure = mutableMapOf<Allure, Double>()
    private val tempsGpsParAllure = mutableMapOf<Allure, Double>()

    // Tracé simplifié pour l'aperçu dans le journal
    private val pointsTrace = mutableListOf<PointGps>()
    private var recalculsGps = 0

    init {
        if (etatInitial != null) {
            distanceTotaleM = etatInitial.distanceTotaleM.coerceAtLeast(0.0)
            vitesseMaxKmh = etatInitial.vitesseMaxKmh
            altitudeLissee = etatInitial.altitudeLissee
            altitudeReference = etatInitial.altitudeReference
            denivelePositif = etatInitial.denivelePositif.coerceAtLeast(0.0)
            deniveleNegatif = etatInitial.deniveleNegatif.coerceAtLeast(0.0)
            altitudeDebutKm = etatInitial.altitudeDebutKm
            prochainKm = etatInitial.prochainKm.coerceAtLeast(1)
            tempsDebutKmS = etatInitial.tempsDebutKmS.coerceAtLeast(0.0)
            kilometres.addAll(etatInitial.kilometres)
            distParAllure.putAll(etatInitial.distParAllure)
            tempsGpsParAllure.putAll(etatInitial.tempsGpsParAllure)
            pointsTrace.addAll(etatInitial.pointsTrace)
            recalculsGps = etatInitial.recalculsGps.coerceAtLeast(0)
        }
    }

    val distanceParcourueMetres: Int get() = distanceTotaleM.roundToInt()

    fun exporterEtat(): EtatStatsSortie = EtatStatsSortie(
        distanceTotaleM = distanceTotaleM,
        vitesseMaxKmh = vitesseMaxKmh,
        altitudeLissee = altitudeLissee,
        altitudeReference = altitudeReference,
        denivelePositif = denivelePositif,
        deniveleNegatif = deniveleNegatif,
        altitudeDebutKm = altitudeDebutKm,
        prochainKm = prochainKm,
        tempsDebutKmS = tempsDebutKmS,
        kilometres = kilometres.toList(),
        distParAllure = distParAllure.toMap(),
        tempsGpsParAllure = tempsGpsParAllure.toMap(),
        pointsTrace = simplifierTrace(pointsTrace, MAX_POINTS_REPRISE),
        recalculsGps = recalculsGps,
    )

    fun enregistrerRecalcul() {
        recalculsGps++
    }

    fun enregistrerPoint(
        point: PointGps,
        precisionMetres: Float,
        altitudeMetres: Double?,
        instantElapsedMs: Long,
        ecouleSeanceSecondes: Double,
        allureCourante: Allure?,
    ) {
        if (ecouleSeanceSecondes < 0.0 || precisionMetres > PRECISION_MAX_M) return

        // Altitude lissée (EMA + seuil 4 m)
        if (altitudeMetres != null && precisionMetres <= PRECISION_ALTITUDE_MAX_M) {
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

        // Tracé simplifié (1 point tous les >= 20 m)
        val dernierTrace = pointsTrace.lastOrNull()
        if (dernierTrace == null || GeometrieGps.distanceMetres(dernierTrace, point) >= PAS_TRACE_M) {
            pointsTrace.add(point)
        }

        val prec = dernierPoint
        if (prec == null || dernierInstantMs < 0L) {
            dernierPoint = point
            dernierInstantMs = instantElapsedMs
            dernierEcouleSeanceS = ecouleSeanceSecondes
            return
        }

        val dtS = (instantElapsedMs - dernierInstantMs) / 1000.0
        val d = GeometrieGps.distanceMetres(prec, point)
        if (dtS > 0.2 && d >= SEUIL_DEPLACEMENT_MIN_M) {
            val vMs = d / dtS
            if (vMs <= VITESSE_MAX_PLAUSIBLE_MS) {
                val distAvant = distanceTotaleM
                distanceTotaleM += d

                // Par allure
                if (allureCourante != null && precisionMetres <= PRECISION_ALLURE_MAX_M && dtS <= 20.0) {
                    val vKmh = vMs * 3.6
                    if (vKmh in ProfilVitesses.bornesPlausibles(allureCourante)) {
                        distParAllure[allureCourante] = (distParAllure[allureCourante] ?: 0.0) + d
                        tempsGpsParAllure[allureCourante] = (tempsGpsParAllure[allureCourante] ?: 0.0) + dtS
                    }
                }

                // Vitesse max soutenue sur fenêtre glissante >= 12 s et >= 25 m
                fenetreVitesse.addLast(SegmentGlissant(d, dtS))
                var sumT = fenetreVitesse.sumOf { it.dureeS }
                while (fenetreVitesse.size > 1 && sumT - fenetreVitesse.first().dureeS >= FENETRE_POINTE_S) {
                    sumT -= fenetreVitesse.removeFirst().dureeS
                }
                val sumD = fenetreVitesse.sumOf { it.distanceM }
                if (sumT >= FENETRE_POINTE_S && sumD >= DISTANCE_MIN_POINTE_M) {
                    val vKmh = (sumD / sumT) * 3.6
                    if (vKmh <= VITESSE_MAX_AFFICHEE_KMH) {
                        val actuelle = vitesseMaxKmh
                        if (actuelle == null || vKmh > actuelle) vitesseMaxKmh = vKmh
                    }
                }

                // Franchissement d'un ou plusieurs kilomètres complets (interpolation linéaire)
                val tDebutSeg = if (dernierEcouleSeanceS >= 0.0) {
                    dernierEcouleSeanceS
                } else {
                    (ecouleSeanceSecondes - dtS).coerceAtLeast(0.0)
                }
                val dtSeanceS = (ecouleSeanceSecondes - tDebutSeg).coerceAtLeast(0.0)
                while (distanceTotaleM >= prochainKm * 1000.0) {
                    val cibleM = prochainKm * 1000.0
                    val frac = ((cibleM - distAvant) / d).coerceIn(0.0, 1.0)
                    val tPassageS = (tDebutSeg + frac * dtSeanceS).coerceAtLeast(tempsDebutKmS)
                    val dureeKmS = (tPassageS - tempsDebutKmS).roundToInt().coerceAtLeast(1)
                    val vitesseKm = (3600.0 / dureeKmS * 10.0).roundToInt() / 10.0
                    val altActuelle = altitudeLissee
                    val altDeb = altitudeDebutKm
                    val dAlt = if (altActuelle != null && altDeb != null) (altActuelle - altDeb).roundToInt() else null
                    kilometres.add(PassageKm(prochainKm, dureeKmS, vitesseKm, dAlt))
                    tempsDebutKmS = tPassageS
                    altitudeDebutKm = altActuelle
                    prochainKm++
                }

                dernierPoint = point
                dernierInstantMs = instantElapsedMs
                dernierEcouleSeanceS = ecouleSeanceSecondes
            }
        }
    }

    fun construire(
        dureeCourueSecondes: Int,
        terminee: Boolean,
        distanceFinaleMetres: Int? = null,
        parcoursGuide: ParcoursBoucle? = null,
    ): StatsSortie {
        val dureeEffective = if (terminee) programme.dureeSeanceSecondes else dureeCourueSecondes.coerceIn(0, programme.dureeSeanceSecondes)

        // Temps effectivement couru dans chaque allure d'après le programme
        val tempsProgrammeParAllure = LinkedHashMap<Allure, Int>()
        var etapesTerminees = 0
        for (e in programme.etapes) {
            if (terminee || dureeEffective >= e.finSecondes) {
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

        val dPlus = if (altitudeLissee != null) denivelePositif.roundToInt() else null
        val dMoins = if (altitudeLissee != null) deniveleNegatif.roundToInt() else null
        val distPourCalories = distanceFinaleMetres ?: distanceParcourueMetres.takeIf { it > 0 }

        return StatsSortie(
            dureePrevueSecondes = programme.dureeSeanceSecondes,
            etapesTerminees = etapesTerminees,
            etapesTotales = programme.etapes.size,
            parAllure = parAllure,
            vitesseMaxKmh = vitesseMaxKmh?.let { (it * 10.0).roundToInt() / 10.0 },
            denivelePositifMetres = dPlus,
            deniveleNegatifMetres = dMoins,
            kilometres = kilometres.toList(),
            caloriesEstimees = FormateurStats.estimerCalories(distPourCalories, dureeEffective, parAllure, dPlus),
            trace = simplifierTrace(pointsTrace, MAX_POINTS_TRACE),
            avecGuidageGps = avecGuidageGps,
            recalculsGps = recalculsGps,
            parcoursGuide = parcoursGuide,
        )
    }

    companion object {
        private const val PRECISION_MAX_M = 35f
        private const val PRECISION_ALLURE_MAX_M = 25f
        private const val PRECISION_ALTITUDE_MAX_M = 25f
        private const val SEUIL_DEPLACEMENT_MIN_M = 2.0
        private const val VITESSE_MAX_PLAUSIBLE_MS = 12.0
        private const val VITESSE_MAX_AFFICHEE_KMH = 26.0
        private const val FENETRE_POINTE_S = 12.0
        private const val DISTANCE_MIN_POINTE_M = 25.0
        private const val SEUIL_DENIVELE_M = 4.0
        private const val PAS_TRACE_M = 20.0
        private const val MAX_POINTS_TRACE = 90
        private const val MAX_POINTS_REPRISE = 180

        /** Réduit une trace à au plus [maxPoints] sommets en gardant départ et arrivée. */
        fun simplifierTrace(points: List<PointGps>, maxPoints: Int): List<PointGps> {
            if (points.size <= maxPoints) return points.toList()
            val resultat = ArrayList<PointGps>(maxPoints)
            val pas = (points.size - 1).toDouble() / (maxPoints - 1)
            for (i in 0 until maxPoints - 1) {
                resultat.add(points[(i * pas).roundToInt()])
            }
            resultat.add(points.last())
            return resultat
        }
    }
}
