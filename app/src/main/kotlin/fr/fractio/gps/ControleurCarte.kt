package fr.fractio.gps

import android.graphics.Paint
import android.util.Log
import fr.fractio.core.FiltreDeplacementGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline

/**
 * Pilote incrémental d'une [MapView] osmdroid : reconstruit le tracé uniquement quand le parcours
 * ou le thème change, déplace le point coureur sur place sans recréer les autres calques, affiche
 * des marqueurs Départ/Arrivée distincts pour les trajets ouverts A→B et gère l'appui sur la carte.
 */
internal class ControleurCarte(private val mapView: MapView) {

    private data class StyleTrace(
        val trace: Int,
        val halo: Int,
        val depart: Int,
        val arrivee: Int,
    )

    private data class StylePosition(val position: Int, val halo: Int)

    private data class EtatSelection(
        val depart: PointGps?,
        val arrivee: PointGps?,
        val couleurDepart: Int,
        val couleurArrivee: Int,
        val couleurHalo: Int,
    )

    private data class EtatPointsPassage(
        val points: List<PointGps>,
        val couleurFond: Int,
        val couleurHalo: Int,
        val couleurTexte: Int,
    )

    internal class RecepteurAppuiCarte(
        var onAppui: ((PointGps) -> Unit)? = null,
    ) : MapEventsReceiver {
        override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
            val callback = onAppui ?: return false
            val pt = p ?: return false
            val point = PointGps(pt.latitude, pt.longitude)
            if (!FiltreDeplacementGps.estPointValide(point)) return false
            callback(point)
            return true
        }

        override fun longPressHelper(p: GeoPoint?): Boolean = false
    }

    private var dernierSombre: Boolean? = null
    private var dernierParcours: ParcoursBoucle? = null
    private var dernierStyleTrace: StyleTrace? = null
    private var derniereCleCadrage: String? = null
    private val overlaysTrace = mutableListOf<Overlay>()

    private var dernierEtatSelection: EtatSelection? = null
    private val overlaysSelection = mutableListOf<Overlay>()

    private var dernierEtatPointsPassage: EtatPointsPassage? = null
    private val overlaysPointsPassage = mutableListOf<Overlay>()

    private var dernierePosition: PointGps? = null
    private var dernierSuivrePosition: Boolean? = null
    private var dernierStylePosition: StylePosition? = null
    private var overlayCoureur: PointCoureurOverlay? = null

    internal val recepteurAppui = RecepteurAppuiCarte()
    private var overlayAppui: MapEventsOverlay? = null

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

    fun mettreAJourAppuiCarte(onAppuiCarte: ((PointGps) -> Unit)?): Boolean {
        recepteurAppui.onAppui = onAppuiCarte
        if (onAppuiCarte == null) {
            val existant = overlayAppui ?: return false
            mapView.overlays.remove(existant)
            overlayAppui = null
            return true
        }
        val existant = overlayAppui
        if (existant != null) {
            if (!mapView.overlays.contains(existant)) {
                mapView.overlays.add(0, existant)
                return true
            }
            return false
        }
        val nouveau = MapEventsOverlay(recepteurAppui)
        overlayAppui = nouveau
        mapView.overlays.add(0, nouveau)
        return true
    }

    fun mettreAJourTrace(
        parcours: ParcoursBoucle?,
        couleurTrace: Int,
        couleurHalo: Int,
        couleurDepart: Int,
        suivrePosition: Boolean,
        couleurArrivee: Int = couleurDepart,
    ): Boolean {
        val style = StyleTrace(couleurTrace, couleurHalo, couleurDepart, couleurArrivee)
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
        val estBoucle = parcours.estBoucle
        val departPt = GeoPoint(parcours.depart.lat, parcours.depart.lon)
        val marqueurDepart = Marker(mapView).apply {
            setPosition(departPt)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = pastilleDrawable(couleurDepart, couleurHalo, 36)
            title = if (estBoucle) TITRE_DEPART_ARRIVEE else TITRE_DEPART
        }

        overlaysTrace.add(halo)
        overlaysTrace.add(trace)
        overlaysTrace.add(FlechesSensOverlay(parcours.points, couleurTrace, couleurDepart, couleurHalo))
        overlaysTrace.add(marqueurDepart)
        if (!estBoucle) {
            val arriveePt = GeoPoint(parcours.arrivee.lat, parcours.arrivee.lon)
            val marqueurArrivee = Marker(mapView).apply {
                setPosition(arriveePt)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = pastilleArriveeDrawable(couleurArrivee, couleurHalo, 38)
                title = TITRE_ARRIVEE
            }
            overlaysTrace.add(marqueurArrivee)
        }
        // Insère juste après l'éventuel récepteur d'appui et sous le point coureur.
        mapView.overlays.addAll(indexInsertionTrace(), overlaysTrace)

        if (!suivrePosition) {
            val cle = cleCadrage(parcours)
            if (derniereCleCadrage != cle) {
                cadrerSurParcours(parcours, cle, geoPts, departPt)
            }
        }
        return true
    }

    /**
     * Affiche des marqueurs Départ/Arrivée autonomes lorsqu'aucun parcours calculé n'est encore affiché
     * (ex. pendant la sélection des points sur la carte ou pendant le calcul de l'itinéraire).
     */
    fun mettreAJourPointsSelection(
        pointDepart: PointGps?,
        pointArrivee: PointGps?,
        aUnParcours: Boolean,
        couleurDepart: Int,
        couleurArrivee: Int,
        couleurHalo: Int,
    ): Boolean {
        val departEffectif = if (aUnParcours) null else pointDepart
        val arriveeEffectif = if (aUnParcours) null else pointArrivee
        val nouvelEtat = EtatSelection(departEffectif, arriveeEffectif, couleurDepart, couleurArrivee, couleurHalo)
        if (nouvelEtat == dernierEtatSelection) return false
        dernierEtatSelection = nouvelEtat

        if (overlaysSelection.isNotEmpty()) {
            mapView.overlays.removeAll(overlaysSelection)
            overlaysSelection.clear()
        }
        if (departEffectif == null && arriveeEffectif == null) return true

        val geoPts = mutableListOf<GeoPoint>()
        if (departEffectif != null) {
            val pt = GeoPoint(departEffectif.lat, departEffectif.lon)
            geoPts += pt
            overlaysSelection += Marker(mapView).apply {
                setPosition(pt)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = pastilleDrawable(couleurDepart, couleurHalo, 36)
                title = TITRE_DEPART
            }
        }
        if (arriveeEffectif != null) {
            val pt = GeoPoint(arriveeEffectif.lat, arriveeEffectif.lon)
            geoPts += pt
            overlaysSelection += Marker(mapView).apply {
                setPosition(pt)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = pastilleArriveeDrawable(couleurArrivee, couleurHalo, 38)
                title = TITRE_ARRIVEE
            }
        }

        val idx = (indexInsertionTrace() + overlaysTrace.size).coerceAtMost(indexAvantCoureur())
        mapView.overlays.addAll(idx, overlaysSelection)

        if (geoPts.size == 1) {
            mapView.controller.setCenter(geoPts.first())
        } else if (geoPts.size >= 2) {
            val bbox = BoundingBox.fromGeoPointsSafe(geoPts)
            mapView.post {
                try {
                    mapView.zoomToBoundingBox(bbox, false, 96)
                } catch (e: Exception) {
                    Log.w(TAG_CARTE, "Cadrage des points impossible (${e::class.simpleName})")
                    mapView.controller.setCenter(geoPts.first())
                }
            }
        }
        return true
    }

    /**
     * Affiche des pastilles numérotées (`1`, `2`, `3`…) pour tous les points de passage posés sur la
     * carte, y compris par-dessus le tracé calculé (sous le point coureur) tout en laissant Départ
     * et Arrivée distincts.
     */
    fun mettreAJourPointsPassage(
        pointsPassage: List<PointGps>,
        couleurFond: Int,
        couleurHalo: Int,
        couleurTexte: Int,
    ): Boolean {
        val pointsValides = pointsPassage.filter { FiltreDeplacementGps.estPointValide(it) }
        val nouvelEtat = EtatPointsPassage(pointsValides, couleurFond, couleurHalo, couleurTexte)
        if (nouvelEtat == dernierEtatPointsPassage) return false
        dernierEtatPointsPassage = nouvelEtat

        if (overlaysPointsPassage.isNotEmpty()) {
            mapView.overlays.removeAll(overlaysPointsPassage)
            overlaysPointsPassage.clear()
        }
        if (pointsValides.isEmpty()) return true

        for ((index, pt) in pointsValides.withIndex()) {
            val numero = index + 1
            overlaysPointsPassage += Marker(mapView).apply {
                setPosition(GeoPoint(pt.lat, pt.lon))
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = pastilleNumeroteeDrawable(
                    numero = numero,
                    couleurFond = couleurFond,
                    bord = couleurHalo,
                    couleurTexte = couleurTexte,
                    taillePx = 38,
                )
                title = titrePointPassage(numero)
            }
        }

        val idx = (indexInsertionTrace() + overlaysTrace.size + overlaysSelection.size)
            .coerceAtMost(indexAvantCoureur())
        mapView.overlays.addAll(idx, overlaysPointsPassage)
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
        } else if (!aUnParcours && overlaysSelection.isEmpty() && overlaysPointsPassage.isEmpty()) {
            mapView.controller.setCenter(posGeo)
        }
        return true
    }

    private fun indexInsertionTrace(): Int =
        if (overlayAppui != null && mapView.overlays.firstOrNull() === overlayAppui) 1 else 0

    private fun indexAvantCoureur(): Int =
        overlayCoureur?.let { mapView.overlays.indexOf(it) }?.takeIf { it >= 0 } ?: mapView.overlays.size

    private fun cleCadrage(parcours: ParcoursBoucle): String =
        "${parcours.distanceTotaleMetres}-${parcours.points.size}-${parcours.points.firstOrNull()}-${parcours.points.lastOrNull()}"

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

    companion object {
        internal const val TITRE_DEPART_ARRIVEE = "Départ / Arrivée"
        internal const val TITRE_DEPART = "Départ"
        internal const val TITRE_ARRIVEE = "Arrivée"
        internal fun titrePointPassage(numero: Int): String = "Point $numero"
    }
}
