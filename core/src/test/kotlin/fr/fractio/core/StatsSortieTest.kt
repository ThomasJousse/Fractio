package fr.fractio.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatsSortieTest {

    private val seance = Seance(
        nom = "Fractionné 4 × 1 min",
        echauffement = listOf(Etape(dureeSecondes = 300, allure = Allure.FOOTING)),
        corps = listOf(
            Bloc(
                repetitions = 4,
                etapes = listOf(
                    Etape(dureeSecondes = 60, allure = Allure.VITE),
                    Etape(dureeSecondes = 60, allure = Allure.MARCHE),
                ),
            ),
        ),
        retourAuCalme = listOf(Etape(dureeSecondes = 180, allure = Allure.MARCHE)),
    )

    @Test
    fun `stats completes sans gps calculent etapes allures et calories`() {
        val programme = Programme(seance.miseAPlat())
        val acc = AccumulateurStatsSortie(programme, avecGuidageGps = false)
        val stats = acc.construire(dureeCourueSecondes = programme.dureeSeanceSecondes, terminee = true)

        assertEquals(programme.dureeSeanceSecondes, stats.dureePrevueSecondes)
        assertEquals(programme.etapes.size, stats.etapesTerminees)
        assertEquals(programme.etapes.size, stats.etapesTotales)
        assertEquals(false, stats.avecGuidageGps)
        assertTrue(stats.trace.isEmpty())
        assertTrue(stats.kilometres.isEmpty())
        assertNull(stats.denivelePositifMetres)
        assertNotNull(stats.caloriesEstimees)

        val parAllure = stats.parAllure.associateBy { it.allure }
        assertEquals(300, parAllure.getValue(Allure.FOOTING).dureeSecondes)
        assertEquals(240, parAllure.getValue(Allure.VITE).dureeSecondes)
        assertEquals(420, parAllure.getValue(Allure.MARCHE).dureeSecondes)
    }

    @Test
    fun `stats validees de maniere anticipee conservent la duree reelle les etapes et les allures`() {
        val programme = Programme(seance.miseAPlat())
        val acc = AccumulateurStatsSortie(programme, avecGuidageGps = false)
        val statsCompletes = acc.construire(dureeCourueSecondes = programme.dureeSeanceSecondes, terminee = true)
        // 300 s footing (échauffement) + 60 s vite + 30 s marche = 390 s
        val statsAnticipees = acc.construire(dureeCourueSecondes = 390, terminee = true, anticipee = true)

        assertEquals(programme.dureeSeanceSecondes, statsAnticipees.dureePrevueSecondes)
        assertEquals(2, statsAnticipees.etapesTerminees)
        assertEquals(programme.etapes.size, statsAnticipees.etapesTotales)
        val parAllure = statsAnticipees.parAllure.associateBy { it.allure }
        assertEquals(300, parAllure.getValue(Allure.FOOTING).dureeSecondes)
        assertEquals(60, parAllure.getValue(Allure.VITE).dureeSecondes)
        assertEquals(30, parAllure.getValue(Allure.MARCHE).dureeSecondes)
        assertTrue((statsAnticipees.caloriesEstimees ?: 0) < (statsCompletes.caloriesEstimees ?: 0))
    }

    @Test
    fun `pourcentageAccompli reflete la duree reelle meme pour une sortie validee en avance`() {
        assertEquals(100, FormateurStats.pourcentageAccompli(dureeSecondes = 1200, dureePrevueSecondes = 1200, terminee = true))
        assertEquals(60, FormateurStats.pourcentageAccompli(dureeSecondes = 720, dureePrevueSecondes = 1200, terminee = true))
        assertEquals(45, FormateurStats.pourcentageAccompli(dureeSecondes = 540, dureePrevueSecondes = 1200, terminee = false))
        assertEquals(100, FormateurStats.pourcentageAccompli(dureeSecondes = 1500, dureePrevueSecondes = 1200, terminee = true))
        assertEquals(100, FormateurStats.pourcentageAccompli(dureeSecondes = 600, dureePrevueSecondes = 0, terminee = true))
        assertEquals(0, FormateurStats.pourcentageAccompli(dureeSecondes = 600, dureePrevueSecondes = 0, terminee = false))
    }

    @Test
    fun `stats avec gps calculent splits denivele pointe vitesse par allure et trace`() {
        val programme = Programme(seance.miseAPlat())
        val acc = AccumulateurStatsSortie(programme, avecGuidageGps = true)

        // Simule ~2,4 km à ~10,8 km/h (3 m/s) sur 800 s, avec montée puis descente
        var pos = PointGps(48.8566, 2.3522)
        var tMs = 10_000L
        for (sec in 0..800 step 2) {
            val vitesseMs = if (sec in 300..540) 3.5 else 2.8 // plus rapide au milieu
            if (sec > 0) pos = GeometrieGps.deplacer(pos, vitesseMs * 2.0, 45.0)
            val alt = if (sec <= 400) 50.0 + sec * 0.08 else 82.0 - (sec - 400) * 0.06
            val allure = when {
                sec < 300 -> Allure.FOOTING
                sec < 540 -> Allure.VITE
                else -> Allure.MARCHE
            }
            acc.enregistrerPoint(
                point = pos,
                precisionMetres = 6f,
                altitudeMetres = alt,
                instantElapsedMs = tMs,
                ecouleSeanceSecondes = sec.toDouble(),
                allureCourante = allure,
            )
            tMs += 2_000L
        }
        acc.enregistrerRecalcul()

        val stats = acc.construire(dureeCourueSecondes = 800, terminee = false, distanceFinaleMetres = acc.distanceParcourueMetres)
        assertTrue(acc.distanceParcourueMetres in 2200..2600)
        assertEquals(2, stats.kilometres.size)
        assertEquals(1, stats.kilometres[0].numero)
        assertEquals(2, stats.kilometres[1].numero)
        assertTrue((stats.vitesseMaxKmh ?: 0.0) in 12.0..13.5, "vitesseMax=${stats.vitesseMaxKmh}")
        assertTrue((stats.denivelePositifMetres ?: 0) >= 20, "D+=${stats.denivelePositifMetres}")
        assertTrue((stats.deniveleNegatifMetres ?: 0) >= 15, "D-=${stats.deniveleNegatifMetres}")
        assertTrue(stats.trace.size in 2..90)
        assertEquals(1, stats.recalculsGps)

        val footing = stats.parAllure.first { it.allure == Allure.FOOTING }
        assertNotNull(footing.distanceMetres)
        assertNotNull(footing.vitesseKmh)
        assertTrue(footing.vitesseKmh!! in 9.0..11.0)
    }

    @Test
    fun `formatage allure vitesse et aller-retour json sauvegarde`() {
        assertEquals("6:00 /km", FormateurStats.formaterAllure(10.0))
        assertEquals("5:00 /km", FormateurStats.formaterAllure(12.0))
        assertEquals("10,5 km/h", FormateurStats.formaterVitesse(10.5))

        val stats = StatsSortie(
            dureePrevueSecondes = 1800,
            etapesTerminees = 10,
            etapesTotales = 10,
            parAllure = listOf(StatAllure(Allure.FOOTING, 1800, 3000, 10.0)),
            vitesseMaxKmh = 12.4,
            denivelePositifMetres = 32,
            deniveleNegatifMetres = 30,
            kilometres = listOf(PassageKm(1, 360, 10.0, 12)),
            caloriesEstimees = 210,
            trace = listOf(PointGps(48.85, 2.35), PointGps(48.86, 2.36)),
            avecGuidageGps = true,
        )
        val sortie = Sortie(debutEpochMs = 1_765_000_000_000, nomSeance = "Test", terminee = true, dureeSecondes = 1800, distanceMetres = 3000, stats = stats)
        val fichier = FichierSauvegarde(exporteLeEpochMs = 1L, seances = emptyList(), journal = listOf(sortie))
        val relu = Sauvegarde.lire(Sauvegarde.ecrire(fichier))
        assertEquals(stats, relu.journal.single().stats)
    }

    @Test
    fun `points avant le depart sont ignores et le premier split reste exact`() {
        val programme = Programme(seance.miseAPlat())
        val acc = AccumulateurStatsSortie(programme, avecGuidageGps = true)

        // Points pendant le compte à rebours (temps séance négatif) : doivent être ignorés
        var pos = PointGps(48.8566, 2.3522)
        for (i in 0..4) {
            pos = GeometrieGps.deplacer(pos, 50.0, 90.0)
            acc.enregistrerPoint(
                point = pos,
                precisionMetres = 5f,
                altitudeMetres = 40.0 + i * 5.0,
                instantElapsedMs = i * 2_000L,
                ecouleSeanceSecondes = -10.0 + i * 2.0,
                allureCourante = null,
            )
        }
        assertEquals(0, acc.distanceParcourueMetres)
        val statsAvantDepart = acc.construire(dureeCourueSecondes = 0, terminee = false)
        assertTrue(statsAvantDepart.trace.isEmpty())
        assertTrue(statsAvantDepart.kilometres.isEmpty())
        assertNull(statsAvantDepart.denivelePositifMetres)

        // Départ réel : 1200 m à 3 m/s (333 s pour le 1er km)
        var tMs = 10_000L
        for (sec in 0..400 step 2) {
            if (sec > 0) pos = GeometrieGps.deplacer(pos, 6.0, 90.0)
            acc.enregistrerPoint(
                point = pos,
                precisionMetres = 5f,
                altitudeMetres = 50.0,
                instantElapsedMs = tMs,
                ecouleSeanceSecondes = sec.toDouble(),
                allureCourante = Allure.FOOTING,
            )
            tMs += 2_000L
        }
        val stats = acc.construire(dureeCourueSecondes = 400, terminee = false)
        assertTrue(acc.distanceParcourueMetres in 1190..1210, "dist=${acc.distanceParcourueMetres}")
        assertEquals(1, stats.kilometres.size)
        assertTrue(stats.kilometres[0].dureeSecondes in 330..336, "split1=${stats.kilometres[0].dureeSecondes}")
    }

    @Test
    fun `marche lente a 1 Hz accumule la distance sans perte`() {
        val programme = Programme(seance.miseAPlat())
        val acc = AccumulateurStatsSortie(programme, avecGuidageGps = true)

        var pos = PointGps(48.8566, 2.3522)
        // 200 s à 1,4 m/s (~5 km/h), 1 point par seconde (< 2 m entre deux ticks consécutifs)
        for (sec in 0..200) {
            if (sec > 0) pos = GeometrieGps.deplacer(pos, 1.4, 0.0)
            acc.enregistrerPoint(
                point = pos,
                precisionMetres = 5f,
                altitudeMetres = null,
                instantElapsedMs = 10_000L + sec * 1_000L,
                ecouleSeanceSecondes = sec.toDouble(),
                allureCourante = Allure.MARCHE,
            )
        }
        assertTrue(acc.distanceParcourueMetres in 275..285, "distMarche=${acc.distanceParcourueMetres}")
    }

    @Test
    fun `instantane stats et calibration reprend sans perte apres redemarrage`() {
        val programme = Programme(seance.miseAPlat())
        val accAvant = AccumulateurStatsSortie(programme, avecGuidageGps = true)
        val calAvant = AccumulateurCalibration()

        var pos = PointGps(48.8566, 2.3522)
        var tMs = 10_000L
        // Première moitié : 400 s à 3 m/s = 1200 m (1er km franchi)
        for (sec in 0..400 step 2) {
            val prev = pos
            if (sec > 0) {
                pos = GeometrieGps.deplacer(pos, 6.0, 90.0)
                calAvant.enregistrerSegment(Allure.FOOTING, GeometrieGps.distanceMetres(prev, pos), 2.0, 6f)
            }
            accAvant.enregistrerPoint(
                point = pos,
                precisionMetres = 6f,
                altitudeMetres = 50.0 + sec * 0.05,
                instantElapsedMs = tMs,
                ecouleSeanceSecondes = sec.toDouble(),
                allureCourante = Allure.FOOTING,
            )
            tMs += 2_000L
        }
        accAvant.enregistrerRecalcul()

        // Sérialisation/désérialisation JSON comme dans SortieService.Reprise
        val etatStatsJson = Sauvegarde.jsonCompact.encodeToString(EtatStatsSortie.serializer(), accAvant.exporterEtat())
        val etatStatsRelu = Sauvegarde.jsonCompact.decodeFromString(EtatStatsSortie.serializer(), etatStatsJson)
        val etatCalJson = Sauvegarde.jsonCompact.encodeToString(EtatCalibration.serializer(), calAvant.exporterEtat())
        val etatCalRelu = Sauvegarde.jsonCompact.decodeFromString(EtatCalibration.serializer(), etatCalJson)

        val accApres = AccumulateurStatsSortie(programme, avecGuidageGps = true, etatInitial = etatStatsRelu)
        val calApres = AccumulateurCalibration(etatCalRelu)
        assertEquals(accAvant.distanceParcourueMetres, accApres.distanceParcourueMetres)

        // Deuxième moitié : encore 400 s à 3 m/s = +1200 m (2e km franchi)
        for (sec in 402..800 step 2) {
            val prev = pos
            pos = GeometrieGps.deplacer(pos, 6.0, 90.0)
            calApres.enregistrerSegment(Allure.FOOTING, GeometrieGps.distanceMetres(prev, pos), 2.0, 6f)
            accApres.enregistrerPoint(
                point = pos,
                precisionMetres = 6f,
                altitudeMetres = 70.0 + (sec - 400) * 0.05,
                instantElapsedMs = tMs,
                ecouleSeanceSecondes = sec.toDouble(),
                allureCourante = Allure.FOOTING,
            )
            tMs += 2_000L
        }

        val stats = accApres.construire(dureeCourueSecondes = 800, terminee = false, distanceFinaleMetres = accApres.distanceParcourueMetres)
        assertTrue(accApres.distanceParcourueMetres in 2350..2450, "dist=${accApres.distanceParcourueMetres}")
        assertEquals(2, stats.kilometres.size)
        assertEquals(1, stats.kilometres[0].numero)
        assertEquals(2, stats.kilometres[1].numero)
        assertEquals(1, stats.recalculsGps)
        assertTrue((stats.denivelePositifMetres ?: 0) >= 30, "D+=${stats.denivelePositifMetres}")
        val vitCal = calApres.vitessesObservees()[Allure.FOOTING]
        assertNotNull(vitCal)
        assertTrue(vitCal!! in 10.0..11.5, "vitCal=$vitCal")
    }
}
