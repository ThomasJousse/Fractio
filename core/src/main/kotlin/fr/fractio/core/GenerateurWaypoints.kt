package fr.fractio.core

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Orientation cardinale choisie pour piloter le départ d'une boucle. */
enum class CapCardinal(
    val libelleCourt: String,
    val libelle: String,
    val degres: Double,
) {
    NORD("N", "Nord", 0.0),
    EST("E", "Est", 90.0),
    SUD("S", "Sud", 180.0),
    OUEST("O", "Ouest", 270.0),
}

/** Gabarit géométrique utilisé pour placer les points de passage d'une boucle automatique. */
enum class FormeBoucle {
    /** Boucle quasi-circulaire à 4 sommets (départ + 3 points de passage). */
    CERCLE,

    /** Boucle allongée dans l'axe du cap (départ + 3 points de passage). */
    ELLIPSE_ALLONGEE,

    /** Boucle asymétrique décalée à gauche de l'axe du cap (départ + 3 points de passage). */
    ASYMETRIQUE_GAUCHE,

    /** Boucle asymétrique décalée à droite de l'axe du cap (départ + 3 points de passage). */
    ASYMETRIQUE_DROITE,

    /** Boucle pentagonale à 5 sommets (départ + 4 points de passage). */
    PENTAGONE,
}

/**
 * Calcule les points de passage pour former des boucles variées autour du point de départ,
 * des boucles avec points de passage obligés, des trajets multi-points et des retours ajustés.
 */
object GenerateurWaypoints {

    const val DISTANCE_BOUCLE_MIN_METRES = 600.0
    const val DISTANCE_BOUCLE_MAX_METRES = 45_000.0
    const val PAS_DISTANCE_BOUCLE_METRES = 500
    const val PAS_RALLONGE_TRAJET_METRES = 500

    private const val SEUIL_POINTS_CONFONDUS_METRES = 50.0
    private const val SURPLUS_DETOUR_MIN_METRES = 15.0
    private const val RATIO_GRANDE_ARCHE = 1.75
    private const val RATIO_PERIMETRE_BOUCLE = 0.90
    private const val FACTEUR_DETOUR_MIN = 0.75
    private const val FACTEUR_DETOUR_MAX = 3.0
    private const val RAYON_BOUCLE_CONFONDU_MIN_METRES = 45.0
    private const val PERIMETRE_CARRE_PAR_RAYON = 5.656854249492381 // 4 * sqrt(2)
    private const val ITERATIONS_CALIBRATION_DETOUR = 28
    private const val NOMBRE_VARIANTES_TRAJET = 6

    /**
     * 16 orientations (pas de 22,5°) dispersées avec des sauts angulaires de 112,5° à 157,5°
     * entre deux index consécutifs pour varier réellement à chaque « Autre boucle ».
     */
    private val CAPS = doubleArrayOf(
        0.0, 135.0, 270.0, 45.0,
        180.0, 315.0, 90.0, 225.0,
        22.5, 157.5, 292.5, 67.5,
        202.5, 337.5, 112.5, 247.5,
    )

    /** 7 variantes d'angle autour d'un cap cardinal (restant dans le quadrant ± 40°). */
    private val DECALAGES_VARIANTE = doubleArrayOf(0.0, 22.0, -22.0, 38.0, -38.0, 11.0, -11.0)

    val NOMBRE_ORIENTATIONS: Int get() = CAPS.size
    val NOMBRE_VARIANTES_CAP: Int get() = DECALAGES_VARIANTE.size

    fun capPourIndex(index: Int): Double = CAPS[indiceNormalise(index, CAPS.size)]

    /** Retourne le cap en degrés pour un choix cardinal éventuel et sa variante (7 valeurs dispersées). */
    fun capPourChoix(capChoisi: CapCardinal?, indexCap: Int, variante: Int = 0): Double {
        if (capChoisi == null) return capPourIndex(indexCap)
        val idx = indiceNormalise(variante, DECALAGES_VARIANTE.size)
        return (capChoisi.degres + DECALAGES_VARIANTE[idx] + 360.0) % 360.0
    }

    /** Sélectionne un gabarit de boucle en cyclant sur toutes les formes disponibles. */
    fun formePourIndex(index: Int): FormeBoucle {
        val formes = FormeBoucle.entries
        return formes[indiceNormalise(index, formes.size)]
    }

    /**
     * Génère les points de passage formant une boucle fermée [depart -> P1 -> ... -> Pk -> depart]
     * selon l'orientation [capDegres], le [sensHoraire] et le gabarit [forme], calibrée pour une
     * distance routière proche de [distanceCibleMetres].
     *
     * Sur un réseau piéton urbain/chemins, la distance routière vaut environ [facteurDetour] (~1,32)
     * fois le périmètre à vol d'oiseau.
     */
    fun boucle(
        depart: PointGps,
        distanceCibleMetres: Double,
        capDegres: Double,
        facteurDetour: Double = 1.32,
        sensHoraire: Boolean = true,
        forme: FormeBoucle = FormeBoucle.CERCLE,
    ): List<PointGps> {
        val cible = distanceCibleMetres.coerceIn(DISTANCE_BOUCLE_MIN_METRES, DISTANCE_BOUCLE_MAX_METRES)
        val facteur = facteurDetour.coerceIn(FACTEUR_DETOUR_MIN, FACTEUR_DETOUR_MAX)
        if (forme == FormeBoucle.CERCLE) {
            return boucleCercle(depart, cible, capDegres, facteur, sensHoraire)
        }
        val sommetsUnitaires = sommetsUnitairesBoucle(forme)
        val perimetreUnitaire = perimetreBoucleLocale(sommetsUnitaires)
        val cibleVolOiseau = (cible / facteur) * RATIO_PERIMETRE_BOUCLE
        val echelle = (cibleVolOiseau / perimetreUnitaire).coerceAtLeast(60.0)
        val ordonnes = if (sensHoraire) sommetsUnitaires else sommetsUnitaires.asReversed()
        return buildList(ordonnes.size + 2) {
            add(depart)
            for ((x, y) in ordonnes) {
                add(deplacerDansRepere(depart, capDegres, x * echelle, y * echelle, coteDroit = true))
            }
            add(depart)
        }
    }

    /**
     * Génère une boucle fermée partant de [depart], passant obligatoirement par tous les
     * [pointsPassage] dans l'ordre, puis revenant à [depart].
     *
     * Si [distanceCibleMetres] dépasse la distance déjà couverte par la boucle directe, un détour
     * calibré est inséré sur le tronçon de retour (dernier point de passage → [depart]) afin
     * d'approcher la distance visée sans jamais perdre aucun point de passage.
     */
    fun boucleAvecPoints(
        depart: PointGps,
        pointsPassage: List<PointGps>,
        distanceCibleMetres: Double? = null,
        variante: Int = 0,
        facteurDetour: Double = 1.32,
    ): List<PointGps> {
        if (pointsPassage.isEmpty()) {
            if (distanceCibleMetres == null) return listOf(depart, depart)
            val sensHoraire = indiceNormalise(variante / CAPS.size, 2) == 0
            return boucle(
                depart = depart,
                distanceCibleMetres = distanceCibleMetres,
                capDegres = capPourIndex(variante),
                facteurDetour = facteurDetour,
                sensHoraire = sensHoraire,
                forme = formePourIndex(variante),
            )
        }

        val prefixe = buildList(pointsPassage.size + 1) {
            add(depart)
            addAll(pointsPassage)
        }
        if (distanceCibleMetres == null) {
            return prefixe + depart
        }

        val cible = distanceCibleMetres.coerceAtMost(DISTANCE_BOUCLE_MAX_METRES)
        val facteur = facteurDetour.coerceIn(FACTEUR_DETOUR_MIN, FACTEUR_DETOUR_MAX)
        val cibleVolOiseau = cible / facteur
        val longueurFixe = GeometrieGps.longueurTraceMetres(prefixe)
        val dernierPassage = pointsPassage.last()
        val retourDirect = GeometrieGps.distanceMetres(dernierPassage, depart)
        val surplusRetourVolOiseau = cibleVolOiseau - longueurFixe - retourDirect

        if (surplusRetourVolOiseau <= SURPLUS_DETOUR_MIN_METRES) {
            return prefixe + depart
        }

        return itineraireAvecSurplusDetour(
            points = prefixe,
            fermerEnBoucle = true,
            surplusVolOiseauMetres = surplusRetourVolOiseau,
            variante = variante,
        )
    }

    /**
     * Construit les points de passage pour rentrer de [position] vers [domicile] en visant
     * [distanceRestanteCibleMetres]. Si le chemin direct est déjà assez long, rentre directement ;
     * sinon ajoute un détour latéral calibré pour coller au temps restant.
     */
    fun retourAjuste(
        position: PointGps,
        domicile: PointGps,
        distanceRestanteCibleMetres: Double,
        capActuelDegres: Double,
        facteurDetour: Double = 1.28,
    ): List<PointGps> {
        val directe = GeometrieGps.distanceMetres(position, domicile)
        val cibleVolOiseau = (distanceRestanteCibleMetres / facteurDetour).coerceAtLeast(directe)
        if (cibleVolOiseau <= directe * 1.12 || distanceRestanteCibleMetres < 400.0) {
            return listOf(position, domicile)
        }
        val demiBase = directe / 2.0
        val cote = cibleVolOiseau / 2.0
        val h = sqrt(max(0.0, cote * cote - demiBase * demiBase)).coerceAtMost(cibleVolOiseau * 0.45)
        val capRetour = GeometrieGps.capDegres(position, domicile)
        val milieu = GeometrieGps.deplacer(position, demiBase, capRetour)
        val ecartCap = ((capActuelDegres - capRetour + 540.0) % 360.0) - 180.0
        val coteLateral = if (ecartCap >= 0.0) (capRetour + 90.0) % 360.0 else (capRetour + 270.0) % 360.0
        val detour = GeometrieGps.deplacer(milieu, h, coteLateral)
        return listOf(position, detour, domicile)
    }

    /**
     * Génère les points de passage pour un trajet piéton [depart] → [arrivee], direct ou avec
     * rallonge de distance jusqu'à [distanceCibleMetres].
     *
     * [variante] alterne le côté du détour (pair = droite, impair = gauche) et son profil
     * (centré, décalé vers le départ, décalé vers l'arrivée) pour varier les propositions.
     */
    fun trajet(
        depart: PointGps,
        arrivee: PointGps,
        distanceCibleMetres: Double? = null,
        variante: Int = 0,
        facteurDetour: Double = 1.28,
    ): List<PointGps> {
        if (distanceCibleMetres == null) return listOf(depart, arrivee)

        val cible = distanceCibleMetres.coerceAtMost(DISTANCE_BOUCLE_MAX_METRES)
        val facteur = facteurDetour.coerceIn(FACTEUR_DETOUR_MIN, FACTEUR_DETOUR_MAX)
        val directe = GeometrieGps.distanceMetres(depart, arrivee)

        if (directe < SEUIL_POINTS_CONFONDUS_METRES) {
            if (cible < DISTANCE_BOUCLE_MIN_METRES) return listOf(depart, arrivee)
            val sensHoraire = indiceNormalise(variante, 2) == 0
            val bouclePts = boucle(
                depart = depart,
                distanceCibleMetres = cible,
                capDegres = capPourIndex(variante),
                facteurDetour = facteur,
                sensHoraire = sensHoraire,
            )
            return bouclePts.dropLast(1) + arrivee
        }

        val surplusVolOiseau = (cible / facteur) - directe
        return trajetAvecSurplusVolOiseau(depart, arrivee, surplusVolOiseau, variante)
    }

    /**
     * Génère les points de passage pour un trajet [depart] → [arrivee] dont le tracé à vol d'oiseau
     * dépasse la ligne directe d'exactement [surplusVolOiseauMetres] mètres.
     *
     * Piloter directement ce surplus géométrique permet au routeur de calibrer précisément la
     * distance routière réelle par dichotomie/sécante, indépendamment de la longueur du reste du trajet.
     */
    fun trajetAvecSurplusVolOiseau(
        depart: PointGps,
        arrivee: PointGps,
        surplusVolOiseauMetres: Double,
        variante: Int = 0,
    ): List<PointGps> {
        if (surplusVolOiseauMetres <= SURPLUS_DETOUR_MIN_METRES) return listOf(depart, arrivee)

        val directe = GeometrieGps.distanceMetres(depart, arrivee)
        if (directe < SEUIL_POINTS_CONFONDUS_METRES) {
            val sensHoraire = indiceNormalise(variante, 2) == 0
            val rayon = (surplusVolOiseauMetres / PERIMETRE_CARRE_PAR_RAYON)
                .coerceIn(RAYON_BOUCLE_CONFONDU_MIN_METRES, DISTANCE_BOUCLE_MAX_METRES / PERIMETRE_CARRE_PAR_RAYON)
            val bouclePts = boucleCercleParRayon(depart, rayon, capPourIndex(variante), sensHoraire)
            return bouclePts.dropLast(1) + arrivee
        }

        val cibleVolOiseau = (directe + surplusVolOiseauMetres).coerceAtMost(DISTANCE_BOUCLE_MAX_METRES)
        val cap = GeometrieGps.capDegres(depart, arrivee)
        val idxVariante = indiceNormalise(variante, NOMBRE_VARIANTES_TRAJET)
        val coteDroit = idxVariante % 2 == 0
        val forme = idxVariante / 2
        val grandeArche = cibleVolOiseau > directe * RATIO_GRANDE_ARCHE

        val hauteur = chercherHauteurDetour(directe, cibleVolOiseau, forme, grandeArche)
        val intermediaires = pointsDetourLocaux(directe, hauteur, forme, grandeArche).map { (x, y) ->
            deplacerDansRepere(depart, cap, x, y, coteDroit)
        }
        return buildList(intermediaires.size + 2) {
            add(depart)
            addAll(intermediaires)
            add(arrivee)
        }
    }

    /**
     * Génère les waypoints d'un itinéraire passant obligatoirement par tous les [points] (ouvert ou
     * fermé en boucle), en appliquant un détour de surplus géométrique [surplusVolOiseauMetres]
     * uniquement sur le dernier tronçon (ou sur le tronçon de retour si [fermerEnBoucle]).
     */
    fun itineraireAvecSurplusDetour(
        points: List<PointGps>,
        fermerEnBoucle: Boolean,
        surplusVolOiseauMetres: Double,
        variante: Int = 0,
    ): List<PointGps> {
        if (points.isEmpty()) return emptyList()
        if (points.size == 1) {
            return if (fermerEnBoucle) {
                trajetAvecSurplusVolOiseau(points.first(), points.first(), surplusVolOiseauMetres, variante)
            } else {
                points.toList()
            }
        }
        if (fermerEnBoucle) {
            val depart = points.first()
            val dernier = points.last()
            if (surplusVolOiseauMetres <= SURPLUS_DETOUR_MIN_METRES) {
                return points + depart
            }
            val decalageCote = decalageVarianteExterieur(points, dernier, depart)
            val retour = trajetAvecSurplusVolOiseau(
                depart = dernier,
                arrivee = depart,
                surplusVolOiseauMetres = surplusVolOiseauMetres,
                variante = variante + decalageCote,
            )
            return points + retour.drop(1)
        }

        val prefixe = points.dropLast(1)
        val avantDernier = prefixe.last()
        val dernier = points.last()
        if (surplusVolOiseauMetres <= SURPLUS_DETOUR_MIN_METRES) {
            return points.toList()
        }
        val dernierTroncon = trajetAvecSurplusVolOiseau(
            depart = avantDernier,
            arrivee = dernier,
            surplusVolOiseauMetres = surplusVolOiseauMetres,
            variante = variante,
        )
        return prefixe + dernierTroncon.drop(1)
    }

    /**
     * Génère les points de passage pour un trajet passant obligatoirement par tous les [points]
     * dans l'ordre, avec rallonge optionnelle jusqu'à [distanceCibleMetres] appliquée sur le
     * dernier tronçon sans jamais perdre aucun point saisi.
     */
    fun trajetMultiPoints(
        points: List<PointGps>,
        distanceCibleMetres: Double? = null,
        variante: Int = 0,
        facteurDetour: Double = 1.28,
    ): List<PointGps> {
        if (points.size < 2) return points.toList()
        if (points.size == 2) {
            return trajet(points[0], points[1], distanceCibleMetres, variante, facteurDetour)
        }
        if (distanceCibleMetres == null) return points.toList()

        val cible = distanceCibleMetres.coerceAtMost(DISTANCE_BOUCLE_MAX_METRES)
        val facteur = facteurDetour.coerceIn(FACTEUR_DETOUR_MIN, FACTEUR_DETOUR_MAX)
        val cibleVolOiseau = cible / facteur

        val prefixe = points.dropLast(1)
        val avantDernier = prefixe.last()
        val dernier = points.last()
        val longueurPrefixe = GeometrieGps.longueurTraceMetres(prefixe)
        val longueurDernier = GeometrieGps.distanceMetres(avantDernier, dernier)
        val surplusDernierVolOiseau = cibleVolOiseau - longueurPrefixe - longueurDernier

        return itineraireAvecSurplusDetour(
            points = points,
            fermerEnBoucle = false,
            surplusVolOiseauMetres = surplusDernierVolOiseau,
            variante = variante,
        )
    }

    private fun boucleCercle(
        depart: PointGps,
        cibleMetres: Double,
        capDegres: Double,
        facteurDetour: Double,
        sensHoraire: Boolean,
    ): List<PointGps> {
        val rayon = (cibleMetres / (facteurDetour * 2.0 * PI)).coerceAtLeast(80.0)
        return boucleCercleParRayon(depart, rayon, capDegres, sensHoraire)
    }

    private fun boucleCercleParRayon(
        depart: PointGps,
        rayon: Double,
        capDegres: Double,
        sensHoraire: Boolean,
    ): List<PointGps> {
        val centre = GeometrieGps.deplacer(depart, rayon, capDegres)
        val signe = if (sensHoraire) 1.0 else -1.0
        val p1 = GeometrieGps.deplacer(centre, rayon, (capDegres - 90.0 * signe + 360.0) % 360.0)
        val p2 = GeometrieGps.deplacer(centre, rayon, capDegres)
        val p3 = GeometrieGps.deplacer(centre, rayon, (capDegres + 90.0 * signe + 360.0) % 360.0)
        return listOf(depart, p1, p2, p3, depart)
    }

    /** Sommets intermédiaires unitaires en repère local (+x = cap, +y = droite) en sens horaire. */
    private fun sommetsUnitairesBoucle(forme: FormeBoucle): List<Pair<Double, Double>> = when (forme) {
        FormeBoucle.CERCLE -> listOf(
            1.0 to -1.0,
            2.0 to 0.0,
            1.0 to 1.0,
        )
        FormeBoucle.ELLIPSE_ALLONGEE -> listOf(
            1.35 to -0.75,
            2.70 to 0.0,
            1.35 to 0.75,
        )
        FormeBoucle.ASYMETRIQUE_GAUCHE -> listOf(
            0.75 to -1.35,
            2.10 to -0.55,
            1.25 to 0.45,
        )
        FormeBoucle.ASYMETRIQUE_DROITE -> listOf(
            1.25 to -0.45,
            2.10 to 0.55,
            0.75 to 1.35,
        )
        FormeBoucle.PENTAGONE -> (1..4).map { k ->
            val angleRad = Math.toRadians(-180.0 + 72.0 * k)
            (1.0 + cos(angleRad)) to sin(angleRad)
        }
    }

    private fun perimetreBoucleLocale(sommets: List<Pair<Double, Double>>): Double {
        var total = 0.0
        var prevX = 0.0
        var prevY = 0.0
        for ((x, y) in sommets) {
            total += hypot(x - prevX, y - prevY)
            prevX = x
            prevY = y
        }
        total += hypot(prevX, prevY)
        return total
    }

    /**
     * Oriente la variante 0 du détour de retour vers l'extérieur du polygone formé par [prefixe]
     * afin d'éviter qu'un retour rallongé ne retraverse les points de passage déjà parcourus.
     */
    private fun decalageVarianteExterieur(
        prefixe: List<PointGps>,
        dernierPassage: PointGps,
        depart: PointGps,
    ): Int {
        if (prefixe.size < 3) return 0
        val centreLat = prefixe.map { it.lat }.average()
        val centreLon = prefixe.map { it.lon }.average()
        val cosLat = cos(Math.toRadians(depart.lat))
        val vx = (depart.lon - dernierPassage.lon) * cosLat
        val vy = depart.lat - dernierPassage.lat
        val ux = (centreLon - dernierPassage.lon) * cosLat
        val uy = centreLat - dernierPassage.lat
        // Produit vectoriel v × u : négatif si le centroïde est à droite du vecteur retour (v),
        // positif s'il est à gauche. Variante paire = droite, impaire = gauche.
        val cross = vx * uy - vy * ux
        return if (cross < 0.0) 1 else 0
    }

    private fun chercherHauteurDetour(
        directe: Double,
        cibleVolOiseau: Double,
        forme: Int,
        grandeArche: Boolean,
    ): Double {
        var bas = 0.0
        var haut = cibleVolOiseau
        repeat(ITERATIONS_CALIBRATION_DETOUR) {
            val milieu = (bas + haut) / 2.0
            val longueur = longueurPolyligneLocale(directe, pointsDetourLocaux(directe, milieu, forme, grandeArche))
            if (longueur < cibleVolOiseau) bas = milieu else haut = milieu
        }
        return (bas + haut) / 2.0
    }

    private fun pointsDetourLocaux(
        directe: Double,
        h: Double,
        forme: Int,
        grandeArche: Boolean,
    ): List<Pair<Double, Double>> = if (grandeArche) {
        when (forme) {
            1 -> listOf(
                (0.15 * directe - 0.35 * h) to (0.80 * h),
                (0.40 * directe) to h,
                (0.70 * directe + 0.20 * h) to (0.70 * h),
            )
            2 -> listOf(
                (0.30 * directe - 0.20 * h) to (0.70 * h),
                (0.60 * directe) to h,
                (0.85 * directe + 0.35 * h) to (0.80 * h),
            )
            else -> listOf(
                (0.25 * directe - 0.30 * h) to (0.75 * h),
                (0.50 * directe) to h,
                (0.75 * directe + 0.30 * h) to (0.75 * h),
            )
        }
    } else {
        when (forme) {
            1 -> listOf(
                (0.20 * directe) to (0.95 * h),
                (0.55 * directe) to h,
            )
            2 -> listOf(
                (0.45 * directe) to h,
                (0.80 * directe) to (0.95 * h),
            )
            else -> listOf(
                (0.25 * directe) to h,
                (0.75 * directe) to h,
            )
        }
    }

    private fun longueurPolyligneLocale(directe: Double, intermediaires: List<Pair<Double, Double>>): Double {
        var total = 0.0
        var prevX = 0.0
        var prevY = 0.0
        for ((x, y) in intermediaires) {
            total += hypot(x - prevX, y - prevY)
            prevX = x
            prevY = y
        }
        total += hypot(directe - prevX, -prevY)
        return total
    }

    private fun deplacerDansRepere(
        depart: PointGps,
        cap: Double,
        x: Double,
        y: Double,
        coteDroit: Boolean,
    ): PointGps {
        val rayon = hypot(x, y)
        if (rayon <= 0.0) return depart
        val angleLocal = Math.toDegrees(atan2(y, x))
        val capPoint = if (coteDroit) {
            (cap + angleLocal + 360.0) % 360.0
        } else {
            (cap - angleLocal + 360.0) % 360.0
        }
        return GeometrieGps.deplacer(depart, rayon, capPoint)
    }

    private fun indiceNormalise(index: Int, taille: Int): Int = ((index % taille) + taille) % taille
}
