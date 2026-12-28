package fr.fractio.core

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Tronçon continu du tracé GPS couru à une même allure (ou null pour les anciennes sorties sans allure). */
data class SegmentTraceAllure(
    val allure: Allure?,
    val points: List<PointGps>,
)

/** Utilitaires purs pour découper et simplifier un tracé GPS coloré par allure. */
object TraceAllureUtil {

    /**
     * Découpe une suite de [PointTraceAllure] en segments contigus par allure.
     * Chaque arête `points[i - 1] -> points[i]` prend l'allure de `points[i]`, avec sommet commun
     * aux transitions pour un rendu continu sur la carte.
     */
    fun decouperSegments(points: List<PointTraceAllure>): List<SegmentTraceAllure> {
        if (points.size < 2) return emptyList()
        val resultat = mutableListOf<SegmentTraceAllure>()
        var allureCourante = points[1].allure
        var courant = mutableListOf(points[0].point, points[1].point)

        for (i in 2 until points.size) {
            val pt = points[i]
            if (pt.allure == allureCourante) {
                courant.add(pt.point)
            } else {
                resultat.add(SegmentTraceAllure(allureCourante, courant.toList()))
                allureCourante = pt.allure
                courant = mutableListOf(points[i - 1].point, pt.point)
            }
        }
        resultat.add(SegmentTraceAllure(allureCourante, courant.toList()))
        return resultat
    }

    /**
     * Retourne les segments à afficher sur la carte du Journal :
     * 1. tracé réel coloré par allure (`traceAllures`),
     * 2. repli sur le tracé réel monochrome (`trace`, anciennes sorties),
     * 3. repli sur la boucle guidée (`parcoursGuide`) si aucun tracé réel n'a été capté.
     */
    fun segmentsPourJournal(stats: StatsSortie?): List<SegmentTraceAllure> {
        if (stats == null) return emptyList()
        if (stats.traceAllures.size >= 2) return decouperSegments(stats.traceAllures)
        if (stats.trace.size >= 2) return listOf(SegmentTraceAllure(null, stats.trace))
        val guide = stats.parcoursGuide?.points.orEmpty()
        if (guide.size >= 2) return listOf(SegmentTraceAllure(null, guide))
        return emptyList()
    }

    /** Vrai si la carte du journal repose sur le tracé réellement enregistré (et non sur la seule boucle prévue). */
    fun estTraceReel(stats: StatsSortie?): Boolean =
        stats != null && (stats.traceAllures.size >= 2 || stats.trace.size >= 2)

    /** Liste ordonnée des allures distinctes présentes dans [segments] (selon l'ordre de [Allure]). */
    fun alluresPresentes(segments: List<SegmentTraceAllure>): List<Allure> {
        val presentes = segments.mapNotNull { it.allure }.toSet()
        return Allure.entries.filter { it in presentes }
    }

    /**
     * Simplifie [points] à au plus [maxPoints] sommets en conservant systématiquement :
     * - le départ et l'arrivée,
     * - chaque changement d'allure,
     * - les virages les plus marqués (distance perpendiculaire façon Douglas-Peucker).
     */
    fun simplifierTraceAllures(points: List<PointTraceAllure>, maxPoints: Int): List<PointTraceAllure> {
        if (points.size <= maxPoints || maxPoints < 2) return points.toList()

        // Indices obligatoires : extrémités et transitions d'allure
        val obligatoires = BooleanArray(points.size)
        obligatoires[0] = true
        obligatoires[points.lastIndex] = true
        for (i in 1 until points.size) {
            if (points[i].allure != points[i - 1].allure) {
                obligatoires[i - 1] = true
                obligatoires[i] = true
            }
        }

        val indicesObligatoires = obligatoires.indices.filter { obligatoires[it] }
        if (indicesObligatoires.size >= maxPoints) {
            // Cas extrême avec énormément de transitions : échantillonnage régulier sur les transitions
            return echantillonnerUniforme(indicesObligatoires.map { points[it] }, maxPoints)
        }

        // Sélection incrémentale des sommets les plus éloignés (par écart perpendiculaire) entre ancres.
        val gardes = indicesObligatoires.toMutableList()
        while (gardes.size < maxPoints) {
            var meilleurIdx = -1
            var meilleureDist = -1.0
            var posInsertion = -1

            for (k in 0 until gardes.lastIndex) {
                val deb = gardes[k]
                val fin = gardes[k + 1]
                if (fin - deb <= 1) continue
                val pA = points[deb].point
                val pB = points[fin].point
                for (i in (deb + 1) until fin) {
                    val d = distancePerpendiculaireMetres(points[i].point, pA, pB)
                    if (d > meilleureDist) {
                        meilleureDist = d
                        meilleurIdx = i
                        posInsertion = k + 1
                    }
                }
            }
            if (meilleurIdx < 0) break
            gardes.add(posInsertion, meilleurIdx)
        }

        return gardes.map { points[it] }
    }

    private fun echantillonnerUniforme(points: List<PointTraceAllure>, maxPoints: Int): List<PointTraceAllure> {
        if (points.size <= maxPoints) return points
        val res = ArrayList<PointTraceAllure>(maxPoints)
        val pas = (points.size - 1).toDouble() / (maxPoints - 1)
        for (i in 0 until maxPoints - 1) {
            res.add(points[(i * pas).roundToInt()])
        }
        res.add(points.last())
        return res
    }

    private fun distancePerpendiculaireMetres(p: PointGps, a: PointGps, b: PointGps): Double {
        val cosLat = cos(Math.toRadians((a.lat + b.lat) * 0.5))
        val mParDegLat = 111_320.0
        val mParDegLon = 111_320.0 * cosLat
        val ax = a.lon * mParDegLon
        val ay = a.lat * mParDegLat
        val bx = b.lon * mParDegLon
        val by = b.lat * mParDegLat
        val px = p.lon * mParDegLon
        val py = p.lat * mParDegLat
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 <= 1e-9) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }
}
