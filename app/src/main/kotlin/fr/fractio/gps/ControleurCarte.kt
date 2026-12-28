package fr.fractio.gps

import android.graphics.Paint
import android.util.Log
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline

/**
 * Pilote incrémental d'une [MapView] osmdroid : reconstruit le tracé uniquement quand le parcours
 * ou le thème change, et déplace le point coureur sur place sans recréer les autres calques.
 */
internal class ControleurCarte(private val mapView: MapView) {

    private data class StyleTrace(val trace: Int, val halo: Int, val depart: Int)
    private data class StylePosition(val position: Int, val halo: Int)

    private var dernierSombre: Boolean? = null
    private var dernierParcours: ParcoursBoucle? = null
    private var dernierStyleTrace: StyleTrace? = null
    private var derniereCleCadrage: String? = null
    private val overlaysTrace = mutableListOf<Overlay>()

    private var dernierePosition: PointGps? = null
    private var dernierSuivrePosition: Boolean? = null
    private var dernierStylePosition: StylePosition? = null
    private var overlayCoureur: PointCoureurOverlay? = null

    internal var reconstructionsTrace: Int = 0
        private set
    internal var misesAJourPosition: Int = 0
        private set

    fun appliquerTheme(sombre: Boolean): Boolean {
        if (dernierSombre == sombre) return false
        dernierSombre = sombre
        mapView.overlayManager.tilesOverlay.setColorFilter(if (sombre) filtreCarteSombre else null)
        return true
    }

    fun mettreAJourTrace(
        parcours: ParcoursBoucle?,
        couleurTrace: Int,
        couleurHalo: Int,
        couleurDepart: Int,
        suivrePosition: Boolean,
    ): Boolean {
        val style = StyleTrace(couleurTrace, couleurHalo, couleurDepart)
        val memeParcours = parcours === dernierParcours || parcours == dernierParcours
        if (memeParcours && style == dernierStyleTrace) {
            if (!suivrePosition && parcours != null && parcours.points.size >= 2) {
                val cle = cleCadrage(parcours)
                if (derniereCleCadrage != cle) {
                    cadrerSurParcours(parcours, cle)
                }
            }
            return false
        }

        if (overlaysTrace.isNotEmpty()) {
            mapView.overlays.removeAll(overlaysTrace)
            overlaysTrace.clear()
        }
        dernierParcours = parcours
        dernierStyleTrace = style
        reconstructionsTrace++

        if (parcours == null || parcours.points.size < 2) {
            derniereCleCadrage = null
            return true
        }

        val geoPts = parcours.points.map { GeoPoint(it.lat, it.lon) }
        val halo = Polyline(mapView).apply {
            setPoints(geoPts)
            outlinePaint.color = couleurHalo
            outlinePaint.strokeWidth = 14f
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
        }
        val trace = Polyline(mapView).apply {
            setPoints(geoPts)
            outlinePaint.color = couleurTrace
            outlinePaint.strokeWidth = 9f
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.strokeJoin = Paint.Join.ROUND
        }
        val departPt = GeoPoint(parcours.depart.lat, parcours.depart.lon)
        val marqueurDepart = Marker(mapView).apply {
            setPosition(departPt)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = pastilleDrawable(couleurDepart, couleurHalo, 36)
            title = "Départ / Arrivée"
        }

        overlaysTrace.add(halo)
        overlaysTrace.add(trace)
        overlaysTrace.add(FlechesSensOverlay(parcours.points, couleurTrace, couleurDepart, couleurHalo))
        overlaysTrace.add(marqueurDepart)
        // Insère sous l'éventuel point coureur pour que le coureur reste toujours au-dessus du tracé.
        mapView.overlays.addAll(0, overlaysTrace)

        if (!suivrePosition) {
            val cle = cleCadrage(parcours)
            if (derniereCleCadrage != cle) {
                cadrerSurParcours(parcours, cle, geoPts, departPt)
            }
        }
        return true
    }

    fun mettreAJourPosition(
        position: PointGps?,
        aUnParcours: Boolean,
        suivrePosition: Boolean,
        couleurPosition: Int,
        couleurHalo: Int,
    ): Boolean {
        val style = StylePosition(couleurPosition, couleurHalo)
        if (position == dernierePosition && suivrePosition == dernierSuivrePosition && style == dernierStylePosition) {
            return false
        }
        val styleChange = style != dernierStylePosition
        dernierePosition = position
        dernierSuivrePosition = suivrePosition
        dernierStylePosition = style
        misesAJourPosition++

        if (position == null) {
            overlayCoureur?.let {
                mapView.overlays.remove(it)
                overlayCoureur = null
            }
            return true
        }

        val posGeo = GeoPoint(position.lat, position.lon)
        val existant = overlayCoureur
        if (existant != null && !styleChange) {
            existant.definirPosition(posGeo)
            if (!mapView.overlays.contains(existant)) {
                mapView.overlays.add(existant)
            }
        } else {
            existant?.let { mapView.overlays.remove(it) }
            val nouveau = PointCoureurOverlay(posGeo, couleurPosition, couleurHalo)
            overlayCoureur = nouveau
            mapView.overlays.add(nouveau)
        }

        if (suivrePosition) {
            mapView.controller.animateTo(posGeo)
            if (mapView.zoomLevelDouble < 15.5) mapView.controller.setZoom(16.5)
        } else if (!aUnParcours) {
            mapView.controller.setCenter(posGeo)
        }
        return true
    }

    private fun cleCadrage(parcours: ParcoursBoucle): String =
        "${parcours.distanceTotaleMetres}-${parcours.points.size}-${parcours.points.firstOrNull()}"

    private fun cadrerSurParcours(
        parcours: ParcoursBoucle,
        cle: String,
        geoPts: List<GeoPoint> = parcours.points.map { GeoPoint(it.lat, it.lon) },
        departPt: GeoPoint = GeoPoint(parcours.depart.lat, parcours.depart.lon),
    ) {
        derniereCleCadrage = cle
        val bbox = BoundingBox.fromGeoPointsSafe(geoPts)
        mapView.post {
            try {
                mapView.zoomToBoundingBox(bbox, false, 72)
            } catch (e: Exception) {
                Log.w(TAG_CARTE, "Cadrage automatique impossible (${e::class.simpleName}), recentrage sur le départ")
                mapView.controller.setCenter(departPt)
            }
        }
    }
}
