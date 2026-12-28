package fr.fractio

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.DirectionVirage
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Sortie
import fr.fractio.gps.ControleurCarte
import fr.fractio.gps.RouteurBoucle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.views.MapView
import org.robolectric.annotation.Config

/** Tests d'intégration Android pour le routeur (Valhalla/OSRM/ORS), les réglages GPS et la sauvegarde. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class GpsAndroidTest {

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()
    private val paris = PointGps(48.8566, 2.3522)

    @Test
    fun `parsing reponse valhalla`() {
        // Polyligne6 simple : deux points proches
        val json = """
            {
              "trip": {
                "legs": [
                  {
                    "shape": "g~zhzA}g{qC??_ibE_ibE",
                    "maneuvers": [
                      {"type": 1, "begin_shape_index": 0, "street_names": ["Rue de Rivoli"]},
                      {"type": 10, "begin_shape_index": 1, "street_names": ["Rue Victor Hugo"]},
                      {"type": 26, "begin_shape_index": 2, "street_names": ["Avenue Pasteur"], "roundabout_exit_count": 2},
                      {"type": 4, "begin_shape_index": 2}
                    ]
                  }
                ]
              }
            }
        """.trimIndent()
        val p = RouteurBoucle.parserValhalla(json, paris)
        assertTrue(p.points.size >= 2)
        assertEquals("OpenStreetMap (Valhalla)", p.source)
        assertTrue(p.instructions.any { it.direction == DirectionVirage.DROITE && it.nomRue == "Rue Victor Hugo" })
        assertTrue(p.instructions.any { it.direction == DirectionVirage.ROND_POINT && it.sortieRondPoint == 2 })
        assertTrue(p.instructions.any { it.direction == DirectionVirage.ARRIVEE })
    }

    @Test
    fun `parsing reponse osrm`() {
        val json = """
            {
              "routes": [
                {
                  "distance": 2450.0,
                  "geometry": "_p~iF~ps|U_ulLnnqC_mqNvxq`@",
                  "legs": [
                    {
                      "steps": [
                        {"distance": 300.0, "name": "Rue A", "maneuver": {"type": "depart", "location": [2.35, 48.85]}},
                        {"distance": 800.0, "name": "Rue des Lilas", "maneuver": {"type": "turn", "modifier": "left", "location": [2.36, 48.86]}},
                        {"distance": 0.0, "name": "Rue A", "maneuver": {"type": "arrive", "location": [2.35, 48.85]}}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val p = RouteurBoucle.parserOsrm(json, paris)
        assertEquals(2450, p.distanceTotaleMetres)
        assertEquals("OpenStreetMap (OSRM)", p.source)
        assertTrue(p.instructions.any { it.direction == DirectionVirage.GAUCHE && it.nomRue == "Rue des Lilas" })
        assertTrue(p.instructions.any { it.direction == DirectionVirage.ARRIVEE })
    }

    @Test
    fun `parsing reponse openrouteservice`() {
        val json = """
            {
              "routes": [
                {
                  "summary": {"distance": 3120.4},
                  "geometry": "_p~iF~ps|U_ulLnnqC_mqNvxq`@",
                  "segments": [
                    {
                      "steps": [
                        {"type": 11, "name": "Rue de Départ", "way_points": [0, 1]},
                        {"type": 1, "name": "Boulevard Voltaire", "way_points": [1, 2]},
                        {"type": 10, "name": "-", "way_points": [2, 2]}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val p = RouteurBoucle.parserOrs(json, paris)
        assertEquals(3120, p.distanceTotaleMetres)
        assertEquals("OpenRouteService", p.source)
        assertTrue(p.instructions.any { it.direction == DirectionVirage.DROITE && it.nomRue == "Boulevard Voltaire" })
        assertTrue(p.instructions.any { it.direction == DirectionVirage.ARRIVEE && it.nomRue.isEmpty() })
    }

    @Test
    fun `reglages gps, distance au journal et sauvegarde aller-retour`() = runBlocking {
        appli.reglages.changerVitesse(Allure.FOOTING, 9.0)
        assertEquals(9.0, appli.reglages.profilVitesses.value.vitesseKmh(Allure.FOOTING), 0.01)

        appli.reglages.enregistrerDomicile(paris)
        assertEquals(paris, appli.reglages.domicile.value)

        appli.depot.ajouterSortie(
            Sortie(
                debutEpochMs = 1_766_000_000_000L,
                nomSeance = "Sortie GPS",
                terminee = true,
                dureeSecondes = 1500,
                distanceMetres = 3420,
            ),
        )
        val journal = appli.depot.journal.first()
        val sortie = journal.firstOrNull { it.nomSeance == "Sortie GPS" }
        assertNotNull(sortie)
        assertEquals(3420, sortie!!.distanceMetres)

        // Export puis réinitialisation puis import : vitesses et distance restaurées
        val json = appli.depot.exporter(appli.reglages)
        appli.reglages.changerVitesse(Allure.FOOTING, 7.0)
        appli.depot.importer(json, appli.reglages)
        assertEquals(9.0, appli.reglages.profilVitesses.value.vitesseKmh(Allure.FOOTING), 0.01)
    }

    @Test
    fun `controleur carte ne reconstruit pas le trace quand seule la position change`() {
        val mapView = MapView(appli)
        val controleur = ControleurCarte(mapView)
        val p1 = GeometrieGps.deplacer(paris, 300.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 300.0, 90.0)
        val parcours1 = ParcoursBoucle(paris, listOf(paris, p1, p2, paris), emptyList(), 900)
        val parcours2 = ParcoursBoucle(paris, listOf(paris, p2, p1, paris), emptyList(), 950)

        assertTrue(controleur.mettreAJourTrace(parcours1, 1, 2, 3, suivrePosition = true))
        assertTrue(controleur.mettreAJourPosition(paris, aUnParcours = true, suivrePosition = true, 4, 2))
        assertEquals(1, controleur.reconstructionsTrace)
        assertEquals(1, controleur.misesAJourPosition)
        assertEquals(5, mapView.overlays.size)
        val overlayCoureurInitial = mapView.overlays.last()

        // Tick identique (ex. rafraîchissement chrono 250 ms) : zéro travail
        assertFalse(controleur.mettreAJourTrace(parcours1, 1, 2, 3, suivrePosition = true))
        assertFalse(controleur.mettreAJourPosition(paris, aUnParcours = true, suivrePosition = true, 4, 2))
        assertEquals(1, controleur.reconstructionsTrace)
        assertEquals(1, controleur.misesAJourPosition)

        // Déplacements GPS successifs : seul le point coureur est déplacé sur place
        repeat(5) { i ->
            val pos = GeometrieGps.deplacer(paris, (i + 1) * 15.0, 0.0)
            assertFalse(controleur.mettreAJourTrace(parcours1, 1, 2, 3, suivrePosition = true))
            assertTrue(controleur.mettreAJourPosition(pos, aUnParcours = true, suivrePosition = true, 4, 2))
        }
        assertEquals(1, controleur.reconstructionsTrace)
        assertEquals(6, controleur.misesAJourPosition)
        assertEquals(5, mapView.overlays.size)
        assertSame(overlayCoureurInitial, mapView.overlays.last())

        // Recalcul d'un nouveau parcours : tracé reconstruit, point coureur conservé au-dessus
        assertTrue(controleur.mettreAJourTrace(parcours2, 1, 2, 3, suivrePosition = true))
        assertEquals(2, controleur.reconstructionsTrace)
        assertEquals(5, mapView.overlays.size)
        assertSame(overlayCoureurInitial, mapView.overlays.last())
    }

    @Test
    fun `routeur propage CancellationException sans tenter les replis reseau`() = runBlocking {
        val jobAnnule = Job().apply { cancel() }
        var annuleeGeneration = false
        try {
            withContext(jobAnnule) {
                RouteurBoucle.genererBoucle(paris, 3000.0, indexCap = 0, cleOrs = "cle-factice")
            }
        } catch (_: CancellationException) {
            annuleeGeneration = true
        }
        assertTrue(annuleeGeneration)

        var annuleeRecalcul = false
        try {
            withContext(jobAnnule) {
                RouteurBoucle.recalculerRetour(paris, paris, 1500.0, 0.0, cleOrs = "cle-factice")
            }
        } catch (_: CancellationException) {
            annuleeRecalcul = true
        }
        assertTrue(annuleeRecalcul)
    }
}
