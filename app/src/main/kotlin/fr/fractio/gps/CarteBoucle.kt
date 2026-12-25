package fr.fractio.gps

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import fr.fractio.BuildConfig
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.ui.Washi
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import java.io.File

private val tuilesClaires = XYTileSource(
    "CartoVoyager",
    0,
    19,
    256,
    ".png",
    arrayOf(
        "https://a.basemaps.cartocdn.com/rastertiles/voyager/",
        "https://b.basemaps.cartocdn.com/rastertiles/voyager/",
        "https://c.basemaps.cartocdn.com/rastertiles/voyager/",
    ),
    "© OpenStreetMap · © CARTO",
)

private val tuilesSombres = XYTileSource(
    "CartoDarkMatter",
    0,
    19,
    256,
    ".png",
    arrayOf(
        "https://a.basemaps.cartocdn.com/dark_all/",
        "https://b.basemaps.cartocdn.com/dark_all/",
        "https://c.basemaps.cartocdn.com/dark_all/",
    ),
    "© OpenStreetMap · © CARTO",
)

private var osmdroidConfigure = false

private fun configurerOsmdroid(context: Context) {
    if (osmdroidConfigure) return
    osmdroidConfigure = true
    val cfg = Configuration.getInstance()
    cfg.userAgentValue = "Fractio-Android/${BuildConfig.VERSION_NAME}"
    val base = File(context.cacheDir, "osmdroid").apply { mkdirs() }
    cfg.osmdroidBasePath = base
    cfg.osmdroidTileCache = File(base, "tiles").apply { mkdirs() }
}

/**
 * Carte OpenStreetMap légère (Carto Voyager en clair / Dark Matter en sombre) affichant
 * la boucle tracée, le point départ/domicile et la position en direct du coureur.
 */
@Composable
fun CarteBoucle(
    parcours: ParcoursBoucle?,
    position: PointGps?,
    modifier: Modifier = Modifier,
    suivrePosition: Boolean = false,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sombre = Washi.estSombre
    val couleurTrace = Washi.ume.toArgb()
    val couleurHalo = Washi.papier.toArgb()
    val couleurDepart = Washi.matchaFonce.toArgb()
    val couleurPosition = Washi.mizuFonce.toArgb()
    val fondAttente = Washi.papierFonce

    val mapView = remember(context) {
        try {
            configurerOsmdroid(context.applicationContext)
            MapView(context).apply {
                setMultiTouchControls(true)
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                minZoomLevel = 11.0
                maxZoomLevel = 19.0
                controller.setZoom(15.5)
            }
        } catch (_: Throwable) {
            null
        }
    }

    if (mapView == null) {
        Box(modifier.background(fondAttente), contentAlignment = Alignment.Center) {
            Text("Carte indisponible")
        }
        return
    }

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
        update = { mv ->
            val sourceAttendue = if (sombre) tuilesSombres else tuilesClaires
            if (mv.tileProvider.tileSource.name() != sourceAttendue.name()) {
                mv.setTileSource(sourceAttendue)
            }
            mv.overlays.clear()

            if (parcours != null && parcours.points.size >= 2) {
                val geoPts = parcours.points.map { GeoPoint(it.lat, it.lon) }

                // Halo doux sous la trace pour la lisibilité sur toutes les tuiles
                val halo = Polyline(mv).apply {
                    setPoints(geoPts)
                    outlinePaint.color = couleurHalo
                    outlinePaint.strokeWidth = 14f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                }
                val trace = Polyline(mv).apply {
                    setPoints(geoPts)
                    outlinePaint.color = couleurTrace
                    outlinePaint.strokeWidth = 9f
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                }
                mv.overlays.add(halo)
                mv.overlays.add(trace)

                // Repère Départ / Arrivée (chez moi)
                val departPt = GeoPoint(parcours.depart.lat, parcours.depart.lon)
                val marqueurDepart = Marker(mv).apply {
                    setPosition(departPt)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    icon = pastilleDrawable(couleurDepart, couleurHalo, 36)
                    title = "Départ / Arrivée"
                }
                mv.overlays.add(marqueurDepart)

                val cleCadrage = "${parcours.distanceTotaleMetres}-${parcours.points.size}-${parcours.points.firstOrNull()}"
                if (!suivrePosition && mv.tag != cleCadrage) {
                    mv.tag = cleCadrage
                    val bbox = BoundingBox.fromGeoPointsSafe(geoPts)
                    mv.post {
                        try {
                            mv.zoomToBoundingBox(bbox, false, 72)
                        } catch (_: Exception) {
                            mv.controller.setCenter(departPt)
                        }
                    }
                }
            }

            if (position != null) {
                val posGeo = GeoPoint(position.lat, position.lon)
                mv.overlays.add(PointCoureurOverlay(posGeo, couleurPosition, couleurHalo))
                if (suivrePosition) {
                    mv.controller.animateTo(posGeo)
                    if (mv.zoomLevelDouble < 15.5) mv.controller.setZoom(16.5)
                } else if (parcours == null) {
                    mv.controller.setCenter(posGeo)
                }
            }

            mv.invalidate()
        },
    )
}

private fun pastilleDrawable(couleur: Int, bord: Int, taillePx: Int): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(couleur)
        setStroke(5, bord)
        setSize(taillePx, taillePx)
    }

/** Point bleu lumineux représentant le coureur en direct sur la carte. */
private class PointCoureurOverlay(
    private val point: GeoPoint,
    couleur: Int,
    bord: Int,
) : Overlay() {
    private val paintHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = couleur
        alpha = 64
        style = Paint.Style.FILL
    }
    private val paintBord = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = bord
        style = Paint.Style.FILL
    }
    private val paintCoeur = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = couleur
        style = Paint.Style.FILL
    }

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        val pt = mapView.projection.toPixels(point, null)
        canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 28f, paintHalo)
        canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 15f, paintBord)
        canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 11f, paintCoeur)
    }
}
