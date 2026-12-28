package fr.fractio.core

import kotlinx.serialization.Serializable
import java.util.Locale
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

/** Point du tracé GPS réel associé à l'allure courue à cet instant (pour colorer la carte du journal). */
@Serializable
data class PointTraceAllure(
    val point: PointGps,
    val allure: Allure? = null,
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
    val traceAllures: List<PointTraceAllure> = emptyList(),
    val avecGuidageGps: Boolean = false,
    val recalculsGps: Int = 0,
    val parcoursGuide: ParcoursBoucle? = null,
)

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
    val pointsTraceAllures: List<PointTraceAllure> = emptyList(),
    val recalculsGps: Int = 0,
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
