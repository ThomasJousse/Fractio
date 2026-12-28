package fr.fractio

import android.location.Location
import android.location.LocationManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.GeometrieGps
import fr.fractio.core.PointGps
import fr.fractio.core.PointTraceAllure
import fr.fractio.core.SegmentTraceAllure
import fr.fractio.core.Sortie
import fr.fractio.core.StatAllure
import fr.fractio.core.StatsSortie
import fr.fractio.gps.CapteurGps
import fr.fractio.gps.ControleurCarteJournal
import fr.fractio.ui.EcranJournal
import fr.fractio.ui.ThemeFractio
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Tests Android du capteur GPS (fraîcheur / fournisseur) et de la carte GPS multi-allures du Journal. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class JournalCarteEtCapteurTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()
    private val paris = PointGps(48.8566, 2.3522)

    @Test
    fun `capteur gps rejette les positions perimees ou sans precision valide`() {
        val maintenantNs = 100_000_000_000L

        val fraiche = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = paris.lat
            longitude = paris.lon
            accuracy = 6f
            altitude = 42.0
            elapsedRealtimeNanos = maintenantNs - 1_500_000_000L
        }
        val mesure = CapteurGps.convertirMesureSuivi(fraiche, maintenantNs)
        assertNotNull(mesure)
        assertEquals(6f, mesure!!.precisionMetres)
        assertEquals(42.0, mesure.altitudeMetres!!, 0.01)

        val perimee = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = paris.lat
            longitude = paris.lon
            accuracy = 5f
            elapsedRealtimeNanos = maintenantNs - (CapteurGps.AGE_MAX_MESURE_SUIVI_MS + 5_000L) * 1_000_000L
        }
        assertNull(CapteurGps.convertirMesureSuivi(perimee, maintenantNs))

        val sansPrecision = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = paris.lat
            longitude = paris.lon
            elapsedRealtimeNanos = maintenantNs - 500_000_000L
        }
        assertNull(CapteurGps.convertirMesureSuivi(sansPrecision, maintenantNs))
    }

    @Test
    fun `capteur gps privilegie la puce GPS pour le suivi continu`() {
        val lm = appli.getSystemService(LocationManager::class.java)!!
        val shadow = shadowOf(lm)
        shadow.setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        shadow.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        assertEquals(LocationManager.GPS_PROVIDER, CapteurGps.fournisseurSuiviContinu(lm))
    }

    @Test
    fun `controleur carte journal colore chaque segment selon son allure et gere depart arrivee`() {
        val mapView = MapView(appli)
        val controleur = ControleurCarteJournal(mapView)
        val p1 = GeometrieGps.deplacer(paris, 200.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 200.0, 90.0)
        val segments = listOf(
            SegmentTraceAllure(Allure.MARCHE, listOf(paris, p1)),
            SegmentTraceAllure(Allure.FOOTING, listOf(p1, p2)),
        )
        val couleurs = mapOf(
            Allure.MARCHE to 0xFF11AA11.toInt(),
            Allure.FOOTING to 0xFF1155CC.toInt(),
            Allure.TEMPO to 0xFFCC9911.toInt(),
            Allure.VITE to 0xFFCC3311.toInt(),
            Allure.SPRINT to 0xFFCC1177.toInt(),
        )

        assertTrue(controleur.mettreAJourTrace(segments, couleurs, 0xFF993366.toInt(), 0xFFFFFFFF.toInt(), 0xFF00AA00.toInt(), 0xFFAA0000.toInt()))
        assertEquals(1, controleur.reconstructions)

        // 1 halo + 2 segments colorés = 3 polylignes ; parcours non fermé = 2 marqueurs (Départ + Arrivée)
        val polylines = mapView.overlays.filterIsInstance<Polyline>()
        assertEquals(3, polylines.size)
        assertEquals(couleurs.getValue(Allure.MARCHE), polylines[1].outlinePaint.color)
        assertEquals(couleurs.getValue(Allure.FOOTING), polylines[2].outlinePaint.color)
        assertEquals(2, mapView.overlays.filterIsInstance<Marker>().size)

        // Même appel : aucune reconstruction
        assertFalse(controleur.mettreAJourTrace(segments, couleurs, 0xFF993366.toInt(), 0xFFFFFFFF.toInt(), 0xFF00AA00.toInt(), 0xFFAA0000.toInt()))
        assertEquals(1, controleur.reconstructions)
    }

    @Test
    fun `journal affiche la carte gps coloree par allure et permet de l agrandir en plein ecran`() {
        val p1 = GeometrieGps.deplacer(paris, 250.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 250.0, 90.0)
        val traceAllures = listOf(
            PointTraceAllure(paris, Allure.MARCHE),
            PointTraceAllure(p1, Allure.MARCHE),
            PointTraceAllure(p2, Allure.FOOTING),
        )
        runBlocking {
            appli.depot.ajouterSortie(
                Sortie(
                    id = "sortie-carte-couleurs",
                    debutEpochMs = System.currentTimeMillis() - 3_600_000L,
                    nomSeance = "Découverte GPS",
                    terminee = true,
                    dureeSecondes = 1320,
                    distanceMetres = 2250,
                    stats = StatsSortie(
                        dureePrevueSecondes = 1320,
                        etapesTerminees = 14,
                        etapesTotales = 14,
                        parAllure = listOf(
                            StatAllure(Allure.MARCHE, 1140, 1750, 5.5),
                            StatAllure(Allure.FOOTING, 180, 500, 10.0),
                        ),
                        trace = traceAllures.map { it.point },
                        traceAllures = traceAllures,
                        avecGuidageGps = true,
                    ),
                ),
            )
        }

        compose.setContent { ThemeFractio { EcranJournal() } }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Découverte GPS", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }

        // Déplier la sortie dans le journal (replier d'abord les tendances pour libérer la hauteur écran)
        compose.onNodeWithContentDescription("Replier les tendances").performClick()
        compose.onNodeWithText("Découverte GPS", useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Parcours GPS", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Parcours GPS", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Agrandir", useUnmergedTree = true).performScrollTo().assertIsDisplayed()

        // Ouvrir la carte en plein écran puis la fermer
        compose.onNodeWithText("Agrandir", useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("22:00 · 2,3 km", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Fermer la carte").assertIsDisplayed()
        compose.onNodeWithContentDescription("Fermer la carte").performClick()
    }
}
