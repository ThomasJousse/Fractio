package fr.fractio.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FiltreEtTraceAllureTest {

    private val paris = PointGps(48.8566, 2.3522)

    private val seanceAlternance = Seance(
        nom = "Alternance test",
        echauffement = listOf(Etape(dureeSecondes = 120, allure = Allure.MARCHE)),
        corps = listOf(
            Etape(dureeSecondes = 60, allure = Allure.FOOTING),
            Etape(dureeSecondes = 60, allure = Allure.VITE),
        ),
        retourAuCalme = listOf(Etape(dureeSecondes = 120, allure = Allure.MARCHE)),
    )

    @Test
    fun `bruit gps a l arret avec precision moyenne n ajoute pas de distance`() {
        val prog = Programme(seanceAlternance.miseAPlat())
        val acc = AccumulateurStatsSortie(prog, avecGuidageGps = true)

        // Immobile avec tremblement ±6 m toutes les 2 s et précision 18 m (seuil adaptatif ~8,1 m)
        val pointB = GeometrieGps.deplacer(paris, 6.0, 90.0)
        for (i in 0..30) {
            val pt = if (i % 2 == 0) paris else pointB
            acc.enregistrerPoint(
                point = pt,
                precisionMetres = 18f,
                altitudeMetres = null,
                instantElapsedMs = 10_000L + i * 2_000L,
                ecouleSeanceSecondes = i * 2.0,
                allureCourante = Allure.MARCHE,
            )
        }
        assertEquals(0, acc.distanceParcourueMetres)
    }

    @Test
    fun `precision mediocre et coordonnees invalides sont ignorees`() {
        val prog = Programme(seanceAlternance.miseAPlat())
        val acc = AccumulateurStatsSortie(prog, avecGuidageGps = true)

        acc.enregistrerPoint(paris, 30f, null, 10_000L, 0.0, Allure.MARCHE)
        acc.enregistrerPoint(PointGps(Double.NaN, 2.35), 5f, null, 12_000L, 2.0, Allure.MARCHE)
        acc.enregistrerPoint(GeometrieGps.deplacer(paris, 50.0, 0.0), 28f, null, 14_000L, 4.0, Allure.MARCHE)

        assertEquals(0, acc.distanceParcourueMetres)
        val stats = acc.construire(10, terminee = false)
        assertTrue(stats.trace.isEmpty())
        assertTrue(stats.traceAllures.isEmpty())
    }

    @Test
    fun `saut gps isole est rejete et n apparait pas dans le trace`() {
        val prog = Programme(seanceAlternance.miseAPlat())
        val acc = AccumulateurStatsSortie(prog, avecGuidageGps = true)

        var pos = paris
        val pointAberrant = GeometrieGps.deplacer(paris, 400.0, 180.0)
        for (sec in 0..40 step 2) {
            if (sec == 20) {
                // Téléportation GPS isolée de 400 m en 2 s (200 m/s)
                acc.enregistrerPoint(pointAberrant, 8f, null, 10_000L + sec * 1_000L, sec.toDouble(), Allure.FOOTING)
            } else {
                if (sec > 0) pos = GeometrieGps.deplacer(pos, 5.0, 0.0)
                acc.enregistrerPoint(pos, 6f, null, 10_000L + sec * 1_000L, sec.toDouble(), Allure.FOOTING)
            }
        }

        // 19 déplacements valides de 5 m = ~95 m (le saut de 400 m est totalement écarté)
        assertTrue(acc.distanceParcourueMetres in 90..105, "dist=${acc.distanceParcourueMetres}")
        val stats = acc.construire(40, terminee = false)
        assertTrue(stats.traceAllures.none { GeometrieGps.distanceMetres(it.point, pointAberrant) < 50.0 })
    }

    @Test
    fun `mauvais point initial est recale apres 3 fixes reels sans ajouter le saut`() {
        val prog = Programme(seanceAlternance.miseAPlat())
        val acc = AccumulateurStatsSortie(prog, avecGuidageGps = true)

        // Mauvais fix initial 500 m trop loin
        val fauxDepart = GeometrieGps.deplacer(paris, 500.0, 270.0)
        acc.enregistrerPoint(fauxDepart, 10f, null, 10_000L, 0.0, Allure.MARCHE)

        // Puis la vraie course commence à Paris (3 m/s pendant 60 s)
        var pos = paris
        for (i in 1..30) {
            pos = GeometrieGps.deplacer(pos, 6.0, 0.0)
            acc.enregistrerPoint(pos, 6f, null, 10_000L + i * 2_000L, i * 2.0, Allure.FOOTING)
        }

        // Recalage au 3e point réel (i=3), puis 27 segments de 6 m = ~162 m (et pas 500+ m ni 0 m !)
        assertTrue(acc.distanceParcourueMetres in 155..170, "dist=${acc.distanceParcourueMetres}")
        val stats = acc.construire(60, terminee = false)
        assertTrue(stats.traceAllures.none { GeometrieGps.distanceMetres(it.point, fauxDepart) < 50.0 })
    }

    @Test
    fun `trace coloré par allure conserve les transitions et decoupe en segments continus`() {
        val prog = Programme(seanceAlternance.miseAPlat())
        val acc = AccumulateurStatsSortie(prog, avecGuidageGps = true)

        var pos = paris
        for (sec in 0..300 step 2) {
            val allure = when {
                sec < 120 -> Allure.MARCHE
                sec < 180 -> Allure.FOOTING
                sec < 240 -> Allure.VITE
                else -> Allure.MARCHE
            }
            val vitesseMs = when (allure) {
                Allure.MARCHE -> 1.5
                Allure.FOOTING -> 2.6
                Allure.VITE -> 3.6
                else -> 2.0
            }
            if (sec > 0) pos = GeometrieGps.deplacer(pos, vitesseMs * 2.0, 45.0)
            acc.enregistrerPoint(pos, 5f, null, 10_000L + sec * 1_000L, sec.toDouble(), allure)
        }

        val stats = acc.construire(300, terminee = false)
        assertTrue(stats.trace.size in 2..90)
        assertTrue(stats.traceAllures.size in 2..300)
        val segments = TraceAllureUtil.segmentsPourJournal(stats)
        assertEquals(4, segments.size)
        assertEquals(listOf(Allure.MARCHE, Allure.FOOTING, Allure.VITE, Allure.MARCHE), segments.map { it.allure })
        // Jonction exacte sans trou entre deux couleurs consécutives
        for (i in 1 until segments.size) {
            assertEquals(segments[i - 1].points.last(), segments[i].points.first())
        }
        assertEquals(listOf(Allure.MARCHE, Allure.FOOTING, Allure.VITE), TraceAllureUtil.alluresPresentes(segments))
        assertTrue(TraceAllureUtil.estTraceReel(stats))

        // Aller-retour JSON sauvegarde
        val sortie = Sortie(
            debutEpochMs = 1_766_000_000_000L,
            nomSeance = "Alternance",
            terminee = true,
            dureeSecondes = 300,
            distanceMetres = acc.distanceParcourueMetres,
            stats = stats,
        )
        val relu = Sauvegarde.lire(Sauvegarde.ecrire(FichierSauvegarde(exporteLeEpochMs = 1L, seances = emptyList(), journal = listOf(sortie))))
        assertEquals(stats.traceAllures, relu.journal.single().stats?.traceAllures)
    }

    @Test
    fun `simplification preserve transitions d allure et virages dans la limite demandee`() {
        val pts = mutableListOf<PointTraceAllure>()
        var pos = paris
        for (i in 0..450) {
            val cap = when {
                i < 150 -> 0.0
                i < 300 -> 90.0
                else -> 180.0
            }
            val allure = when {
                i < 100 -> Allure.MARCHE
                i < 250 -> Allure.FOOTING
                i < 350 -> Allure.TEMPO
                else -> Allure.MARCHE
            }
            if (i > 0) pos = GeometrieGps.deplacer(pos, 10.0, cap)
            pts.add(PointTraceAllure(pos, allure))
        }

        val simplifie = TraceAllureUtil.simplifierTraceAllures(pts, maxPoints = 80)
        assertTrue(simplifie.size <= 80)
        assertEquals(pts.first(), simplifie.first())
        assertEquals(pts.last(), simplifie.last())
        val segments = TraceAllureUtil.decouperSegments(simplifie)
        assertEquals(listOf(Allure.MARCHE, Allure.FOOTING, Allure.TEMPO, Allure.MARCHE), segments.map { it.allure })
    }

    @Test
    fun `retrocompatibilite journal gere trace monochrome et repli parcours guide`() {
        val p1 = GeometrieGps.deplacer(paris, 200.0, 0.0)
        val statsAncienne = StatsSortie(
            dureePrevueSecondes = 600,
            etapesTerminees = 2,
            etapesTotales = 2,
            trace = listOf(paris, p1),
        )
        val segsAncienne = TraceAllureUtil.segmentsPourJournal(statsAncienne)
        assertEquals(1, segsAncienne.size)
        assertEquals(null, segsAncienne.single().allure)
        assertTrue(TraceAllureUtil.estTraceReel(statsAncienne))

        val statsGuideSeul = StatsSortie(
            dureePrevueSecondes = 600,
            etapesTerminees = 2,
            etapesTotales = 2,
            parcoursGuide = ParcoursBoucle(paris, listOf(paris, p1, paris), emptyList(), 400),
        )
        val segsGuide = TraceAllureUtil.segmentsPourJournal(statsGuideSeul)
        assertEquals(1, segsGuide.size)
        assertFalse(TraceAllureUtil.estTraceReel(statsGuideSeul))
    }
}
