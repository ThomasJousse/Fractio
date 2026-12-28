package fr.fractio

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.AnnoncesGps
import fr.fractio.core.DirectionVirage
import fr.fractio.core.EtatGuidage
import fr.fractio.core.GeometrieGps
import fr.fractio.core.InstructionGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.gps.RouteurBoucle
import fr.fractio.ui.BandeauDirection
import fr.fractio.ui.ThemeFractio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.pow
import kotlin.math.roundToInt

/** Tests unitaires et UI dédiés au guidage vocal dans les ronds-points (Valhalla, OSRM, ORS). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RondsPointsGuidageTest {

    @get:Rule
    val regleCompose = createComposeRule()

    private val paris = PointGps(48.8566, 2.3522)

    private data class TraceRondPoint(
        val points: List<PointGps>,
        val indexEntree: Int,
        val indexSortie: Int,
        val distEntree: Double,
        val distSortie: Double,
    )

    private fun traceRondPoint(capSortieDegres: Double): TraceRondPoint {
        val entree = GeometrieGps.deplacer(paris, 100.0, 0.0)
        val rayon = 18.0
        val centre = GeometrieGps.deplacer(entree, rayon, 0.0)
        val points = mutableListOf(paris, GeometrieGps.deplacer(paris, 50.0, 0.0), entree)
        val indexEntree = points.lastIndex

        val angleParcouru = when (capSortieDegres) {
            90.0 -> 90.0
            0.0 -> 180.0
            270.0 -> 270.0
            180.0 -> 360.0
            else -> ((90.0 - capSortieDegres) + 360.0) % 360.0
        }
        val nbSegments = (angleParcouru / 90.0 * 6).toInt().coerceAtLeast(1)
        for (i in 1..nbSegments) {
            val azimuth = (180.0 - angleParcouru * i / nbSegments + 360.0) % 360.0
            points += GeometrieGps.deplacer(centre, rayon, azimuth)
        }
        val indexSortie = points.lastIndex
        val sortie = points.last()
        points += GeometrieGps.deplacer(sortie, 50.0, capSortieDegres)
        points += GeometrieGps.deplacer(sortie, 100.0, capSortieDegres)

        val cum = GeometrieGps.distancesCumulees(points)
        return TraceRondPoint(points, indexEntree, indexSortie, cum[indexEntree], cum[indexSortie])
    }

    private fun encoderPolyline(points: List<PointGps>, precision: Int): String {
        val facteur = 10.0.pow(precision)
        val sortie = StringBuilder()
        var latPrec = 0
        var lonPrec = 0

        fun ecrire(valeur: Int) {
            var v = if (valeur < 0) (valeur shl 1).inv() else (valeur shl 1)
            while (v >= 0x20) {
                sortie.append(((0x20 or (v and 0x1F)) + 63).toChar())
                v = v shr 5
            }
            sortie.append((v + 63).toChar())
        }

        for (p in points) {
            val lat = (p.lat * facteur).roundToInt()
            val lon = (p.lon * facteur).roundToInt()
            ecrire(lat - latPrec)
            ecrire(lon - lonPrec)
            latPrec = lat
            lonPrec = lon
        }
        return sortie.toString()
    }

    @Test
    fun `valhalla fusionne entree et sortie de rond-point et supprime les annonces faibles`() {
        val trace = traceRondPoint(capSortieDegres = 270.0)
        val shape = encoderPolyline(trace.points, precision = 6)
        val json = """
            {
              "trip": {
                "legs": [
                  {
                    "shape": "$shape",
                    "maneuvers": [
                      {"type": 1, "begin_shape_index": 0, "end_shape_index": 1, "street_names": ["Rue de Départ"]},
                      {"type": 18, "begin_shape_index": ${trace.indexEntree - 1}, "end_shape_index": ${trace.indexEntree}, "street_names": ["Déport"]},
                      {"type": 26, "begin_shape_index": ${trace.indexEntree}, "end_shape_index": ${trace.indexSortie}, "street_names": ["Rond-point de l'Étoile"], "roundabout_exit_count": 3},
                      {"type": 19, "begin_shape_index": ${trace.indexEntree + 2}, "end_shape_index": ${trace.indexEntree + 3}, "street_names": ["Anneau"]},
                      {"type": 27, "begin_shape_index": ${trace.indexSortie}, "end_shape_index": ${trace.points.lastIndex}, "street_names": ["Boulevard Voltaire"]},
                      {"type": 4, "begin_shape_index": ${trace.points.lastIndex}, "end_shape_index": ${trace.points.lastIndex}}
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val parcours = RouteurBoucle.parserValhalla(json, paris)
        assertEquals(listOf(DirectionVirage.DEPART, DirectionVirage.ROND_POINT, DirectionVirage.ARRIVEE), parcours.instructions.map { it.direction })
        val rp = parcours.instructions[1]
        assertEquals(3, rp.sortieRondPoint)
        assertEquals(DirectionVirage.GAUCHE, rp.directionSortieRondPoint)
        assertEquals("Boulevard Voltaire", rp.nomRue)
        assertEquals(
            "Au rond-point, à gauche, troisième sortie, Boulevard Voltaire",
            AnnoncesGps.annonceDirection(rp),
        )
    }

    @Test
    fun `osrm ignore le modifier d'entree du rond-point et fusionne exit roundabout`() {
        val trace = traceRondPoint(capSortieDegres = 0.0)
        val geom = encoderPolyline(trace.points, precision = 5)
        val dRing = trace.distSortie - trace.distEntree
        val dExit = GeometrieGps.longueurTraceMetres(trace.points) - trace.distSortie
        val ptEntree = trace.points[trace.indexEntree]
        val ptSortie = trace.points[trace.indexSortie]
        val ptFin = trace.points.last()
        val json = """
            {
              "routes": [
                {
                  "distance": ${GeometrieGps.longueurTraceMetres(trace.points)},
                  "geometry": "$geom",
                  "legs": [
                    {
                      "steps": [
                        {"distance": ${trace.distEntree}, "name": "Rue A", "maneuver": {"type": "depart", "location": [${paris.lon}, ${paris.lat}]}},
                        {"distance": $dRing, "name": "Rond-point Central", "maneuver": {"type": "roundabout", "modifier": "right", "exit": 2, "location": [${ptEntree.lon}, ${ptEntree.lat}]}},
                        {"distance": $dExit, "name": "Avenue Pasteur", "maneuver": {"type": "exit roundabout", "modifier": "right", "location": [${ptSortie.lon}, ${ptSortie.lat}]}},
                        {"distance": 0.0, "name": "Avenue Pasteur", "maneuver": {"type": "arrive", "location": [${ptFin.lon}, ${ptFin.lat}]}}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val parcours = RouteurBoucle.parserOsrm(json, paris)
        val rp = parcours.instructions.single { it.direction == DirectionVirage.ROND_POINT }
        assertEquals(2, rp.sortieRondPoint)
        assertEquals(DirectionVirage.TOUT_DROIT, rp.directionSortieRondPoint)
        assertEquals("Avenue Pasteur", rp.nomRue)
        assertEquals(
            "Au rond-point, tout droit, deuxième sortie, Avenue Pasteur",
            AnnoncesGps.annonceDirection(rp),
        )
    }

    @Test
    fun `osrm gere rotary et roundabout turn ainsi que la suppression des chicanes`() {
        val p1 = GeometrieGps.deplacer(paris, 100.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 100.0, 270.0)
        val geomMini = encoderPolyline(listOf(paris, p1, p2), precision = 5)
        val jsonMini = """
            {
              "routes": [
                {
                  "distance": 200.0,
                  "geometry": "$geomMini",
                  "legs": [
                    {
                      "steps": [
                        {"distance": 100.0, "name": "Rue A", "maneuver": {"type": "depart", "location": [${paris.lon}, ${paris.lat}]}},
                        {"distance": 100.0, "name": "Rue des Lilas", "maneuver": {"type": "roundabout turn", "modifier": "left", "location": [${p1.lon}, ${p1.lat}]}},
                        {"distance": 0.0, "name": "Rue des Lilas", "maneuver": {"type": "arrive", "location": [${p2.lon}, ${p2.lat}]}}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val mini = RouteurBoucle.parserOsrm(jsonMini, paris)
        val rpMini = mini.instructions.single { it.direction == DirectionVirage.ROND_POINT }
        assertEquals(DirectionVirage.GAUCHE, rpMini.directionSortieRondPoint)
        assertEquals("Au rond-point, à gauche, Rue des Lilas", AnnoncesGps.annonceDirection(rpMini))

        // Rotary + exit rotary + chicane parasite
        val traceRotary = traceRondPoint(capSortieDegres = 90.0)
        val geomRotary = encoderPolyline(traceRotary.points, precision = 5)
        val dRing = traceRotary.distSortie - traceRotary.distEntree
        val dExit = GeometrieGps.longueurTraceMetres(traceRotary.points) - traceRotary.distSortie
        val jsonRotary = """
            {
              "routes": [
                {
                  "distance": ${GeometrieGps.longueurTraceMetres(traceRotary.points)},
                  "geometry": "$geomRotary",
                  "legs": [
                    {
                      "steps": [
                        {"distance": ${traceRotary.distEntree}, "name": "Rue A", "maneuver": {"type": "depart", "location": [${paris.lon}, ${paris.lat}]}},
                        {"distance": $dRing, "name": "Place Royale", "maneuver": {"type": "rotary", "modifier": "slight right", "exit": 1, "location": [${traceRotary.points[traceRotary.indexEntree].lon}, ${traceRotary.points[traceRotary.indexEntree].lat}]}},
                        {"distance": 10.0, "name": "Rue Victor Hugo", "maneuver": {"type": "exit rotary", "modifier": "right", "location": [${traceRotary.points[traceRotary.indexSortie].lon}, ${traceRotary.points[traceRotary.indexSortie].lat}]}},
                        {"distance": ${dExit - 10.0}, "name": "Rue Victor Hugo", "maneuver": {"type": "continue", "modifier": "slight left", "location": [${traceRotary.points[traceRotary.indexSortie + 1].lon}, ${traceRotary.points[traceRotary.indexSortie + 1].lat}]}},
                        {"distance": 0.0, "name": "Rue Victor Hugo", "maneuver": {"type": "arrive", "location": [${traceRotary.points.last().lon}, ${traceRotary.points.last().lat}]}}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val rotary = RouteurBoucle.parserOsrm(jsonRotary, paris)
        assertEquals(listOf(DirectionVirage.DEPART, DirectionVirage.ROND_POINT, DirectionVirage.ARRIVEE), rotary.instructions.map { it.direction })
        val rpRotary = rotary.instructions[1]
        assertEquals(1, rpRotary.sortieRondPoint)
        assertEquals(DirectionVirage.DROITE, rpRotary.directionSortieRondPoint)
        assertEquals("Rue Victor Hugo", rpRotary.nomRue)

        // Géométrie trop courte sur « roundabout turn » : repli sur le modifier OSRM
        val court = GeometrieGps.deplacer(paris, 2.0, 0.0)
        val geomCourt = encoderPolyline(listOf(paris, court), precision = 5)
        val jsonCourt = """
            {
              "routes": [
                {
                  "distance": 2.0,
                  "geometry": "$geomCourt",
                  "legs": [
                    {
                      "steps": [
                        {"distance": 1.0, "name": "Rue A", "maneuver": {"type": "depart", "location": [${paris.lon}, ${paris.lat}]}},
                        {"distance": 1.0, "name": "Impasse Droite", "maneuver": {"type": "roundabout turn", "modifier": "right", "location": [${paris.lon}, ${paris.lat}]}},
                        {"distance": 0.0, "name": "Impasse Droite", "maneuver": {"type": "arrive", "location": [${court.lon}, ${court.lat}]}}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val repli = RouteurBoucle.parserOsrm(jsonCourt, paris)
        val rpRepli = repli.instructions.single { it.direction == DirectionVirage.ROND_POINT }
        assertEquals(DirectionVirage.DROITE, rpRepli.directionSortieRondPoint)
        assertEquals("Au rond-point, à droite, Impasse Droite", AnnoncesGps.annonceDirection(rpRepli))
    }

    @Test
    fun `openrouteservice fusionne type 7 et type 8 et conserve la direction globale`() {
        val trace = traceRondPoint(capSortieDegres = 0.0)
        val geom = encoderPolyline(trace.points, precision = 5)
        val json = """
            {
              "routes": [
                {
                  "summary": {"distance": ${GeometrieGps.longueurTraceMetres(trace.points)}},
                  "geometry": "$geom",
                  "segments": [
                    {
                      "steps": [
                        {"type": 11, "name": "Rue de Départ", "way_points": [0, ${trace.indexEntree}]},
                        {"type": 7, "name": "-", "exit_number": 2, "way_points": [${trace.indexEntree}, ${trace.indexSortie}]},
                        {"type": 4, "name": "Anneau", "way_points": [${trace.indexEntree + 2}, ${trace.indexEntree + 4}]},
                        {"type": 8, "name": "Rue de la Paix", "way_points": [${trace.indexSortie}, ${trace.points.lastIndex}]},
                        {"type": 10, "name": "-", "way_points": [${trace.points.lastIndex}, ${trace.points.lastIndex}]}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val parcours = RouteurBoucle.parserOrs(json)
        assertEquals(listOf(DirectionVirage.DEPART, DirectionVirage.ROND_POINT, DirectionVirage.ARRIVEE), parcours.instructions.map { it.direction })
        val rp = parcours.instructions[1]
        assertEquals(2, rp.sortieRondPoint)
        assertEquals(DirectionVirage.TOUT_DROIT, rp.directionSortieRondPoint)
        assertEquals("Rue de la Paix", rp.nomRue)
        assertTrue(parcours.instructions.none { it.direction == DirectionVirage.LEGER_GAUCHE })
    }

    @Test
    fun `bandeauDirection affiche l'annonce reformulee de rond-point avec l'icone adaptee`() {
        val instr = InstructionGps(
            direction = DirectionVirage.ROND_POINT,
            nomRue = "Boulevard Voltaire",
            point = paris,
            distanceDepuisDepartMetres = 400.0,
            sortieRondPoint = 3,
            directionSortieRondPoint = DirectionVirage.GAUCHE,
        )
        val parcours = ParcoursBoucle(paris, listOf(paris, GeometrieGps.deplacer(paris, 400.0, 0.0)), listOf(instr), 400)
        val guidage = EtatGuidage(parcours, paris, instr, 40, 360, 40, horsParcours = false)

        regleCompose.setContent {
            ThemeFractio {
                BandeauDirection(guidage = guidage, carteOuverte = false, onBasculerCarte = {})
            }
        }

        regleCompose.onNodeWithText("◎").assertIsDisplayed()
        regleCompose.onNodeWithText("Au rond-point, à gauche, troisième sortie, Boulevard Voltaire").assertIsDisplayed()
    }

    @Test
    fun `osrm gere les coordonnees location partielles ou invalides sans echouer`() {
        val trace = traceRondPoint(capSortieDegres = 90.0)
        val geom = encoderPolyline(trace.points, precision = 5)
        val dRing = trace.distSortie - trace.distEntree
        val dExit = GeometrieGps.longueurTraceMetres(trace.points) - trace.distSortie
        val json = """
            {
              "routes": [
                {
                  "distance": ${GeometrieGps.longueurTraceMetres(trace.points)},
                  "geometry": "$geom",
                  "legs": [
                    {
                      "steps": [
                        {"distance": ${trace.distEntree}, "name": "Rue Départ", "maneuver": {"type": "depart", "location": [${paris.lon}]}},
                        {"distance": $dRing, "name": "Rond-point", "maneuver": {"type": "roundabout", "exit": 1, "location": ["invalide", ${paris.lat}]}},
                        {"distance": 30.0, "name": "Avenue Sortie", "maneuver": {"type": "exit roundabout", "location": [${paris.lon}, null]}},
                        {"distance": 30.0, "name": "Rue Droite", "maneuver": {"type": "turn", "modifier": "right", "location": [${paris.lon}, null]}},
                        {"distance": ${(dExit - 60.0).coerceAtLeast(10.0)}, "name": "Rue Gauche", "maneuver": {"type": "turn", "modifier": "left", "location": null}},
                        {"distance": 0.0, "name": "Rue Gauche", "maneuver": {"type": "arrive", "location": [{}, ${paris.lat}]}}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val parcours = RouteurBoucle.parserOsrm(json, paris)
        assertEquals(
            listOf(
                DirectionVirage.DEPART,
                DirectionVirage.ROND_POINT,
                DirectionVirage.DROITE,
                DirectionVirage.GAUCHE,
                DirectionVirage.ARRIVEE,
            ),
            parcours.instructions.map { it.direction },
        )
        assertTrue(parcours.instructions.all { it.point == paris })
        val rp = parcours.instructions[1]
        assertEquals("Avenue Sortie", rp.nomRue)
        assertEquals(DirectionVirage.DROITE, rp.directionSortieRondPoint)
    }
}
