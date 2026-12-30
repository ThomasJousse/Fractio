package fr.fractio.gps

import fr.fractio.core.EvaluationBoucle
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max

private const val SEUIL_FERMETURE_DEJA_PROCHE_METRES = 5.0
private const val SEUIL_FIN_PROCHE_METRES = 150.0
private const val MARGE_REJOIN_METRES = 120.0
private const val MARGE_ARRIVEE_METRES = 100.0
private const val PAS_SUITE_METRES = 300.0
private const val DISTANCE_MIN_ENTRE_POINTS_SUITE_METRES = 40.0
private const val MAX_POINTS_SUITE_RECALCUL = 10

internal const val SEUIL_AUTO_CHEVAUCHEMENT_ACCEPTABLE = 0.18
internal const val SEUIL_RECOUVREMENT_ACCEPTABLE = 0.35

private const val TOLERANCE_DETOUR_RATIO = 0.015
private const val TOLERANCE_DETOUR_MIN_METRES = 50.0
private const val TOLERANCE_DETOUR_MAX_METRES = 80.0
private const val TOLERANCE_BOUCLE_RATIO = 0.02
private const val TOLERANCE_BOUCLE_MIN_METRES = 60.0
private const val TOLERANCE_BOUCLE_MAX_METRES = 100.0

/** Tolérance de distance serrée (±50 à ±80 m) pour le calibrage précis d'un détour ±500 m. */
internal fun toleranceDistanceDetourMetres(cibleMetres: Double): Double =
    (cibleMetres * TOLERANCE_DETOUR_RATIO).coerceIn(TOLERANCE_DETOUR_MIN_METRES, TOLERANCE_DETOUR_MAX_METRES)

/** Tolérance de distance serrée (±60 à ±100 m) pour le calibrage précis d'une boucle. */
internal fun toleranceDistanceBoucleMetres(cibleMetres: Double): Double =
    (cibleMetres * TOLERANCE_BOUCLE_RATIO).coerceIn(TOLERANCE_BOUCLE_MIN_METRES, TOLERANCE_BOUCLE_MAX_METRES)

/** Indique si une boucle candidate respecte simultanément précision de distance, propreté et nouveauté. */
internal fun estBoucleSatisfaisante(
    eval: EvaluationBoucle,
    distanceReelleMetres: Double,
    distanceCibleMetres: Double,
): Boolean =
    abs(distanceReelleMetres - distanceCibleMetres) <= toleranceDistanceBoucleMetres(distanceCibleMetres) &&
        eval.tauxAutoChevauchement <= SEUIL_AUTO_CHEVAUCHEMENT_ACCEPTABLE &&
        eval.tauxRecouvrement <= SEUIL_RECOUVREMENT_ACCEPTABLE

/**
 * Construit les waypoints typés (manuel vs automatique) pour un itinéraire multi-points ouvert ou
 * fermé en boucle, en appliquant directement un surplus géométrique [surplusVolOiseauMetres] sur
 * le tronçon de détour (ou le tracé direct si [surplusVolOiseauMetres] est nul ou <= 0).
 */
internal fun construireWaypointsItineraireSurplus(
    points: List<PointGps>,
    fermerEnBoucle: Boolean,
    surplusVolOiseauMetres: Double?,
    variante: Int,
): List<WaypointRoutage> {
    if (surplusVolOiseauMetres == null || surplusVolOiseauMetres <= 0.0) {
        if (fermerEnBoucle) {
            val manuels = points.map { WaypointRoutage(it, manuel = true) }
            val dejaFerme = GeometrieGps.distanceMetres(points.first(), points.last()) <= SEUIL_FERMETURE_DEJA_PROCHE_METRES
            return if (dejaFerme) manuels else manuels + WaypointRoutage(points.first(), manuel = false)
        }
        return points.map { WaypointRoutage(it, manuel = true) }
    }

    val pts = GenerateurWaypoints.itineraireAvecSurplusDetour(
        points = points,
        fermerEnBoucle = fermerEnBoucle,
        surplusVolOiseauMetres = surplusVolOiseauMetres,
        variante = variante,
    )
    return if (fermerEnBoucle) {
        pts.mapIndexed { idx, pt -> WaypointRoutage(pt, manuel = idx < points.size) }
    } else {
        pts.mapIndexed { idx, pt -> WaypointRoutage(pt, manuel = idx < points.lastIndex || idx == pts.lastIndex) }
    }
}

/**
 * Échantillonne la suite de [parcoursActif] devant la [position] du coureur jusqu'à [destination]
 * afin qu'un recalcul hors-parcours rejoigne le reste du tracé prévu au lieu de couper en ligne droite.
 */
internal fun echantillonnerSuiteParcours(
    position: PointGps,
    parcoursActif: ParcoursBoucle,
    destination: PointGps,
    avancementMinMetres: Double = 0.0,
): List<PointGps> {
    val points = parcoursActif.points
    if (points.size < 2) return listOf(position, destination)
    val cumulees = GeometrieGps.distancesCumulees(points)
    val longueurTotale = cumulees.lastOrNull() ?: 0.0
    if (longueurTotale <= SEUIL_FIN_PROCHE_METRES) return listOf(position, destination)

    val avancementBorne = avancementMinMetres.coerceIn(0.0, longueurTotale)
    val projDist = projeterDansFenetreAvancement(
        position = position,
        points = points,
        cumulees = cumulees,
        longueurTotale = longueurTotale,
        avancementBorne = avancementBorne,
        estBoucle = parcoursActif.estBoucle,
    )
    val avancement = max(projDist, avancementBorne)
    val distanceRestante = longueurTotale - avancement
    if (distanceRestante <= SEUIL_FIN_PROCHE_METRES) return listOf(position, destination)

    val debutRejoin = (avancement + MARGE_REJOIN_METRES).coerceAtMost(longueurTotale - MARGE_ARRIVEE_METRES)
    val finEchantillonnage = longueurTotale - MARGE_ARRIVEE_METRES

    val candidats = if (finEchantillonnage <= debutRejoin) {
        listOf(pointADistance(points, cumulees, avancement + distanceRestante / 2.0))
    } else {
        val plage = finEchantillonnage - debutRejoin
        val nb = (ceil(plage / PAS_SUITE_METRES).toInt() + 1).coerceIn(2, MAX_POINTS_SUITE_RECALCUL)
        List(nb) { k ->
            val d = debutRejoin + plage * k.toDouble() / (nb - 1).toDouble()
            pointADistance(points, cumulees, d)
        }
    }

    val resultat = ArrayList<PointGps>(candidats.size + 2)
    resultat.add(position)
    for (pt in candidats) {
        if (GeometrieGps.distanceMetres(resultat.last(), pt) < DISTANCE_MIN_ENTRE_POINTS_SUITE_METRES) continue
        if (GeometrieGps.distanceMetres(pt, destination) < DISTANCE_MIN_ENTRE_POINTS_SUITE_METRES) continue
        resultat.add(pt)
    }
    resultat.add(destination)
    return resultat
}

private fun projeterDansFenetreAvancement(
    position: PointGps,
    points: List<PointGps>,
    cumulees: DoubleArray,
    longueurTotale: Double,
    avancementBorne: Double,
    estBoucle: Boolean,
): Double {
    val minDist = (avancementBorne - 150.0).coerceAtLeast(0.0)
    val maxDist = if (estBoucle && avancementBorne < longueurTotale * 0.25) {
        (avancementBorne + longueurTotale * 0.55).coerceAtMost(longueurTotale)
    } else {
        (avancementBorne + max(600.0, longueurTotale * 0.45)).coerceAtMost(longueurTotale)
    }

    var meilleurDist = Double.POSITIVE_INFINITY
    var meilleurCum = avancementBorne
    val cosLat = cos(Math.toRadians(position.lat))

    for (i in 0 until points.lastIndex) {
        if (cumulees[i + 1] < minDist || cumulees[i] > maxDist) continue
        val p1 = points[i]
        val p2 = points[i + 1]
        val dx = (p2.lon - p1.lon) * cosLat
        val dy = p2.lat - p1.lat
        val len2 = dx * dx + dy * dy
        val t = if (len2 <= 1e-18) {
            0.0
        } else {
            val px = (position.lon - p1.lon) * cosLat
            val py = position.lat - p1.lat
            ((px * dx + py * dy) / len2).coerceIn(0.0, 1.0)
        }
        val proj = PointGps(p1.lat + t * (p2.lat - p1.lat), p1.lon + t * (p2.lon - p1.lon))
        val d = GeometrieGps.distanceMetres(position, proj)
        if (d < meilleurDist) {
            meilleurDist = d
            val segLen = cumulees[i + 1] - cumulees[i]
            meilleurCum = cumulees[i] + t * segLen
        }
    }

    return if (meilleurDist.isFinite()) {
        meilleurCum
    } else {
        GeometrieGps.projeterSurTrace(position, points, cumulees).distanceDepuisDepartMetres
    }
}

private fun pointADistance(points: List<PointGps>, cumulees: DoubleArray, distance: Double): PointGps {
    val cible = distance.coerceIn(0.0, cumulees.last())
    var bas = 0
    var haut = cumulees.lastIndex
    while (bas < haut) {
        val mid = (bas + haut + 1) / 2
        if (cumulees[mid] <= cible) bas = mid else haut = mid - 1
    }
    if (bas >= points.lastIndex) return points.last()
    val segLen = cumulees[bas + 1] - cumulees[bas]
    val t = if (segLen <= 1e-6) 0.0 else ((cible - cumulees[bas]) / segLen).coerceIn(0.0, 1.0)
    val p1 = points[bas]
    val p2 = points[bas + 1]
    return PointGps(p1.lat + t * (p2.lat - p1.lat), p1.lon + t * (p2.lon - p1.lon))
}
