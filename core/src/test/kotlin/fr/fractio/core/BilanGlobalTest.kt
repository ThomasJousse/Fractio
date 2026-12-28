package fr.fractio.core

import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BilanGlobalTest {

    private val zone = ZoneOffset.UTC

    private fun epoch(annee: Int, mois: Int, jour: Int, heure: Int = 10): Long =
        LocalDate.of(annee, mois, jour).atTime(heure, 0).toInstant(zone).toEpochMilli()

    private fun sortie(
        id: String,
        epochMs: Long,
        nom: String = "Séance $id",
        terminee: Boolean = true,
        dureeSecondes: Int = 1800,
        distanceMetres: Int? = null,
        denivelePositifMetres: Int? = null,
    ) = Sortie(
        id = id,
        debutEpochMs = epochMs,
        nomSeance = nom,
        terminee = terminee,
        dureeSecondes = dureeSecondes,
        distanceMetres = distanceMetres,
        stats = if (denivelePositifMetres != null) {
            StatsSortie(
                dureePrevueSecondes = dureeSecondes,
                etapesTerminees = 3,
                etapesTotales = 3,
                denivelePositifMetres = denivelePositifMetres,
            )
        } else {
            null
        },
    )

    @Test
    fun `journal vide retourne un bilan vide sur toutes les periodes`() {
        val maintenant = epoch(2026, 12, 28, 12)
        for (periode in PeriodeBilan.entries) {
            val bilan = CalculateurBilanGlobal.calculer(emptyList(), periode, maintenant, zone)
            assertEquals(periode, bilan.periode)
            assertTrue(bilan.estVide)
            assertFalse(bilan.aDonneesGps)
            assertEquals(0, bilan.nombreSorties)
            assertEquals(0, bilan.nombreSortiesTerminees)
            assertEquals(0, bilan.nombreSortiesGps)
            assertEquals(0L, bilan.distanceTotaleMetres)
            assertEquals(0L, bilan.tempsTotalSecondes)
            assertNull(bilan.vitesseMoyenneKmh)
            assertNull(bilan.allureMoyenne)
            assertNull(bilan.distanceMoyenneMetres)
            assertNull(bilan.denivelePositifMetres)
            assertNull(bilan.recordDistance)
            assertNull(bilan.recordDuree)
        }
    }

    @Test
    fun `calcul global pondere vitesse et allure sur sorties gps uniquement`() {
        val maintenant = epoch(2026, 12, 28, 12)
        val journal = listOf(
            // 10 km en 60 min (10,0 km/h)
            sortie("gps-1", epoch(2026, 12, 20), nom = "Sortie longue", dureeSecondes = 3600, distanceMetres = 10_000, denivelePositifMetres = 120),
            // 5 km en 25 min (12,0 km/h)
            sortie("gps-2", epoch(2026, 12, 24), nom = "Tempo rapide", dureeSecondes = 1500, distanceMetres = 5_000, denivelePositifMetres = 45),
            // Sortie sans GPS (30 min) : compte dans le temps total, le nombre et les records de durée, pas dans la vitesse/allure/distance moyenne
            sortie("sans-gps", epoch(2026, 12, 26), nom = "Tapis", terminee = false, dureeSecondes = 1800, distanceMetres = null),
        )

        val bilan = CalculateurBilanGlobal.calculer(journal, PeriodeBilan.TOUT, maintenant, zone)
        assertFalse(bilan.estVide)
        assertTrue(bilan.aDonneesGps)
        assertEquals(3, bilan.nombreSorties)
        assertEquals(2, bilan.nombreSortiesTerminees)
        assertEquals(2, bilan.nombreSortiesGps)
        assertEquals(15_000L, bilan.distanceTotaleMetres)
        assertEquals(6900L, bilan.tempsTotalSecondes)
        // Vitesse pondérée GPS : 15 km / (5100 / 3600 h) = 10,5882 km/h -> 5:40 /km
        assertEquals(10.5882, bilan.vitesseMoyenneKmh ?: 0.0, 0.001)
        assertEquals("5:40 /km", bilan.allureMoyenne)
        assertEquals(7500, bilan.distanceMoyenneMetres)
        assertEquals(165, bilan.denivelePositifMetres)
        assertEquals(2, bilan.nombreSortiesDenivele)
        assertEquals("gps-1", bilan.recordDistance?.sortieId)
        assertEquals(10_000, bilan.recordDistance?.valeur)
        assertEquals("gps-1", bilan.recordDuree?.sortieId)
        assertEquals(3600, bilan.recordDuree?.valeur)
    }

    @Test
    fun `filtrage par periode respecte 30 jours cette annee et tout`() {
        val maintenant = epoch(2026, 12, 28, 12)
        val journal = listOf(
            // Dans 30 jours (exactement il y a 29 jours : 29 nov. 2026 -> inclus)
            sortie("j-29", epoch(2026, 11, 29, 0), dureeSecondes = 1800, distanceMetres = 5000, denivelePositifMetres = 30),
            // Hors 30 jours (il y a 30 jours : 28 nov. 2026 -> exclu de 30 jours, inclus dans Cette année)
            sortie("j-30", epoch(2026, 11, 28, 23), dureeSecondes = 2400, distanceMetres = 7000, denivelePositifMetres = 50),
            // Début d'année courante (1er janv. 2026)
            sortie("debut-annee", epoch(2026, 1, 1, 8), dureeSecondes = 1200, distanceMetres = 3000),
            // Année précédente (31 déc. 2025)
            sortie("an-dernier", epoch(2025, 12, 31, 23), dureeSecondes = 3000, distanceMetres = 9000, denivelePositifMetres = 80),
            // Date future (29 déc. 2026) : exclue des filtres temporels bornés à aujourd'hui
            sortie("futur", epoch(2026, 12, 29, 9), dureeSecondes = 600, distanceMetres = 1500),
        )

        val bilan30 = CalculateurBilanGlobal.calculer(journal, PeriodeBilan.TRENTE_JOURS, maintenant, zone)
        assertEquals(1, bilan30.nombreSorties)
        assertEquals(5000L, bilan30.distanceTotaleMetres)
        assertEquals(1800L, bilan30.tempsTotalSecondes)
        assertEquals(30, bilan30.denivelePositifMetres)

        val bilanAnnee = CalculateurBilanGlobal.calculer(journal, PeriodeBilan.CETTE_ANNEE, maintenant, zone)
        assertEquals(3, bilanAnnee.nombreSorties)
        assertEquals(15_000L, bilanAnnee.distanceTotaleMetres)
        assertEquals(5400L, bilanAnnee.tempsTotalSecondes)
        assertEquals(80, bilanAnnee.denivelePositifMetres)
        assertEquals("j-30", bilanAnnee.recordDistance?.sortieId)

        val bilanTout = CalculateurBilanGlobal.calculer(journal, PeriodeBilan.TOUT, maintenant, zone)
        assertEquals(5, bilanTout.nombreSorties)
        assertEquals(25_500L, bilanTout.distanceTotaleMetres)
        assertEquals(160, bilanTout.denivelePositifMetres)
        assertEquals("an-dernier", bilanTout.recordDistance?.sortieId)
    }

    @Test
    fun `sorties sans gps gardent temps nombre et record de duree`() {
        val maintenant = epoch(2026, 12, 28, 12)
        val journal = listOf(
            sortie("s1", epoch(2026, 12, 20), nom = "Fractionné", dureeSecondes = 1500, distanceMetres = null),
            sortie("s2", epoch(2026, 12, 22), nom = "Endurance", dureeSecondes = 2400, distanceMetres = 0),
        )

        val bilan = CalculateurBilanGlobal.calculer(journal, PeriodeBilan.TOUT, maintenant, zone)
        assertFalse(bilan.estVide)
        assertFalse(bilan.aDonneesGps)
        assertEquals(2, bilan.nombreSorties)
        assertEquals(0, bilan.nombreSortiesGps)
        assertEquals(0L, bilan.distanceTotaleMetres)
        assertEquals(3900L, bilan.tempsTotalSecondes)
        assertNull(bilan.vitesseMoyenneKmh)
        assertNull(bilan.allureMoyenne)
        assertNull(bilan.distanceMoyenneMetres)
        assertNull(bilan.denivelePositifMetres)
        assertNull(bilan.recordDistance)
        assertEquals("s2", bilan.recordDuree?.sortieId)
        assertEquals(2400, bilan.recordDuree?.valeur)
    }

    @Test
    fun `sortie gps trop courte est exclue de la vitesse et egalites de record prennent la plus recente`() {
        val maintenant = epoch(2026, 12, 28, 12)
        val journal = listOf(
            sortie("glitch", epoch(2026, 12, 20), dureeSecondes = 5, distanceMetres = 120),
            sortie("anc", epoch(2026, 12, 10), nom = "Ancienne", dureeSecondes = 1800, distanceMetres = null),
            sortie("rec", epoch(2026, 12, 25), nom = "Récente", dureeSecondes = 1800, distanceMetres = null),
            sortie("deniv-zero", epoch(2026, 12, 26), dureeSecondes = 0, distanceMetres = null, denivelePositifMetres = 0),
            sortie("deniv-neg", epoch(2026, 12, 27), dureeSecondes = 0, distanceMetres = null, denivelePositifMetres = -10),
        )

        val bilan = CalculateurBilanGlobal.calculer(journal, PeriodeBilan.TOUT, maintenant, zone)
        assertTrue(bilan.aDonneesGps)
        assertNull(bilan.vitesseMoyenneKmh)
        assertNull(bilan.allureMoyenne)
        assertEquals(120L, bilan.distanceTotaleMetres)
        assertEquals(120, bilan.distanceMoyenneMetres)
        assertEquals(0, bilan.denivelePositifMetres)
        assertEquals(1, bilan.nombreSortiesDenivele)
        assertNotNull(bilan.recordDuree)
        assertEquals("rec", bilan.recordDuree?.sortieId)
    }
}
