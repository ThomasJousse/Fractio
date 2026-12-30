package fr.fractio.gps

import fr.fractio.core.EvaluationBoucle
import fr.fractio.core.FormeBoucle
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.QualiteParcours
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.abs

internal const val FACTEUR_DETOUR_BOUCLE_DEFAUT = 1.32
internal const val FACTEUR_DETOUR_TRAJET_DEFAUT = 1.28
internal const val FACTEUR_DETOUR_INIT_MIN = 1.10
internal const val FACTEUR_DETOUR_INIT_MAX = 1.85
internal const val SURPLUS_DETOUR_MIN_METRES = 25.0
internal const val SURPLUS_DETOUR_INIT_MIN_METRES = 60.0
internal const val SEUIL_POINTS_CONFONDUS_METRES = 50.0
internal const val MAX_ESSAIS_CALIBRATION_BOUCLE = 4
internal const val MAX_ESSAIS_CALIBRATION_DETOUR = 5

private const val ECHELLE_BOUCLE_MIN = 1.0 / 2.6
private const val ECHELLE_BOUCLE_MAX = 1.0 / 0.75
private const val PAS_MIN_ECHELLE_BOUCLE = 0.015
private const val PAS_MIN_SURPLUS_METRES = 12.0
private const val INTERPOLATION_MIN = 0.22
private const val INTERPOLATION_MAX = 0.78

/**
 * Calibre l'échelle d'une boucle (`1 / facteurDetour`) sur jusqu'à [MAX_ESSAIS_CALIBRATION_BOUCLE]
 * passes par sécante amortie afin de converger dans la tolérance serrée de [cibleMetres].
 */
internal suspend fun calibrerBoucleUnique(
    depart: PointGps,
    cibleMetres: Double,
    cap: Double,
    horaire: Boolean,
    forme: FormeBoucle,
    tracesDejaVues: List<List<PointGps>>,
    calibrerMemeSiRecouvrement: Boolean,
    calculer: suspend (List<WaypointRoutage>) -> ParcoursBoucle,
): Pair<ParcoursBoucle, EvaluationBoucle> {
    val tolerance = toleranceDistanceBoucleMetres(cibleMetres)
    var echelle = 1.0 / FACTEUR_DETOUR_BOUCLE_DEFAUT
    var borneBas: Pair<Double, Double>? = null
    var borneHaut: Pair<Double, Double>? = null
    val echellesTestees = ArrayList<Double>(MAX_ESSAIS_CALIBRATION_BOUCLE)

    var meilleur: ParcoursBoucle? = null
    var evalMeilleur: EvaluationBoucle? = null

    for (passe in 0 until MAX_ESSAIS_CALIBRATION_BOUCLE) {
        currentCoroutineContext().ensureActive()
        echellesTestees.add(echelle)
        val facteur = 1.0 / echelle
        val wps = GenerateurWaypoints.boucle(depart, cibleMetres, cap, facteur, horaire, forme)
            .map { WaypointRoutage(it, manuel = false) }
        val candidat = calculer(wps)
        val dist = candidat.distanceTotaleMetres.toDouble()
        val eval = QualiteParcours.evaluerBoucle(
            points = candidat.points,
            distanceReelleMetres = dist,
            distanceCibleMetres = cibleMetres,
            tracesDejaVues = tracesDejaVues,
        )

        if (evalMeilleur == null || eval.score > evalMeilleur.score) {
            meilleur = candidat
            evalMeilleur = eval
        }

        val ecart = abs(dist - cibleMetres)
        if (ecart <= tolerance) break
        val geometriePropre = eval.tauxAutoChevauchement <= SEUIL_AUTO_CHEVAUCHEMENT_ACCEPTABLE
        val nouveauteOk = calibrerMemeSiRecouvrement || eval.tauxRecouvrement <= SEUIL_RECOUVREMENT_ACCEPTABLE
        if (passe == 0 && (!geometriePropre || !nouveauteOk)) break
        if (passe == MAX_ESSAIS_CALIBRATION_BOUCLE - 1) break

        if (dist < cibleMetres) {
            borneBas = mettreAJourBorneBas(borneBas, borneHaut, echelle, dist)
        } else {
            borneHaut = mettreAJourBorneHaut(borneBas, borneHaut, echelle, dist)
        }

        echelle = calculerProchaineEchelleBoucle(
            echelleCourante = echelle,
            distCourante = dist,
            cibleMetres = cibleMetres,
            borneBas = borneBas,
            borneHaut = borneHaut,
            echellesTestees = echellesTestees,
        ) ?: break
    }

    return requireNotNull(meilleur) to requireNotNull(evalMeilleur)
}

/**
 * Calibre le surplus géométrique du tronçon de détour par méthode hybride sécante/dichotomie
 * jusqu'à converger dans [toleranceMetres] de [cibleMetres] (ou atteindre [maxEssais] appels).
 */
internal suspend fun calibrerItineraireSurplus(
    points: List<PointGps>,
    fermerEnBoucle: Boolean,
    cibleMetres: Double,
    distanceBaseMetres: Double,
    directeVolOiseau: Double,
    surplusInitialMetres: Double,
    variante: Int,
    toleranceMetres: Double,
    maxEssais: Int,
    calculer: suspend (List<WaypointRoutage>) -> ParcoursBoucle,
): ParcoursBoucle {
    val sMax = (GenerateurWaypoints.DISTANCE_BOUCLE_MAX_METRES - directeVolOiseau)
        .coerceAtLeast(surplusInitialMetres * 2.0)
    val estTrajetDeuxPointsOuvert = !fermerEnBoucle && points.size == 2

    var surplus = surplusInitialMetres.coerceIn(SURPLUS_DETOUR_MIN_METRES, sMax)
    var borneBas: Pair<Double, Double>? = null
    var borneHaut: Pair<Double, Double>? = null
    val valeursTestees = ArrayList<Double>(maxEssais)

    var meilleur: ParcoursBoucle? = null
    var meilleurEcart = Double.POSITIVE_INFINITY

    for (essai in 0 until maxEssais) {
        currentCoroutineContext().ensureActive()
        valeursTestees.add(surplus)
        val waypoints = construireWaypointsItineraireSurplus(
            points = points,
            fermerEnBoucle = fermerEnBoucle,
            surplusVolOiseauMetres = surplus,
            variante = variante,
        )
        val candidat = calculer(waypoints)
        val dist = candidat.distanceTotaleMetres.toDouble()
        val ecart = abs(dist - cibleMetres)

        if (ecart < meilleurEcart) {
            meilleur = candidat
            meilleurEcart = ecart
        }
        if (ecart <= toleranceMetres) return candidat

        if (dist < cibleMetres) {
            borneBas = mettreAJourBorneBas(borneBas, borneHaut, surplus, dist)
        } else {
            borneHaut = mettreAJourBorneHaut(borneBas, borneHaut, surplus, dist)
        }

        if (essai == maxEssais - 1) break

        surplus = calculerProchainSurplus(
            surplusCourant = surplus,
            distCourante = dist,
            cibleMetres = cibleMetres,
            distanceBaseMetres = distanceBaseMetres,
            directeVolOiseau = directeVolOiseau,
            estTrajetDeuxPointsOuvert = estTrajetDeuxPointsOuvert,
            estPremierEssai = essai == 0,
            sMax = sMax,
            borneBas = borneBas,
            borneHaut = borneHaut,
            valeursTestees = valeursTestees,
        ) ?: break
    }

    return requireNotNull(meilleur)
}

private fun mettreAJourBorneBas(
    borneBas: Pair<Double, Double>?,
    borneHaut: Pair<Double, Double>?,
    parametre: Double,
    distance: Double,
): Pair<Double, Double>? {
    val valide = borneBas == null ||
        (borneHaut == null && parametre > borneBas.first) ||
        (borneHaut != null && parametre > borneBas.first && parametre < borneHaut.first)
    return if (valide) parametre to distance else borneBas
}

private fun mettreAJourBorneHaut(
    borneBas: Pair<Double, Double>?,
    borneHaut: Pair<Double, Double>?,
    parametre: Double,
    distance: Double,
): Pair<Double, Double>? {
    val valide = borneHaut == null ||
        (borneBas == null && parametre < borneHaut.first) ||
        (borneBas != null && parametre < borneHaut.first && parametre > borneBas.first)
    return if (valide) parametre to distance else borneHaut
}

private fun calculerProchaineEchelleBoucle(
    echelleCourante: Double,
    distCourante: Double,
    cibleMetres: Double,
    borneBas: Pair<Double, Double>?,
    borneHaut: Pair<Double, Double>?,
    echellesTestees: List<Double>,
): Double? {
    var suivante = if (borneBas != null && borneHaut != null && borneHaut.first > borneBas.first) {
        interpolerEntreBornes(borneBas, borneHaut, cibleMetres)
    } else if (distCourante > 1.0) {
        echelleCourante * (cibleMetres / distCourante).coerceIn(0.45, 1.8)
    } else {
        echelleCourante * 1.3
    }
    suivante = suivante.coerceIn(ECHELLE_BOUCLE_MIN, ECHELLE_BOUCLE_MAX)
    return filtrerDoublonCalibration(suivante, borneBas, borneHaut, echellesTestees, PAS_MIN_ECHELLE_BOUCLE)
}

private fun calculerProchainSurplus(
    surplusCourant: Double,
    distCourante: Double,
    cibleMetres: Double,
    distanceBaseMetres: Double,
    directeVolOiseau: Double,
    estTrajetDeuxPointsOuvert: Boolean,
    estPremierEssai: Boolean,
    sMax: Double,
    borneBas: Pair<Double, Double>?,
    borneHaut: Pair<Double, Double>?,
    valeursTestees: List<Double>,
): Double? {
    var suivant = when {
        borneBas != null && borneHaut != null && borneHaut.first > borneBas.first ->
            interpolerEntreBornes(borneBas, borneHaut, cibleMetres)

        distCourante > cibleMetres ->
            estimerSurplusPlusCourt(
                surplusCourant = surplusCourant,
                distCourante = distCourante,
                cibleMetres = cibleMetres,
                distanceBaseMetres = distanceBaseMetres,
                directeVolOiseau = directeVolOiseau,
                estTrajetDeuxPointsOuvert = estTrajetDeuxPointsOuvert,
                estPremierEssai = estPremierEssai,
            )

        else -> {
            val gain = distCourante - distanceBaseMetres
            val rallongeDemandee = (cibleMetres - distanceBaseMetres).coerceAtLeast(SURPLUS_DETOUR_INIT_MIN_METRES)
            if (gain > 40.0) {
                surplusCourant * (rallongeDemandee / gain).coerceIn(1.25, 2.8)
            } else {
                surplusCourant * 2.2 + (cibleMetres - distCourante) / FACTEUR_DETOUR_TRAJET_DEFAUT * 0.35
            }
        }
    }

    suivant = suivant.coerceIn(SURPLUS_DETOUR_MIN_METRES, sMax)
    return filtrerDoublonCalibration(suivant, borneBas, borneHaut, valeursTestees, PAS_MIN_SURPLUS_METRES)
}

private fun estimerSurplusPlusCourt(
    surplusCourant: Double,
    distCourante: Double,
    cibleMetres: Double,
    distanceBaseMetres: Double,
    directeVolOiseau: Double,
    estTrajetDeuxPointsOuvert: Boolean,
    estPremierEssai: Boolean,
): Double {
    if (estTrajetDeuxPointsOuvert && estPremierEssai && directeVolOiseau >= SEUIL_POINTS_CONFONDUS_METRES) {
        val fReel = distCourante / (directeVolOiseau + surplusCourant)
        val sEstime = (cibleMetres / fReel) - directeVolOiseau
        return if (sEstime > SURPLUS_DETOUR_MIN_METRES) {
            sEstime.coerceAtMost(surplusCourant * 0.85)
        } else {
            surplusCourant * 0.45
        }
    }
    if (distanceBaseMetres > 0.0 && distanceBaseMetres < cibleMetres && distCourante > distanceBaseMetres + 1.0) {
        val t = ((cibleMetres - distanceBaseMetres) / (distCourante - distanceBaseMetres)).coerceIn(0.2, 0.82)
        return surplusCourant * t
    }
    return surplusCourant * (cibleMetres / distCourante).coerceIn(0.25, 0.75)
}

private fun interpolerEntreBornes(
    borneBas: Pair<Double, Double>,
    borneHaut: Pair<Double, Double>,
    cibleMetres: Double,
): Double {
    val (pLow, dLow) = borneBas
    val (pHigh, dHigh) = borneHaut
    val t = if (dHigh > dLow + 1.0) {
        ((cibleMetres - dLow) / (dHigh - dLow)).coerceIn(INTERPOLATION_MIN, INTERPOLATION_MAX)
    } else {
        0.5
    }
    return pLow + t * (pHigh - pLow)
}

private fun filtrerDoublonCalibration(
    suivant: Double,
    borneBas: Pair<Double, Double>?,
    borneHaut: Pair<Double, Double>?,
    valeursTestees: List<Double>,
    pasMin: Double,
): Double? {
    if (valeursTestees.none { abs(it - suivant) < pasMin }) return suivant
    if (borneBas != null && borneHaut != null && borneHaut.first - borneBas.first > pasMin * 2.0) {
        val milieu = (borneBas.first + borneHaut.first) / 2.0
        if (valeursTestees.none { abs(it - milieu) < pasMin }) return milieu
    }
    return null
}
