package fr.fractio.core

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Coordonnées géographiques WGS84 (degrés décimaux). */
@Serializable
data class PointGps(val lat: Double, val lon: Double)

/** Projection d'une position sur une polyligne. */
data class ProjectionTrace(
    val distanceAuTraceMetres: Double,
    val distanceDepuisDepartMetres: Double,
    val indiceSegment: Int,
    val pointProjete: PointGps,
)

/** Calculs géographiques purs (Haversine, cap, projection, polyligne), sans dépendance Android. */
object GeometrieGps {
    private const val RAYON_TERRE_M = 6_371_000.0

    /** Distance en mètres entre deux points (formule de Haversine). */
    fun distanceMetres(a: PointGps, b: PointGps): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val sinLat = sin(dLat / 2.0)
        val sinLon = sin(dLon / 2.0)
        val h = sinLat * sinLat + cos(lat1) * cos(lat2) * sinLon * sinLon
        return 2.0 * RAYON_TERRE_M * atan2(sqrt(h), sqrt(max(0.0, 1.0 - h)))
    }

    /** Cap initial en degrés [0, 360) depuis [a] vers [b] (0 = Nord, 90 = Est). */
    fun capDegres(a: PointGps, b: PointGps): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    /** Point obtenu en avançant de [distanceMetres] depuis [origine] selon [capDegres]. */
    fun deplacer(origine: PointGps, distanceMetres: Double, capDegres: Double): PointGps {
        val d = distanceMetres / RAYON_TERRE_M
        val cap = Math.toRadians(capDegres)
        val lat1 = Math.toRadians(origine.lat)
        val lon1 = Math.toRadians(origine.lon)
        val lat2 = kotlin.math.asin(sin(lat1) * cos(d) + cos(lat1) * sin(d) * cos(cap))
        val lon2 = lon1 + atan2(sin(cap) * sin(d) * cos(lat1), cos(d) - sin(lat1) * sin(lat2))
        return PointGps(Math.toDegrees(lat2), Math.toDegrees(lon2))
    }

    /** Distances cumulées (en mètres) à chaque sommet de [points]. */
    fun distancesCumulees(points: List<PointGps>): DoubleArray {
        if (points.isEmpty()) return DoubleArray(0)
        val cum = DoubleArray(points.size)
        for (i in 1 until points.size) {
            cum[i] = cum[i - 1] + distanceMetres(points[i - 1], points[i])
        }
        return cum
    }

    fun longueurTraceMetres(points: List<PointGps>): Double =
        distancesCumulees(points).lastOrNull() ?: 0.0

    /**
     * Projette [point] sur la polyligne [points]. Si [depuisIndice] > 0, cherche d'abord dans une
     * fenêtre autour de l'avancement actuel (évite de sauter sur la branche retour d'une boucle),
     * avec repli sur toute la trace si la distance dépasse [seuilFenetreMetres].
     */
    fun projeterSurTrace(
        point: PointGps,
        points: List<PointGps>,
        cumulees: DoubleArray = distancesCumulees(points),
        depuisIndice: Int = 0,
        fenetreSegments: Int = 40,
        seuilFenetreMetres: Double = 60.0,
    ): ProjectionTrace {
        if (points.size < 2) {
            val p = points.firstOrNull() ?: point
            return ProjectionTrace(distanceMetres(point, p), 0.0, 0, p)
        }
        val dernierSegment = points.lastIndex - 1
        val debutFenetre = max(0, depuisIndice - 5)
        val finFenetre = min(dernierSegment, depuisIndice + fenetreSegments)

        fun chercher(de: Int, a: Int): ProjectionTrace {
            var meilleurDist = Double.POSITIVE_INFINITY
            var meilleurCum = 0.0
            var meilleurIdx = de
            var meilleurPt = points[de]
            val cosLat = cos(Math.toRadians(point.lat))
            for (i in de..a) {
                val p1 = points[i]
                val p2 = points[i + 1]
                val dx = (p2.lon - p1.lon) * cosLat
                val dy = p2.lat - p1.lat
                val len2 = dx * dx + dy * dy
                val t = if (len2 <= 1e-18) {
                    0.0
                } else {
                    val px = (point.lon - p1.lon) * cosLat
                    val py = point.lat - p1.lat
                    ((px * dx + py * dy) / len2).coerceIn(0.0, 1.0)
                }
                val proj = PointGps(p1.lat + t * (p2.lat - p1.lat), p1.lon + t * (p2.lon - p1.lon))
                val d = distanceMetres(point, proj)
                if (d < meilleurDist) {
                    meilleurDist = d
                    val segLen = cumulees[i + 1] - cumulees[i]
                    meilleurCum = cumulees[i] + t * segLen
                    meilleurIdx = i
                    meilleurPt = proj
                }
            }
            return ProjectionTrace(meilleurDist, meilleurCum, meilleurIdx, meilleurPt)
        }

        val local = chercher(debutFenetre, finFenetre)
        if (local.distanceAuTraceMetres <= seuilFenetreMetres || (debutFenetre == 0 && finFenetre == dernierSegment)) {
            return local
        }
        val global = chercher(0, dernierSegment)
        return if (global.distanceAuTraceMetres < local.distanceAuTraceMetres) global else local
    }

    /** Décode une polyligne encodée Google/Valhalla ([precision] = 6 pour Valhalla, 5 pour OSRM/ORS). */
    fun decoderPolyline(encodee: String, precision: Int = 6): List<PointGps> {
        val facteur = when (precision) {
            5 -> 1e5
            6 -> 1e6
            else -> Math.pow(10.0, precision.toDouble())
        }
        val resultat = ArrayList<PointGps>()
        var index = 0
        var lat = 0
        var lon = 0
        while (index < encodee.length) {
            var b: Int
            var decalage = 0
            var acc = 0
            do {
                b = encodee[index++].code - 63
                acc = acc or ((b and 0x1F) shl decalage)
                decalage += 5
            } while (b >= 0x20 && index < encodee.length)
            lat += if (acc and 1 != 0) (acc shr 1).inv() else (acc shr 1)

            decalage = 0
            acc = 0
            while (index < encodee.length) {
                b = encodee[index++].code - 63
                acc = acc or ((b and 0x1F) shl decalage)
                decalage += 5
                if (b < 0x20) break
            }
            lon += if (acc and 1 != 0) (acc shr 1).inv() else (acc shr 1)
            resultat.add(PointGps(lat / facteur, lon / facteur))
        }
        return resultat
    }

    /** Formate une distance en français : « 3,4 km » ou « 850 m ». */
    fun formaterDistance(metres: Int): String {
        val m = metres.coerceAtLeast(0)
        return if (m < 1000) {
            "$m m"
        } else {
            val km = m / 1000.0
            String.format(Locale.FRANCE, "%.1f km", km)
        }
    }
}
