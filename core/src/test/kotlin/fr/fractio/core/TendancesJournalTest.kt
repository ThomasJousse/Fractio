package fr.fractio.core

import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TendancesJournalTest {

    private val zone = ZoneOffset.UTC

    private fun epoch(annee: Int, mois: Int, jour: Int, heure: Int = 10): Long =
        LocalDate.of(annee, mois, jour).atTime(heure, 0).toInstant(zone).toEpochMilli()

    private fun sortieAvecStats(
        id: String,
        epochMs: Long,
        terminee: Boolean = true,
        dureeSecondes: Int = 1800,
        distanceMetres: Int? = null,
        parAllure: List<StatAllure> = emptyList(),
        avecGuidageGps: Boolean = false,
        trace: List<PointGps> = emptyList(),
    ) = Sortie(
        id = id,
        debutEpochMs = epochMs,
        nomSeance = "Séance $id",
        terminee = terminee,
        dureeSecondes = dureeSecondes,
        distanceMetres = distanceMetres,
        stats = StatsSortie(
            dureePrevueSecondes = dureeSecondes,
            etapesTerminees = 3,
            etapesTotales = 3,
            parAllure = parAllure,
            avecGuidageGps = avecGuidageGps,
            trace = trace,
        ),
    )

    @Test
    fun `filtres rapides distinguent toutes terminees et avec gps`() {
        val sansGpsTerminee = sortieAvecStats("1", epoch(2026, 12, 20), terminee = true, distanceMetres = null)
        val distanceZeroSansTrace = sortieAvecStats("2", epoch(2026, 12, 21), terminee = false, distanceMetres = 0)
        val avecDistance = sortieAvecStats("3", epoch(2026, 12, 22), terminee = false, distanceMetres = 4200)
        val avecTraceSeule = sortieAvecStats(
            "4",
            epoch(2026, 12, 23),
            terminee = true,
            distanceMetres = null,
            trace = listOf(PointGps(48.85, 2.35), PointGps(48.86, 2.36)),
        )
        val avecGuidageSeul = sortieAvecStats("5", epoch(2026, 12, 24), terminee = true, avecGuidageGps = true)
        val journal = listOf(sansGpsTerminee, distanceZeroSansTrace, avecDistance, avecTraceSeule, avecGuidageSeul)

        val comptages = JournalFiltres.compter(journal)
        assertEquals(5, comptages[FiltreJournal.TOUTES])
        assertEquals(3, comptages[FiltreJournal.TERMINEES])
        assertEquals(3, comptages[FiltreJournal.AVEC_GPS])

        assertEquals(listOf("1", "2", "3", "4", "5"), JournalFiltres.filtrer(journal, FiltreJournal.TOUTES).map { it.id })
        assertEquals(listOf("1", "4", "5"), JournalFiltres.filtrer(journal, FiltreJournal.TERMINEES).map { it.id })
        assertEquals(listOf("3", "4", "5"), JournalFiltres.filtrer(journal, FiltreJournal.AVEC_GPS).map { it.id })
        assertFalse(JournalFiltres.aDonneesGps(distanceZeroSansTrace))
    }

    @Test
    fun `volumes par plage de 10 jours agregent minutes et km sur les bornes locales`() {
        val maintenant = epoch(2026, 12, 28, 12)
        val journal = listOf(
            // Plage courante : 19 déc. – 28 déc.
            sortieAvecStats("a", epoch(2026, 12, 28, 8), dureeSecondes = 1800, distanceMetres = 4200),
            sortieAvecStats("b", epoch(2026, 12, 19, 0), dureeSecondes = 1200, distanceMetres = null),
            // Plage précédente : 9 déc. – 18 déc.
            sortieAvecStats("c", epoch(2026, 12, 18, 23), dureeSecondes = 2400, distanceMetres = 5500),
            // Plage plus ancienne : 29 nov. – 8 déc.
            sortieAvecStats("d", epoch(2026, 12, 1, 10), dureeSecondes = 900, distanceMetres = 2000),
        )

        val tendances = AnalyseurTendancesJournal.calculer(journal, ProfilVitesses(), maintenant, zoneId = zone)
        assertFalse(tendances.ancreHistorique)
        assertEquals(6, tendances.plagesVolume.size)

        val derniere = tendances.plagesVolume.last()
        assertEquals(LocalDate.of(2026, 12, 19), derniere.debut)
        assertEquals(LocalDate.of(2026, 12, 28), derniere.fin)
        assertEquals(2, derniere.sorties)
        assertEquals(50, derniere.minutes)
        assertEquals(4.2, derniere.distanceKm, 0.001)

        val precedente = tendances.plagesVolume[tendances.plagesVolume.size - 2]
        assertEquals(LocalDate.of(2026, 12, 9), precedente.debut)
        assertEquals(LocalDate.of(2026, 12, 18), precedente.fin)
        assertEquals(1, precedente.sorties)
        assertEquals(40, precedente.minutes)
        assertEquals(5.5, precedente.distanceKm, 0.001)

        val ancienne = tendances.plagesVolume[tendances.plagesVolume.size - 3]
        assertEquals(1, ancienne.sorties)
        assertEquals(15, ancienne.minutes)
        assertEquals(2.0, ancienne.distanceKm, 0.001)
    }

    @Test
    fun `volumes se reancrent sur la derniere sortie si tout le journal date de plus de 60 jours`() {
        val maintenant = epoch(2026, 12, 28)
        val journal = listOf(
            sortieAvecStats("vieille", epoch(2025, 12, 10), dureeSecondes = 1800, distanceMetres = 4000),
        )
        val tendances = AnalyseurTendancesJournal.calculer(journal, ProfilVitesses(), maintenant, zoneId = zone)
        assertTrue(tendances.ancreHistorique)
        assertEquals(LocalDate.of(2025, 12, 10), tendances.plagesVolume.last().fin)
        assertEquals(30, tendances.plagesVolume.last().minutes)
        assertEquals(4.0, tendances.plagesVolume.last().distanceKm, 0.001)
    }

    @Test
    fun `evolution allures calibre chronologiquement et ignore valeurs aberrantes`() {
        val profilActuel = ProfilVitesses().avecVitesse(Allure.FOOTING, 9.6)
        // Ordre volontairement inversé dans le journal d'entrée
        val journal = listOf(
            sortieAvecStats(
                id = "s2",
                epochMs = epoch(2026, 12, 20),
                parAllure = listOf(
                    StatAllure(Allure.FOOTING, 1200, 3400, 10.2),
                    StatAllure(Allure.VITE, 300, 1000, 12.0),
                ),
            ),
            sortieAvecStats(
                id = "s1",
                epochMs = epoch(2026, 12, 10),
                parAllure = listOf(
                    StatAllure(Allure.FOOTING, 1200, 3330, 10.0),
                    // Valeur hors bornes plausibles pour la marche (max 8.0 km/h) -> ignorée
                    StatAllure(Allure.MARCHE, 300, 1500, 18.0),
                ),
            ),
        )

        val tendances = AnalyseurTendancesJournal.calculer(journal, profilActuel, epoch(2026, 12, 28), zoneId = zone)
        val footing = tendances.evolutionsAllures.first { it.allure == Allure.FOOTING }
        assertEquals(2, footing.points.size)
        // Départ à 8.0 km/h (DEFAUT) -> (0.75 * 8.0 + 0.25 * 10.0) = 8.5 -> (0.75 * 8.5 + 0.25 * 10.2) = 8.925 -> 8.9
        assertEquals(listOf("s1", "s2"), footing.points.map { it.sortieId })
        assertEquals(8.5, footing.points[0].vitesseCalibreeKmh, 0.001)
        assertEquals(8.9, footing.points[1].vitesseCalibreeKmh, 0.001)
        assertEquals(0.4, footing.deltaKmh ?: 0.0, 0.001)
        assertEquals(9.6, footing.vitesseActuelleKmh, 0.001)

        val vite = tendances.evolutionsAllures.first { it.allure == Allure.VITE }
        assertEquals(1, vite.points.size)
        assertNull(vite.deltaKmh)

        val marche = tendances.evolutionsAllures.first { it.allure == Allure.MARCHE }
        assertTrue(marche.points.isEmpty())
    }

    @Test
    fun `journal vide retourne plages nulles et aucune mesure dallure`() {
        val tendances = AnalyseurTendancesJournal.calculer(emptyList(), ProfilVitesses(), epoch(2026, 12, 28), zoneId = zone)
        assertFalse(tendances.ancreHistorique)
        assertEquals(6, tendances.plagesVolume.size)
        assertTrue(tendances.plagesVolume.all { it.sorties == 0 && it.minutes == 0 && it.distanceKm == 0.0 })
        assertTrue(tendances.evolutionsAllures.all { it.points.isEmpty() })
    }
}
