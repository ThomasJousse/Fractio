package fr.fractio.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Filtres rapides disponibles dans le Journal. */
enum class FiltreJournal(val libelle: String) {
    TOUTES("Toutes"),
    TERMINEES("Terminées"),
    AVEC_GPS("Avec GPS"),
}

/** Règles pures de filtrage et de comptage des sorties du Journal. */
object JournalFiltres {
    fun aDonneesGps(sortie: Sortie): Boolean =
        (sortie.distanceMetres != null && sortie.distanceMetres > 0) ||
            sortie.stats?.avecGuidageGps == true ||
            (sortie.stats?.trace?.size ?: 0) >= 2 ||
            (sortie.stats?.traceAllures?.size ?: 0) >= 2

    fun correspond(sortie: Sortie, filtre: FiltreJournal): Boolean = when (filtre) {
        FiltreJournal.TOUTES -> true
        FiltreJournal.TERMINEES -> sortie.terminee
        FiltreJournal.AVEC_GPS -> aDonneesGps(sortie)
    }

    fun filtrer(journal: List<Sortie>, filtre: FiltreJournal): List<Sortie> =
        if (filtre == FiltreJournal.TOUTES) journal else journal.filter { correspond(it, filtre) }

    fun compter(journal: List<Sortie>): Map<FiltreJournal, Int> = mapOf(
        FiltreJournal.TOUTES to journal.size,
        FiltreJournal.TERMINEES to journal.count { it.terminee },
        FiltreJournal.AVEC_GPS to journal.count { aDonneesGps(it) },
    )
}

/** Volume agrégé sur une plage calendaire de 10 jours. */
data class PlageVolume10Jours(
    val debut: LocalDate,
    val fin: LocalDate,
    val sorties: Int,
    val minutes: Int,
    val distanceKm: Double,
)

/** Point chronologique d'évolution d'une allure calibrée. */
data class PointAllureCalibree(
    val sortieId: String,
    val debutEpochMs: Long,
    val date: LocalDate,
    val vitesseObserveeKmh: Double,
    val vitesseCalibreeKmh: Double,
)

/** Série d'évolution d'une allure donnée, associée à la valeur active de [ProfilVitesses]. */
data class EvolutionAllure(
    val allure: Allure,
    val points: List<PointAllureCalibree>,
    val vitesseActuelleKmh: Double,
) {
    val deltaKmh: Double?
        get() = if (points.size >= 2) {
            ((points.last().vitesseCalibreeKmh - points.first().vitesseCalibreeKmh) * 10.0).roundToInt() / 10.0
        } else {
            null
        }
}

/** Données complètes des graphiques de tendance du Journal. */
data class TendancesJournal(
    val plagesVolume: List<PlageVolume10Jours>,
    val evolutionsAllures: List<EvolutionAllure>,
    val ancreHistorique: Boolean,
)

/** Calculs purs des tendances du Journal : volumes par 10 jours et évolution des allures calibrées. */
object AnalyseurTendancesJournal {
    const val NB_PLAGES_DEFAUT = 6
    const val TAILLE_PLAGE_JOURS = AnalyseurProgression.FENETRE_JOURS

    fun calculer(
        journal: List<Sortie>,
        profilActuel: ProfilVitesses,
        maintenantEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        nbPlages: Int = NB_PLAGES_DEFAUT,
    ): TendancesJournal {
        require(nbPlages >= 1) { "Le nombre de plages doit être >= 1" }
        val aujourdhui = Instant.ofEpochMilli(maintenantEpochMs).atZone(zoneId).toLocalDate()
        val (dateFin, ancreHistorique) = determinerDateFin(journal, aujourdhui, zoneId, nbPlages)
        return TendancesJournal(
            plagesVolume = calculerVolumes10Jours(journal, dateFin, zoneId, nbPlages),
            evolutionsAllures = calculerEvolutionAllures(journal, profilActuel, zoneId),
            ancreHistorique = ancreHistorique,
        )
    }

    private fun determinerDateFin(
        journal: List<Sortie>,
        aujourdhui: LocalDate,
        zoneId: ZoneId,
        nbPlages: Int,
    ): Pair<LocalDate, Boolean> {
        val datePlusRecente = journal.maxOfOrNull { it.debutEpochMs }
            ?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
            ?: return aujourdhui to false
        val seuil = aujourdhui.minusDays((nbPlages * TAILLE_PLAGE_JOURS - 1).toLong())
        return when {
            datePlusRecente.isAfter(aujourdhui) -> datePlusRecente to true
            datePlusRecente.isBefore(seuil) -> datePlusRecente to true
            else -> aujourdhui to false
        }
    }

    private fun calculerVolumes10Jours(
        journal: List<Sortie>,
        dateFin: LocalDate,
        zoneId: ZoneId,
        nbPlages: Int,
    ): List<PlageVolume10Jours> {
        val sortiesParDate = journal.map { sortie ->
            Instant.ofEpochMilli(sortie.debutEpochMs).atZone(zoneId).toLocalDate() to sortie
        }
        return (nbPlages - 1 downTo 0).map { index ->
            val fin = dateFin.minusDays(index.toLong() * TAILLE_PLAGE_JOURS)
            val debut = fin.minusDays((TAILLE_PLAGE_JOURS - 1).toLong())
            val dansPlage = sortiesParDate.mapNotNull { (date, sortie) ->
                if (!date.isBefore(debut) && !date.isAfter(fin)) sortie else null
            }
            val totalSecondes = dansPlage.sumOf { it.dureeSecondes.coerceAtLeast(0) }
            val totalMetres = dansPlage.sumOf { (it.distanceMetres ?: 0).coerceAtLeast(0) }
            PlageVolume10Jours(
                debut = debut,
                fin = fin,
                sorties = dansPlage.size,
                minutes = (totalSecondes / 60.0).roundToInt(),
                distanceKm = ((totalMetres / 1000.0) * 10.0).roundToInt() / 10.0,
            )
        }
    }

    /**
     * Rejoue chronologiquement la calibration [ProfilVitesses.calibrer] à partir des vitesses GPS
     * réellement enregistrées par allure dans le journal (fonctionne rétroactivement sans migration).
     */
    private fun calculerEvolutionAllures(
        journal: List<Sortie>,
        profilActuel: ProfilVitesses,
        zoneId: ZoneId,
    ): List<EvolutionAllure> {
        val chronologique = journal.sortedWith(compareBy<Sortie> { it.debutEpochMs }.thenBy { it.id })
        var profilSimule = ProfilVitesses()
        val series = Allure.entries.associateWith { mutableListOf<PointAllureCalibree>() }

        for (sortie in chronologique) {
            val parAllure = sortie.stats?.parAllure ?: continue
            val observees = buildMap {
                for (stat in parAllure) {
                    val v = stat.vitesseKmh ?: continue
                    if (v in ProfilVitesses.bornesPlausibles(stat.allure)) {
                        put(stat.allure, v)
                    }
                }
            }
            if (observees.isEmpty()) continue
            profilSimule = profilSimule.calibrer(observees)
            val date = Instant.ofEpochMilli(sortie.debutEpochMs).atZone(zoneId).toLocalDate()
            for ((allure, vitesseObs) in observees) {
                series.getValue(allure).add(
                    PointAllureCalibree(
                        sortieId = sortie.id,
                        debutEpochMs = sortie.debutEpochMs,
                        date = date,
                        vitesseObserveeKmh = (vitesseObs * 10.0).roundToInt() / 10.0,
                        vitesseCalibreeKmh = profilSimule.vitesseKmh(allure),
                    ),
                )
            }
        }

        return Allure.entries.map { allure ->
            EvolutionAllure(
                allure = allure,
                points = series.getValue(allure),
                vitesseActuelleKmh = profilActuel.vitesseKmh(allure),
            )
        }
    }
}
