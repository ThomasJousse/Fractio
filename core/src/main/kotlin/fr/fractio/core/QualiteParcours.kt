package fr.fractio.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Résultat détaillé de l'évaluation qualité d'une boucle candidate. */
data class EvaluationBoucle(
    val score: Double,
    val ecartRelatifDistance: Double,
    val tauxAutoChevauchement: Double,
    val tauxRecouvrement: Double,
)

/**
 * Analyseur pur évaluant la qualité géométrique et la nouveauté d'un tracé GPS :
 * - [tauxAutoChevauchement] : détecte les allers-retours et portions répétées au sein du tracé ;
 * - [tauxRecouvrement] : mesure la proximité point à point avec des tracés déjà vus ou courus ;
 * - [scoreBoucle] / [evaluerBoucle] : combine précision de distance, absence d'allers-retours et nouveauté.
 */
object QualiteParcours {

    const val RAYON_PROXIMITE_DEFAUT_METRES = 35.0
    const val ECART_MIN_TRACE_DEFAUT_METRES = 150.0
    const val PAS_ECHANTILLONNAGE_DEFAUT_METRES = 25.0

    private const val METRES_PAR_DEGRE_LAT = PI * 6_371_000.0 / 180.0
    private const val POIDS_ECART_DISTANCE = 1.6
    private const val POIDS_AUTO_CHEVAUCHEMENT = 1.8
    private const val POIDS_RECOUVREMENT = 1.5

    private data class Echantillon(val point: PointGps, val distanceCumulee: Double)
    private data class PointPlan(val x: Double, val y: Double, val distanceCumulee: Double)

    /**
     * Proportion dans `[0.0, 1.0]` du tracé [points] qui repasse à moins de [rayonMetres]
     * d'une autre portion du même tracé éloignée d'au moins [ecartMinTraceMetres] le long du parcours.
     *
     * Une boucle propre renvoie ~`0.0` ; un aller-retour strict tend vers `1.0`.
     */
    fun tauxAutoChevauchement(
        points: List<PointGps>,
        rayonMetres: Double = RAYON_PROXIMITE_DEFAUT_METRES,
        ecartMinTraceMetres: Double = ECART_MIN_TRACE_DEFAUT_METRES,
        pasMetres: Double = PAS_ECHANTILLONNAGE_DEFAUT_METRES,
    ): Double {
        if (points.size < 2 || rayonMetres <= 0.0) return 0.0
        val echantillons = echantillonner(points, pasMetres.coerceAtLeast(1.0))
        val longueurTotale = echantillons.lastOrNull()?.distanceCumulee ?: 0.0
        if (echantillons.size < 3 || longueurTotale < rayonMetres * 2.0) return 0.0

        val estFermee = GeometrieGps.distanceMetres(points.first(), points.last()) <=
            ParcoursBoucle.SEUIL_BOUCLE_FERMEE_METRES
        val ecartEffectif = min(
            ecartMinTraceMetres.coerceAtLeast(rayonMetres * 2.0),
            max(rayonMetres * 2.0, longueurTotale * 0.2),
        )

        val origine = echantillons.first().point
        val cosLat = max(cos(Math.toRadians(origine.lat)), 0.05)
        val plans = echantillons.map { projeterPlan(it, origine, cosLat) }
        val grille = construireGrille(plans, rayonMetres)
        val rayonCarre = rayonMetres * rayonMetres

        var nbChevauches = 0
        for (p in plans) {
            if (aVoisinAutoChevauche(p, grille, rayonMetres, rayonCarre, ecartEffectif, longueurTotale, estFermee)) {
                nbChevauches++
            }
        }
        return (nbChevauches.toDouble() / plans.size).coerceIn(0.0, 1.0)
    }

    /**
     * Proportion dans `[0.0, 1.0]` des points du tracé [candidat] situés à moins de [rayonMetres]
     * d'au moins un point d'un des tracés de [references].
     *
     * Renvoie `0.0` si [candidat] ou [references] est vide, et `1.0` si [candidat] suit entièrement
     * des portions déjà présentes dans [references] (même en sens inverse ou combinées).
     */
    fun tauxRecouvrement(
        candidat: List<PointGps>,
        references: List<List<PointGps>>,
        rayonMetres: Double = RAYON_PROXIMITE_DEFAUT_METRES,
        pasMetres: Double = PAS_ECHANTILLONNAGE_DEFAUT_METRES,
    ): Double {
        if (candidat.isEmpty() || references.isEmpty() || rayonMetres <= 0.0) return 0.0
        val pas = pasMetres.coerceAtLeast(1.0)
        val echCandidat = echantillonner(candidat, pas)
        if (echCandidat.isEmpty()) return 0.0

        val origine = echCandidat.first().point
        val cosLat = max(cos(Math.toRadians(origine.lat)), 0.05)
        val plansCandidat = echCandidat.map { projeterPlan(it, origine, cosLat) }

        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        for (i in echCandidat.indices) {
            val pt = echCandidat[i].point
            val pl = plansCandidat[i]
            if (pt.lat < minLat) minLat = pt.lat
            if (pt.lat > maxLat) maxLat = pt.lat
            if (pl.x < minX) minX = pl.x
            if (pl.x > maxX) maxX = pl.x
            if (pl.y < minY) minY = pl.y
            if (pl.y > maxY) maxY = pl.y
        }
        val margeDegLat = (rayonMetres / METRES_PAR_DEGRE_LAT) + 0.01

        val pointsRefPlans = ArrayList<PointPlan>()
        for (ref in references) {
            if (ref.isEmpty()) continue
            val echRef = echantillonner(ref, pas)
            for (ech in echRef) {
                if (ech.point.lat < minLat - margeDegLat || ech.point.lat > maxLat + margeDegLat) continue
                val pl = projeterPlan(ech, origine, cosLat)
                if (pl.x in (minX - rayonMetres)..(maxX + rayonMetres) &&
                    pl.y in (minY - rayonMetres)..(maxY + rayonMetres)
                ) {
                    pointsRefPlans.add(pl)
                }
            }
        }
        if (pointsRefPlans.isEmpty()) return 0.0

        val grilleRef = construireGrille(pointsRefPlans, rayonMetres)
        val rayonCarre = rayonMetres * rayonMetres

        var nbRecouverts = 0
        for (p in plansCandidat) {
            if (aVoisinProche(p, grilleRef, rayonMetres, rayonCarre)) {
                nbRecouverts++
            }
        }
        return (nbRecouverts.toDouble() / plansCandidat.size).coerceIn(0.0, 1.0)
    }

    /**
     * Évalue une boucle candidate sur trois critères : écart relatif à [distanceCibleMetres],
     * [tauxAutoChevauchement] et [tauxRecouvrement] par rapport à [tracesDejaVues].
     *
     * Le score retourné est dans `[0.0, 1.0]` : plus il est élevé, meilleure est la boucle (`1.0` = idéal).
     */
    fun evaluerBoucle(
        points: List<PointGps>,
        distanceReelleMetres: Double,
        distanceCibleMetres: Double,
        tracesDejaVues: List<List<PointGps>> = emptyList(),
        rayonMetres: Double = RAYON_PROXIMITE_DEFAUT_METRES,
    ): EvaluationBoucle {
        if (points.size < 2 || distanceReelleMetres <= 0.0 || distanceCibleMetres <= 0.0) {
            return EvaluationBoucle(
                score = 0.0,
                ecartRelatifDistance = 1.0,
                tauxAutoChevauchement = 0.0,
                tauxRecouvrement = 0.0,
            )
        }
        val ecartRelatif = abs(distanceReelleMetres - distanceCibleMetres) / distanceCibleMetres
        val autoChevauchement = tauxAutoChevauchement(points, rayonMetres = rayonMetres)
        val recouvrement = tauxRecouvrement(points, tracesDejaVues, rayonMetres = rayonMetres)
        val penalite = POIDS_ECART_DISTANCE * ecartRelatif +
            POIDS_AUTO_CHEVAUCHEMENT * autoChevauchement +
            POIDS_RECOUVREMENT * recouvrement
        val score = (1.0 / (1.0 + penalite)).coerceIn(0.0, 1.0)
        return EvaluationBoucle(
            score = score,
            ecartRelatifDistance = ecartRelatif,
            tauxAutoChevauchement = autoChevauchement,
            tauxRecouvrement = recouvrement,
        )
    }

    /** Score global dans `[0.0, 1.0]` (plus élevé = meilleur, `1.0` = idéal). */
    fun scoreBoucle(
        points: List<PointGps>,
        distanceReelleMetres: Double,
        distanceCibleMetres: Double,
        tracesDejaVues: List<List<PointGps>> = emptyList(),
        rayonMetres: Double = RAYON_PROXIMITE_DEFAUT_METRES,
    ): Double = evaluerBoucle(
        points = points,
        distanceReelleMetres = distanceReelleMetres,
        distanceCibleMetres = distanceCibleMetres,
        tracesDejaVues = tracesDejaVues,
        rayonMetres = rayonMetres,
    ).score

    /** Surcharge pratique évaluant directement un [ParcoursBoucle]. */
    fun scoreBoucle(
        parcours: ParcoursBoucle,
        distanceCibleMetres: Double,
        tracesDejaVues: List<List<PointGps>> = emptyList(),
        rayonMetres: Double = RAYON_PROXIMITE_DEFAUT_METRES,
    ): Double = scoreBoucle(
        points = parcours.points,
        distanceReelleMetres = parcours.distanceTotaleMetres.toDouble(),
        distanceCibleMetres = distanceCibleMetres,
        tracesDejaVues = tracesDejaVues,
        rayonMetres = rayonMetres,
    )

    private fun echantillonner(points: List<PointGps>, pasMetres: Double): List<Echantillon> {
        if (points.isEmpty()) return emptyList()
        if (points.size == 1) return listOf(Echantillon(points.first(), 0.0))

        val resultat = ArrayList<Echantillon>()
        resultat.add(Echantillon(points.first(), 0.0))
        var cumulee = 0.0
        var prochainSeuil = pasMetres

        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            val segLen = GeometrieGps.distanceMetres(a, b)
            if (segLen <= 1e-6) continue
            while (cumulee + segLen >= prochainSeuil) {
                val t = (prochainSeuil - cumulee) / segLen
                val pt = PointGps(
                    lat = a.lat + t * (b.lat - a.lat),
                    lon = a.lon + t * (b.lon - a.lon),
                )
                resultat.add(Echantillon(pt, prochainSeuil))
                prochainSeuil += pasMetres
            }
            cumulee += segLen
        }
        if (cumulee - resultat.last().distanceCumulee > 1e-3) {
            resultat.add(Echantillon(points.last(), cumulee))
        }
        return resultat
    }

    private fun projeterPlan(echantillon: Echantillon, origine: PointGps, cosLat: Double): PointPlan {
        val dLat = echantillon.point.lat - origine.lat
        val dLon = ((echantillon.point.lon - origine.lon + 540.0) % 360.0) - 180.0
        return PointPlan(
            x = dLon * METRES_PAR_DEGRE_LAT * cosLat,
            y = dLat * METRES_PAR_DEGRE_LAT,
            distanceCumulee = echantillon.distanceCumulee,
        )
    }

    private fun construireGrille(points: List<PointPlan>, tailleCellule: Double): Map<Long, List<PointPlan>> {
        val grille = HashMap<Long, MutableList<PointPlan>>(points.size * 2)
        for (p in points) {
            val cle = cleCellule(
                cx = floor(p.x / tailleCellule).toInt(),
                cy = floor(p.y / tailleCellule).toInt(),
            )
            grille.getOrPut(cle) { ArrayList(4) }.add(p)
        }
        return grille
    }

    private fun aVoisinAutoChevauche(
        p: PointPlan,
        grille: Map<Long, List<PointPlan>>,
        tailleCellule: Double,
        rayonCarre: Double,
        ecartMinMetres: Double,
        longueurTotale: Double,
        estFermee: Boolean,
    ): Boolean {
        val cx = floor(p.x / tailleCellule).toInt()
        val cy = floor(p.y / tailleCellule).toInt()
        for (dxCell in -1..1) {
            for (dyCell in -1..1) {
                val voisins = grille[cleCellule(cx + dxCell, cy + dyCell)] ?: continue
                for (autre in voisins) {
                    val diff = abs(p.distanceCumulee - autre.distanceCumulee)
                    val ecartLeLong = if (estFermee) min(diff, longueurTotale - diff) else diff
                    if (ecartLeLong < ecartMinMetres) continue
                    val dx = p.x - autre.x
                    val dy = p.y - autre.y
                    if (dx * dx + dy * dy <= rayonCarre) return true
                }
            }
        }
        return false
    }

    private fun aVoisinProche(
        p: PointPlan,
        grille: Map<Long, List<PointPlan>>,
        tailleCellule: Double,
        rayonCarre: Double,
    ): Boolean {
        val cx = floor(p.x / tailleCellule).toInt()
        val cy = floor(p.y / tailleCellule).toInt()
        for (dxCell in -1..1) {
            for (dyCell in -1..1) {
                val voisins = grille[cleCellule(cx + dxCell, cy + dyCell)] ?: continue
                for (autre in voisins) {
                    val dx = p.x - autre.x
                    val dy = p.y - autre.y
                    if (dx * dx + dy * dy <= rayonCarre) return true
                }
            }
        }
        return false
    }

    private fun cleCellule(cx: Int, cy: Int): Long =
        (cx.toLong() shl 32) xor (cy.toLong() and 0xFFFF_FFFFL)
}
