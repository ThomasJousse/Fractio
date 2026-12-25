package fr.fractio.gps

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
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
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.ui.Washi
import kotlin.math.atan2
import kotlin.math.hypot
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import java.io.File

/** Filtre nuit doux (inversion de luminance + teinte sumi chaude) sur les tuiles OpenStreetMap officielles. */
private val filtreCarteSombre = ColorMatrixColorFilter(
    ColorMatrix(
        floatArrayOf(
            -0.88f, 0f, 0f, 0f, 232f,
            0f, -0.88f, 0f, 0f, 228f,
            0f, 0f, -0.85f, 0f, 236f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

private var osmdroidConfigure = false

private fun configurerOsmdroid(context: Context) {
    if (osmdroidConfigure) return
    osmdroidConfigure = true
    val cfg = Configuration.getInstance()
    cfg.userAgentValue = "Fractio-Android/${BuildConfig.VERSION_NAME} (https://github.com/ThomasJousse/Fractio)"
    val base = File(context.cacheDir, "osmdroid").apply { mkdirs() }
    cfg.osmdroidBasePath = base
    cfg.osmdroidTileCache = File(base, "tiles").apply { mkdirs() }
}

/**
 * Carte OpenStreetMap officielle gratuite (zéro clé API, adaptée au thème clair et au thème sombre)
 * affichant la boucle tracée, le point départ/domicile et la position en direct du coureur.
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
                setTileSource(TileSourceFactory.MAPNIK)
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
            mv.overlayManager.tilesOverlay.setColorFilter(if (sombre) filtreCarteSombre else null)
            mv.overlays.clear()

            if (parcours != null && parcours.points.size >= 2) {
                val geoPts = parcours.points.map { GeoPoint(it.lat, it.lon) }

                // Halo doux sous la trace pour la lisibilité sur la carte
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
                mv.overlays.add(FlechesSensOverlay(parcours.points, couleurTrace, couleurDepart, couleurHalo))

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

/** Flèches directionnelles le long de la boucle (dont une flèche verte au départ) pour lire le sens d'un coup d'œil. */
private class FlechesSensOverlay(
    points: List<PointGps>,
    couleurBoucle: Int,
    couleurDepart: Int,
    couleurHalo: Int,
) : Overlay() {

    private data class Repere(val origine: GeoPoint, val cible: GeoPoint, val estDepart: Boolean)

    private val reperes: List<Repere> = construireReperes(points)

    private val paintHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = couleurHalo
        style = Paint.Style.STROKE
        strokeWidth = 7f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val paintBoucle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = couleurBoucle
        style = Paint.Style.FILL
    }
    private val paintDepart = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = couleurDepart
        style = Paint.Style.FILL
    }
    private val cheminBoucle = creerFleche(16f)
    private val cheminDepart = creerFleche(20f)
    private val pxA = Point()
    private val pxB = Point()

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow || reperes.isEmpty()) return
        val proj = mapView.projection
        var dernierX = Float.NaN
        var dernierY = Float.NaN

        for (r in reperes) {
            proj.toPixels(r.origine, pxA)
            proj.toPixels(r.cible, pxB)
            val dx = (pxB.x - pxA.x).toFloat()
            val dy = (pxB.y - pxA.y).toFloat()
            if (hypot(dx.toDouble(), dy.toDouble()) < 1.5) continue
            if (!r.estDepart && !dernierX.isNaN() && hypot((pxA.x - dernierX).toDouble(), (pxA.y - dernierY).toDouble()) < 68.0) {
                continue
            }
            val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            val chemin = if (r.estDepart) cheminDepart else cheminBoucle
            val paint = if (r.estDepart) paintDepart else paintBoucle
            canvas.save()
            canvas.translate(pxA.x.toFloat(), pxA.y.toFloat())
            canvas.rotate(angle)
            canvas.drawPath(chemin, paintHalo)
            canvas.drawPath(chemin, paint)
            canvas.restore()
            dernierX = pxA.x.toFloat()
            dernierY = pxA.y.toFloat()
        }
    }

    private fun creerFleche(taille: Float): Path = Path().apply {
        moveTo(taille, 0f)
        lineTo(-taille * 0.85f, -taille * 0.72f)
        lineTo(-taille * 0.38f, 0f)
        lineTo(-taille * 0.85f, taille * 0.72f)
        close()
    }

    private fun construireReperes(points: List<PointGps>): List<Repere> {
        if (points.size < 2) return emptyList()
        val cum = GeometrieGps.distancesCumulees(points)
        val total = cum.lastOrNull() ?: return emptyList()
        if (total < 100.0) return emptyList()

        val resultat = mutableListOf<Repere>()
        val pasDirection = 25.0

        // Flèche de départ bien visible juste après le point de départ
        val dDepart = (total * 0.05).coerceIn(40.0, 120.0)
        resultat.add(
            Repere(
                origine = pointADistance(points, cum, dDepart),
                cible = pointADistance(points, cum, (dDepart + pasDirection).coerceAtMost(total)),
                estDepart = true,
            ),
        )

        // Flèches régulièrement espacées sur tout le reste de la boucle
        val nb = (total / 380.0).toInt().coerceIn(5, 12)
        for (k in 1..nb) {
            val d = total * (k.toDouble() / (nb + 1))
            if (d < dDepart + 100.0 || d > total - 60.0) continue
            resultat.add(
                Repere(
                    origine = pointADistance(points, cum, d),
                    cible = pointADistance(points, cum, (d + pasDirection).coerceAtMost(total)),
                    estDepart = false,
                ),
            )
        }
        return resultat
    }

    private fun pointADistance(points: List<PointGps>, cum: DoubleArray, d: Double): GeoPoint {
        val cible = d.coerceIn(0.0, cum.last())
        var bas = 0
        var haut = cum.lastIndex
        while (bas < haut) {
            val mid = (bas + haut + 1) / 2
            if (cum[mid] <= cible) bas = mid else haut = mid - 1
        }
        if (bas >= points.lastIndex) return GeoPoint(points.last().lat, points.last().lon)
        val segLen = cum[bas + 1] - cum[bas]
        val t = if (segLen <= 1e-6) 0.0 else ((cible - cum[bas]) / segLen).coerceIn(0.0, 1.0)
        val p1 = points[bas]
        val p2 = points[bas + 1]
        return GeoPoint(p1.lat + t * (p2.lat - p1.lat), p1.lon + t * (p2.lon - p1.lon))
    }
}
