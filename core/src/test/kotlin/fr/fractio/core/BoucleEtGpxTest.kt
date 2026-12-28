package fr.fractio.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BoucleEtGpxTest {

    private val paris = PointGps(48.8566, 2.3522)

    private fun traceCarree(): List<PointGps> {
        val p1 = GeometrieGps.deplacer(paris, 300.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 300.0, 90.0)
        val p3 = GeometrieGps.deplacer(p2, 300.0, 180.0)
        return listOf(paris, p1, p2, p3, paris)
    }

    @Test
    fun `boucle favorite depuis trace brute genere des instructions de virage`() {
        val trace = traceCarree()
        val sortie = Sortie(
            debutEpochMs = 1_766_000_000_000L,
            nomSeance = "Footing Parc",
            terminee = true,
            dureeSecondes = 600,
            distanceMetres = 1200,
            stats = StatsSortie(
                dureePrevueSecondes = 600,
                etapesTerminees = 2,
                etapesTotales = 2,
                trace = trace,
            ),
        )

        val boucle = BouclesFavorites.depuisSortie(sortie)
        assertNotNull(boucle)
        assertEquals("Footing Parc · 1,2 km", boucle.nom)
        assertEquals(1200, boucle.parcours.distanceTotaleMetres)
        assertEquals(trace, boucle.parcours.points)
        assertEquals(DirectionVirage.DEPART, boucle.parcours.instructions.first().direction)
        assertEquals(DirectionVirage.ARRIVEE, boucle.parcours.instructions.last().direction)
        assertTrue(boucle.parcours.instructions.count { it.direction == DirectionVirage.DROITE } >= 3)
    }

    @Test
    fun `boucle favorite depuis sortie privilegie le parcours guide et retourne null sans trace`() {
        val sansGps = Sortie(
            debutEpochMs = 1_766_000_000_000L,
            nomSeance = "Tapis",
            terminee = true,
            dureeSecondes = 600,
        )
        assertNull(BouclesFavorites.depuisSortie(sansGps))

        val trace = traceCarree()
        val parcoursGuide = ParcoursBoucle(
            depart = paris,
            points = trace,
            instructions = listOf(
                InstructionGps(DirectionVirage.DEPART, "", paris, 0.0),
                InstructionGps(DirectionVirage.DROITE, "Rue de Rivoli", trace[1], 300.0),
                InstructionGps(DirectionVirage.ARRIVEE, "", paris, 1200.0),
            ),
            distanceTotaleMetres = 1250,
            source = "OpenStreetMap (Valhalla)",
        )
        val avecGuide = sansGps.copy(
            distanceMetres = 1240,
            stats = StatsSortie(
                dureePrevueSecondes = 600,
                etapesTerminees = 2,
                etapesTotales = 2,
                trace = listOf(paris, trace[2]),
                parcoursGuide = parcoursGuide,
            ),
        )
        val boucle = BouclesFavorites.depuisSortie(avecGuide, nom = "  Ma boucle préférée  ")
        assertNotNull(boucle)
        assertEquals("Ma boucle préférée", boucle.nom)
        assertEquals("Rue de Rivoli", boucle.parcours.instructions[1].nomRue)
        assertEquals(1250, boucle.parcours.distanceTotaleMetres)
    }

    @Test
    fun `export gpx produit un xml valide avec echappement et horodatage croissant`() {
        val trace = traceCarree()
        val sortie = Sortie(
            debutEpochMs = 1_766_000_000_000L, // 2025-12-17T19:33:20Z
            nomSeance = """Footing "Été" & <Test>""",
            terminee = true,
            dureeSecondes = 600,
            distanceMetres = 1200,
            stats = StatsSortie(
                dureePrevueSecondes = 600,
                etapesTerminees = 2,
                etapesTotales = 2,
                trace = trace,
            ),
        )

        assertTrue(ExportGpx.peutExporter(sortie))
        assertEquals("fractio-2025-12-17-footing-ete-test.gpx", ExportGpx.nomFichier(sortie))

        val gpx = ExportGpx.generer(sortie)
        assertTrue(gpx.startsWith("""<?xml version="1.0" encoding="UTF-8"?>"""))
        assertTrue("""xmlns="http://www.topografix.com/GPX/1/1"""" in gpx)
        assertTrue("""<name>Footing &quot;Été&quot; &amp; &lt;Test&gt;</name>""" in gpx)
        assertTrue("""lat="48.856600" lon="2.352200"""" in gpx)
        assertTrue("<time>2025-12-17T19:33:20Z</time>" in gpx)
        assertTrue("<time>2025-12-17T19:43:20Z</time>" in gpx)
        assertEquals(5, Regex("<trkpt ").findAll(gpx).count())

        val sansGps = sortie.copy(stats = null)
        assertFalse(ExportGpx.peutExporter(sansGps))
        assertFailsWith<IllegalArgumentException> { ExportGpx.generer(sansGps) }
    }

    @Test
    fun `sauvegarde fusionne les boucles favorites sans doublons`() {
        val parcours = ParcoursBoucle(paris, traceCarree(), emptyList(), 1200, "OpenStreetMap (Valhalla)")
        val b1 = BoucleFavorite(id = "b-1", nom = "Parc", creeLeEpochMs = 1000L, parcours = parcours)
        val b2 = BoucleFavorite(id = "b-2", nom = "Quais", creeLeEpochMs = 2000L, parcours = parcours.copy(distanceTotaleMetres = 3400))

        val fichier = FichierSauvegarde(
            exporteLeEpochMs = 3000L,
            seances = emptyList(),
            journal = emptyList(),
            bouclesFavorites = listOf(b1, b2),
        )
        val relu = Sauvegarde.lire(Sauvegarde.ecrire(fichier))
        assertEquals(2, relu.bouclesFavorites.size)

        val fusion = Sauvegarde.fusionner(
            seancesExistantes = emptyList(),
            journalExistant = emptyList(),
            importe = relu,
            bouclesFavoritesExistantes = listOf(b1),
        )
        assertEquals(1, fusion.bouclesFavoritesAjoutees.size)
        assertEquals("b-2", fusion.bouclesFavoritesAjoutees.single().id)
    }
}
