package fr.fractio.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Période d'agrégation du tableau de bord global du Journal. */
enum class PeriodeBilan(val libelle: String) {
    TOUT("Tout"),
    TRENTE_JOURS("30 jours"),
    CETTE_ANNEE("Cette année"),
}

/** Meilleure sortie enregistrée sur un indicateur donné (distance en mètres ou durée en secondes). */
data class RecordSortie(
    val sortieId: String,
    val nomSeance: String,
    val debutEpochMs: Long,
    val valeur: Int,
)

/** Bilan synthétique des sorties sur une période donnée. */
data class BilanGlobal(
    val periode: PeriodeBilan,
    val nombreSorties: Int,
    val nombreSortiesTerminees: Int,
    /** Nombre de sorties disposant d'une distance GPS mesurée (> 0 m). */
    val nombreSortiesGps: Int,
    val distanceTotaleMetres: Long,
    val tempsTotalSecondes: Long,
    val vitesseMoyenneKmh: Double?,
    val distanceMoyenneMetres: Int?,
    val denivelePositifMetres: Int?,
    val nombreSortiesDenivele: Int,
    val recordDistance: RecordSortie?,
    val recordDuree: RecordSortie?,
) {
    /** Allure moyenne formatée (ex. « 5:40 /km »), calculée sur les sorties GPS valides. */
    val allureMoyenne: String?
        get() = vitesseMoyenneKmh?.let(FormateurStats::formaterAllure)

    val aDonneesGps: Boolean
        get() = nombreSortiesGps > 0

    val estVide: Boolean
        get() = nombreSorties == 0
}

/** Calculs purs du bilan global du Journal, sans dépendance Android. */
object CalculateurBilanGlobal {
    private const val DISTANCE_MIN_VITESSE_M = 50
    private const val DUREE_MIN_VITESSE_S = 10
    private const val NB_JOURS_FENETRE_RECENTE = 30L

    /** Filtre les sorties appartenant à [periode] selon la date locale à [zoneId]. */
    fun filtrerParPeriode(
        journal: List<Sortie>,
        periode: PeriodeBilan,
        maintenantEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<Sortie> {
        if (periode == PeriodeBilan.TOUT) return journal
        val aujourdhui = Instant.ofEpochMilli(maintenantEpochMs).atZone(zoneId).toLocalDate()
        val debutTrenteJours = aujourdhui.minusDays(NB_JOURS_FENETRE_RECENTE - 1)
        return journal.filter { sortie ->
            val date = Instant.ofEpochMilli(sortie.debutEpochMs).atZone(zoneId).toLocalDate()
            when (periode) {
                PeriodeBilan.TOUT -> true
                PeriodeBilan.TRENTE_JOURS -> !date.isBefore(debutTrenteJours) && !date.isAfter(aujourdhui)
                PeriodeBilan.CETTE_ANNEE -> date.year == aujourdhui.year && !date.isAfter(aujourdhui)
            }
        }
    }

    /**
     * Calcule le bilan global des sorties sur [periode].
     * La vitesse moyenne, l'allure moyenne et la distance moyenne sont calculées uniquement
     * sur les sorties disposant d'une distance GPS valide (sans diluer avec les sorties sans GPS).
     */
    fun calculer(
        journal: List<Sortie>,
        periode: PeriodeBilan,
        maintenantEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): BilanGlobal {
        val sorties = filtrerParPeriode(journal, periode, maintenantEpochMs, zoneId)
        val sortiesAvecDistance = sorties.filter { (it.distanceMetres ?: 0) > 0 }
        val sortiesGpsVitesse = sorties.filter {
            (it.distanceMetres ?: 0) >= DISTANCE_MIN_VITESSE_M && it.dureeSecondes >= DUREE_MIN_VITESSE_S
        }

        val distanceTotaleMetres = sortiesAvecDistance.sumOf { (it.distanceMetres ?: 0).toLong() }
        val tempsTotalSecondes = sorties.sumOf { it.dureeSecondes.coerceAtLeast(0).toLong() }

        val distanceGpsPourVitesse = sortiesGpsVitesse.sumOf { (it.distanceMetres ?: 0).toLong() }
        val tempsGpsPourVitesse = sortiesGpsVitesse.sumOf { it.dureeSecondes.toLong() }
        val vitesseMoyenneKmh = if (
            distanceGpsPourVitesse >= DISTANCE_MIN_VITESSE_M &&
            tempsGpsPourVitesse >= DUREE_MIN_VITESSE_S
        ) {
            (distanceGpsPourVitesse.toDouble() / tempsGpsPourVitesse.toDouble()) * 3.6
        } else {
            null
        }

        val distanceMoyenneMetres = if (sortiesAvecDistance.isEmpty()) {
            null
        } else {
            (distanceTotaleMetres.toDouble() / sortiesAvecDistance.size).roundToInt()
        }

        val deniveles = sorties.mapNotNull { it.stats?.denivelePositifMetres?.takeIf { d -> d >= 0 } }
        val denivelePositifMetres = if (deniveles.isEmpty()) null else deniveles.sum()

        val meilleureDistance = sortiesAvecDistance.maxWithOrNull(
            compareBy<Sortie> { it.distanceMetres ?: 0 }
                .thenBy { it.debutEpochMs }
                .thenBy { it.id },
        )
        val meilleureDuree = sorties
            .filter { it.dureeSecondes > 0 }
            .maxWithOrNull(
                compareBy<Sortie> { it.dureeSecondes }
                    .thenBy { it.debutEpochMs }
                    .thenBy { it.id },
            )

        return BilanGlobal(
            periode = periode,
            nombreSorties = sorties.size,
            nombreSortiesTerminees = sorties.count { it.terminee },
            nombreSortiesGps = sortiesAvecDistance.size,
            distanceTotaleMetres = distanceTotaleMetres,
            tempsTotalSecondes = tempsTotalSecondes,
            vitesseMoyenneKmh = vitesseMoyenneKmh,
            distanceMoyenneMetres = distanceMoyenneMetres,
            denivelePositifMetres = denivelePositifMetres,
            nombreSortiesDenivele = deniveles.size,
            recordDistance = meilleureDistance?.let {
                RecordSortie(
                    sortieId = it.id,
                    nomSeance = it.nomSeance,
                    debutEpochMs = it.debutEpochMs,
                    valeur = it.distanceMetres ?: 0,
                )
            },
            recordDuree = meilleureDuree?.let {
                RecordSortie(
                    sortieId = it.id,
                    nomSeance = it.nomSeance,
                    debutEpochMs = it.debutEpochMs,
                    valeur = it.dureeSecondes,
                )
            },
        )
    }
}
