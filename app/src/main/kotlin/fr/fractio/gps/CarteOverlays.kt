package fr.fractio.gps

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import fr.fractio.core.GeometrieGps
import fr.fractio.core.PointGps
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

internal fun pastilleDrawable(couleur: Int, bord: Int, taillePx: Int): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(couleur)
        setStroke(5, bord)
        setSize(taillePx, taillePx)
    }

/** Pastille d'arrivée distincte par sa couleur et son cœur clair (lisible même sans distinction de couleur). */
internal fun pastilleArriveeDrawable(couleur: Int, bord: Int, taillePx: Int): Drawable {
    val exterieur = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(couleur)
        setStroke(5, bord)
        setSize(taillePx, taillePx)
    }
    val marge = (taillePx * 0.30f).toInt().coerceAtLeast(4)
    val centre = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(bord)
    }
    return LayerDrawable(arrayOf(exterieur, centre)).apply {
        setLayerInset(1, marge, marge, marge, marge)
    }
}

/** Pastille circulaire numérotée (`1`, `2`, `3`…) pour les points de passage posés sur la carte. */
internal class PastilleNumeroteeDrawable(
    val numero: Int,
    couleurFond: Int,
    couleurBord: Int,
    couleurTexte: Int,
    private val taillePx: Int = 38,
) : Drawable() {

    private val texte = numero.toString()
    private val epaisseurBord = 4f
    private val paintFond = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = couleurFond
        style = Paint.Style.FILL
    }
    private val paintBord = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = couleurBord
        style = Paint.Style.STROKE
        strokeWidth = epaisseurBord
    }
    private val paintTexte = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = couleurTexte
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        textSize = if (texte.length >= 2) taillePx * 0.42f else taillePx * 0.48f
    }

    override fun draw(canvas: Canvas) {
        val largeur = if (bounds.width() > 0) bounds.width().toFloat() else taillePx.toFloat()
        val hauteur = if (bounds.height() > 0) bounds.height().toFloat() else taillePx.toFloat()
        val cx = if (bounds.width() > 0) bounds.exactCenterX() else largeur / 2f
        val cy = if (bounds.height() > 0) bounds.exactCenterY() else hauteur / 2f
        val rayon = (min(largeur, hauteur) / 2f - epaisseurBord / 2f).coerceAtLeast(1f)

        canvas.drawCircle(cx, cy, rayon, paintFond)
        canvas.drawCircle(cx, cy, rayon, paintBord)

        val fm = paintTexte.fontMetrics
        val yTexte = cy - (fm.descent + fm.ascent) / 2f
        canvas.drawText(texte, cx, yTexte, paintTexte)
    }

    override fun setAlpha(alpha: Int) {
        paintFond.alpha = alpha
        paintBord.alpha = alpha
        paintTexte.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paintFond.colorFilter = colorFilter
        paintBord.colorFilter = colorFilter
        paintTexte.colorFilter = colorFilter
    }

    @Deprecated("Requis par android.graphics.drawable.Drawable")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth(): Int = taillePx

    override fun getIntrinsicHeight(): Int = taillePx
}

internal fun pastilleNumeroteeDrawable(
    numero: Int,
    couleurFond: Int,
    bord: Int,
    couleurTexte: Int,
    taillePx: Int = 38,
): PastilleNumeroteeDrawable = PastilleNumeroteeDrawable(
    numero = numero,
    couleurFond = couleurFond,
    couleurBord = bord,
    couleurTexte = couleurTexte,
    taillePx = taillePx,
)

/** Point bleu lumineux représentant le coureur en direct sur la carte. */
internal class PointCoureurOverlay(
    private var point: GeoPoint,
    couleur: Int,
    bord: Int,
) : Overlay() {
    private val pixel = Point()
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

    fun definirPosition(nouveau: GeoPoint) {
        point = nouveau
    }

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        mapView.projection.toPixels(point, pixel)
        canvas.drawCircle(pixel.x.toFloat(), pixel.y.toFloat(), 28f, paintHalo)
        canvas.drawCircle(pixel.x.toFloat(), pixel.y.toFloat(), 15f, paintBord)
        canvas.drawCircle(pixel.x.toFloat(), pixel.y.toFloat(), 11f, paintCoeur)
    }
}

/** Flèches directionnelles le long de la boucle (dont une flèche verte au départ) pour lire le sens d'un coup d'œil. */
internal class FlechesSensOverlay(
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
