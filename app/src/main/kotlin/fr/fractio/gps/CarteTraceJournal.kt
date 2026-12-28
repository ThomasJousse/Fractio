package fr.fractio.gps

import android.graphics.Paint
import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import fr.fractio.core.Allure
import fr.fractio.core.GeometrieGps
import fr.fractio.core.PointGps
import fr.fractio.core.SegmentTraceAllure
import fr.fractio.ui.ApercuTraceVectoriel
import fr.fractio.ui.Washi
import fr.fractio.ui.couleurFoncee
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline

private const val TAG_CARTE_JOURNAL = "FractioCarteJournal"

/**
 * Pilote incrémental d'une [MapView] osmdroid pour le Journal :
 * affiche le tracé coloré par allure (Marche, Footing, Tempo, Vite, Sprint),
 * les flèches de sens et les marqueurs Départ / Arrivée.
 */
internal class ControleurCarteJournal(private val mapView: MapView) {

    private data class StyleJournal(
        val couleursAllures: Map<Allure, Int>,
        val couleurDefaut: Int,
        val couleurHalo: Int,
        val couleurDepart: Int,
        val couleurArrivee: Int,
    )

    private var dernierSombre: Boolean? = null
    private var derniersSegments: List<SegmentTraceAllure>? = null
    private var dernierStyle: StyleJournal? = null
    private var derniereCleCadrage: String? = null
    private val overlaysActifs = mutableListOf<Overlay>()

    internal var reconstructions: Int = 0
        private set

    fun appliquerTheme(sombre: Boolean): Boolean {
        if (dernierSombre == sombre) return false
        dernierSombre = sombre
        mapView.overlayManager.tilesOverlay.setColorFilter(if (sombre) filtreCarteSombre else null)
        return true
    }

    fun mettreAJourTrace(
        segments: List<SegmentTraceAllure>,
        couleursAllures: Map<Allure, Int>,
        couleurDefaut: Int,
        couleurHalo: Int,
        couleurDepart: Int,
        couleurArrivee: Int,
    ): Boolean {
        val style = StyleJournal(couleursAllures, couleurDefaut, couleurHalo, couleurDepart, couleurArrivee)
        if (segments == derniersSegments && style == dernierStyle) return false

        if (overlaysActifs.isNotEmpty()) {
            mapView.overlays.removeAll(overlaysActifs)
            overlaysActifs.clear()
        }
        derniersSegments = segments
        dernierStyle = style
        reconstructions++

        val tousLesPoints = extrairePointsUniques(segments)
        if (tousLesPoints.size < 2) {
            derniereCleCadrage = null
            return true
        }

        val tousGeo = tousLesPoints.map { GeoPoint(it.lat, it.lon) }
        val haloGlobal = Polyline(mapView).apply {
            setPoints(tousGeo)
            outlinePaint.color = couleurHalo
            outlinePaint.strokeWidth = 15f
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
        }
        overlaysActifs.add(haloGlobal)

        for (segment in segments) {
            if (segment.points.size < 2) continue
            val couleur = segment.allure?.let { couleursAllures[it] } ?: couleurDefaut
            val ligne = Polyline(mapView).apply {
                setPoints(segment.points.map { GeoPoint(it.lat, it.lon) })
                outlinePaint.color = couleur
                outlinePaint.strokeWidth = 9.5f
                outlinePaint.strokeCap = Paint.Cap.ROUND
                outlinePaint.strokeJoin = Paint.Join.ROUND
            }
            overlaysActifs.add(ligne)
        }

        overlaysActifs.add(FlechesSensOverlay(tousLesPoints, couleurDefaut, couleurDepart, couleurHalo))

        val depart = tousLesPoints.first()
        val arrivee = tousLesPoints.last()
        val boucleFermee = GeometrieGps.distanceMetres(depart, arrivee) <= 45.0

        if (!boucleFermee) {
            overlaysActifs.add(
                Marker(mapView).apply {
                    position = GeoPoint(arrivee.lat, arrivee.lon)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    icon = pastilleDrawable(couleurArrivee, couleurHalo, 32)
                    title = "Arrivée"
                },
            )
        }
        overlaysActifs.add(
            Marker(mapView).apply {
                position = GeoPoint(depart.lat, depart.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = pastilleDrawable(couleurDepart, couleurHalo, 36)
                title = if (boucleFermee) "Départ / Arrivée" else "Départ"
            },
        )

        mapView.overlays.addAll(overlaysActifs)

        val cle = "${tousLesPoints.size}-${depart}-${arrivee}"
        if (derniereCleCadrage != cle) {
            cadrerSurTrace(tousGeo, GeoPoint(depart.lat, depart.lon), cle)
        }
        return true
    }

    private fun extrairePointsUniques(segments: List<SegmentTraceAllure>): List<PointGps> {
        val resultat = mutableListOf<PointGps>()
        for (seg in segments) {
            for (pt in seg.points) {
                if (resultat.lastOrNull() != pt) resultat.add(pt)
            }
        }
        return resultat
    }

    private fun cadrerSurTrace(geoPts: List<GeoPoint>, repli: GeoPoint, cle: String) {
        derniereCleCadrage = cle
        val bbox = BoundingBox.fromGeoPointsSafe(geoPts)
        mapView.post {
            try {
                mapView.zoomToBoundingBox(bbox, false, 64)
            } catch (e: Exception) {
                Log.w(TAG_CARTE_JOURNAL, "Cadrage automatique impossible, recentrage sur le départ", e)
                mapView.controller.setCenter(repli)
            }
        }
    }
}

/**
 * Carte OpenStreetMap affichant le tracé d'une sortie du Journal, coloré par allure.
 * Se replie automatiquement sur un aperçu vectoriel coloré si `MapView` est indisponible.
 */
@Composable
fun CarteTraceJournal(
    segments: List<SegmentTraceAllure>,
    interactive: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sombre = Washi.estSombre
    val couleursAllures = mapOf(
        Allure.MARCHE to Allure.MARCHE.couleurFoncee.toArgb(),
        Allure.FOOTING to Allure.FOOTING.couleurFoncee.toArgb(),
        Allure.TEMPO to Allure.TEMPO.couleurFoncee.toArgb(),
        Allure.VITE to Allure.VITE.couleurFoncee.toArgb(),
        Allure.SPRINT to Allure.SPRINT.couleurFoncee.toArgb(),
    )
    val couleurDefaut = Washi.ume.toArgb()
    val couleurHalo = Washi.papier.toArgb()
    val couleurDepart = Washi.matchaFonce.toArgb()
    val couleurArrivee = Washi.ume.toArgb()

    val mapView = remember(context, interactive) {
        try {
            configurerOsmdroid(context.applicationContext)
            MapView(context).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(interactive)
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                minZoomLevel = 11.0
                maxZoomLevel = 19.0
                controller.setZoom(15.5)
            }
        } catch (e: Throwable) {
            Log.w(TAG_CARTE_JOURNAL, "Initialisation de la carte OSM impossible, repli vectoriel", e)
            null
        }
    }

    if (mapView == null) {
        ApercuTraceVectoriel(segments = segments, modifier = modifier)
        return
    }

    val controleur = remember(mapView) { ControleurCarteJournal(mapView) }

    DisposableEffect(lifecycle, mapView) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            mapView.onPause()
            mapView.onDetach()
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier.fillMaxSize(),
        update = {
            val themeModifie = controleur.appliquerTheme(sombre)
            val traceModifiee = controleur.mettreAJourTrace(
                segments = segments,
                couleursAllures = couleursAllures,
                couleurDefaut = couleurDefaut,
                couleurHalo = couleurHalo,
                couleurDepart = couleurDepart,
                couleurArrivee = couleurArrivee,
            )
            if (themeModifie || traceModifiee) {
                mapView.invalidate()
            }
        },
    )
}
