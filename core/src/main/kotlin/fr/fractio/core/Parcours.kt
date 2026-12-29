package fr.fractio.core

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/** Type de changement de direction pour le guidage vocal et l'affichage. */
@Serializable
enum class DirectionVirage {
    DEPART,
    TOUT_DROIT,
    LEGER_DROITE,
    DROITE,
    FORT_DROITE,
    LEGER_GAUCHE,
    GAUCHE,
    FORT_GAUCHE,
    DEMI_TOUR,
    ROND_POINT,
    ARRIVEE,
}

/** Une instruction de navigation sur la boucle. */
@Serializable
data class InstructionGps(
    val direction: DirectionVirage,
    val nomRue: String = "",
    val point: PointGps,
    val distanceDepuisDepartMetres: Double,
    val sortieRondPoint: Int? = null,
    val directionSortieRondPoint: DirectionVirage? = null,
)

/** Parcours calculé avant la sortie (boucle ou trajet A→B, ou recalculé en cours de route). */
@Serializable
data class ParcoursBoucle(
    val depart: PointGps,
    val points: List<PointGps>,
    val instructions: List<InstructionGps>,
    val distanceTotaleMetres: Int,
    val source: String = "",
) {
    /** Destination réelle du parcours (dernier point du tracé, ou [depart] si le tracé est vide). */
    val arrivee: PointGps get() = points.lastOrNull() ?: depart

    /** Vrai si le parcours revient à proximité du point de départ (boucle fermée). */
    val estBoucle: Boolean
        get() = GeometrieGps.distanceMetres(depart, arrivee) <= SEUIL_BOUCLE_FERMEE_METRES

    companion object {
        const val SEUIL_BOUCLE_FERMEE_METRES = 80.0
    }
}

/**
 * Phrases de guidage vocal au casque : avec nom de rue, SANS mentionner la distance
 * (ex. « À droite, rue Victor Hugo »).
 */
object AnnoncesGps {

    fun annonceDirection(instruction: InstructionGps): String {
        val rue = instruction.nomRue.trim().takeIf { it.isNotEmpty() }
        val base = when (instruction.direction) {
            DirectionVirage.DEPART -> "C'est parti"
            DirectionVirage.TOUT_DROIT -> "Continuez tout droit"
            DirectionVirage.LEGER_DROITE -> "Légèrement à droite"
            DirectionVirage.DROITE -> "À droite"
            DirectionVirage.FORT_DROITE -> "Franchement à droite"
            DirectionVirage.LEGER_GAUCHE -> "Légèrement à gauche"
            DirectionVirage.GAUCHE -> "À gauche"
            DirectionVirage.FORT_GAUCHE -> "Franchement à gauche"
            DirectionVirage.DEMI_TOUR -> "Faites demi-tour"
            DirectionVirage.ROND_POINT -> libelleRondPoint(instruction)
            DirectionVirage.ARRIVEE -> "Vous approchez de l'arrivée"
        }
        return if (rue != null && instruction.direction != DirectionVirage.ARRIVEE && instruction.direction != DirectionVirage.DEPART) {
            "$base, $rue"
        } else {
            base
        }
    }

    fun fleche(direction: DirectionVirage): String = when (direction) {
        DirectionVirage.DEPART -> "▶"
        DirectionVirage.TOUT_DROIT -> "↑"
        DirectionVirage.LEGER_DROITE -> "↗"
        DirectionVirage.DROITE -> "→"
        DirectionVirage.FORT_DROITE -> "↘"
        DirectionVirage.LEGER_GAUCHE -> "↖"
        DirectionVirage.GAUCHE -> "←"
        DirectionVirage.FORT_GAUCHE -> "↙"
        DirectionVirage.DEMI_TOUR -> "↺"
        DirectionVirage.ROND_POINT -> "◎"
        DirectionVirage.ARRIVEE -> "⚑"
    }

    fun horsParcours() = "Hors parcours, recalcul"
    fun parcoursRecalcule() = "Itinéraire recalculé"
    fun horsParcoursHorsLigne() = "Hors parcours, rejoignez le tracé"
    fun retourSurParcours() = "De retour sur le parcours"
    fun ajustementFinBoucle() = "Fin de parcours ajustée au chrono"

    private fun libelleRondPoint(instruction: InstructionGps): String {
        val direction = instruction.directionSortieRondPoint?.let { libelleDirectionRondPoint(it) }
        val sortie = instruction.sortieRondPoint?.takeIf { it > 0 }?.let { "${ordinalSortie(it)} sortie" }
        val details = listOfNotNull(direction, sortie)
        return if (details.isEmpty()) {
            "Prenez le rond-point"
        } else {
            "Au rond-point, ${details.joinToString(", ")}"
        }
    }

    private fun libelleDirectionRondPoint(direction: DirectionVirage): String? = when (direction) {
        DirectionVirage.TOUT_DROIT -> "tout droit"
        DirectionVirage.LEGER_DROITE -> "légèrement à droite"
        DirectionVirage.DROITE -> "à droite"
        DirectionVirage.FORT_DROITE -> "franchement à droite"
        DirectionVirage.LEGER_GAUCHE -> "légèrement à gauche"
        DirectionVirage.GAUCHE -> "à gauche"
        DirectionVirage.FORT_GAUCHE -> "franchement à gauche"
        DirectionVirage.DEMI_TOUR -> "demi-tour"
        DirectionVirage.DEPART, DirectionVirage.ROND_POINT, DirectionVirage.ARRIVEE -> null
    }

    private fun ordinalSortie(n: Int): String = when (n) {
        1 -> "première"
        2 -> "deuxième"
        3 -> "troisième"
        4 -> "quatrième"
        5 -> "cinquième"
        else -> "${n}e"
    }
}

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

/**
 * Calcule les points de passage pour former une boucle propre autour du point de départ,
 * ainsi que des variantes de retour ajustées en cours de sortie.
 */
object GenerateurWaypoints {

    const val DISTANCE_BOUCLE_MIN_METRES = 600.0
    const val DISTANCE_BOUCLE_MAX_METRES = 45_000.0
    const val PAS_DISTANCE_BOUCLE_METRES = 500
    const val PAS_RALLONGE_TRAJET_METRES = 500

    private const val SEUIL_POINTS_CONFONDUS_METRES = 50.0
    private const val RATIO_DETOUR_MIN = 1.02
    private const val RATIO_GRANDE_ARCHE = 1.75
    private const val ITERATIONS_CALIBRATION_DETOUR = 28
    private const val NOMBRE_VARIANTES_TRAJET = 6

    /** 8 orientations réparties pour varier naturellement à chaque « Autre boucle ». */
    private val CAPS = doubleArrayOf(0.0, 90.0, 180.0, 270.0, 45.0, 135.0, 225.0, 315.0)
    private val DECALAGES_VARIANTE = doubleArrayOf(0.0, 22.0, -22.0)

    fun capPourIndex(index: Int): Double = CAPS[((index % CAPS.size) + CAPS.size) % CAPS.size]

    /** Retourne le cap en degrés pour un choix cardinal éventuel et sa variante (0°, +22°, −22°). */
    fun capPourChoix(capChoisi: CapCardinal?, indexCap: Int, variante: Int = 0): Double {
        if (capChoisi == null) return capPourIndex(indexCap)
        val idx = ((variante % DECALAGES_VARIANTE.size) + DECALAGES_VARIANTE.size) % DECALAGES_VARIANTE.size
        return (capChoisi.degres + DECALAGES_VARIANTE[idx] + 360.0) % 360.0
    }

    /**
     * Génère 3 points de passage formant une boucle quasi-circulaire [depart -> P1 -> P2 -> P3 -> depart]
     * dans l'orientation [capDegres], calibrée pour une distance routière proche de [distanceCibleMetres].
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
    ): List<PointGps> {
        val cible = distanceCibleMetres.coerceIn(DISTANCE_BOUCLE_MIN_METRES, DISTANCE_BOUCLE_MAX_METRES)
        // Pour un losange arrondi inscrit dans un cercle de rayon R (centre décalé de R selon cap),
        // le périmètre à vol d'oiseau vaut ~ 4 * sqrt(2) * R ≈ 5,65 * R (ou ~ 2*PI*R pour un cercle).
        val rayon = (cible / (facteurDetour * 2.0 * PI)).coerceAtLeast(80.0)
        val centre = GeometrieGps.deplacer(depart, rayon, capDegres)
        val signe = if (sensHoraire) 1.0 else -1.0
        val p1 = GeometrieGps.deplacer(centre, rayon, (capDegres - 90.0 * signe + 360.0) % 360.0)
        val p2 = GeometrieGps.deplacer(centre, rayon, capDegres)
        val p3 = GeometrieGps.deplacer(centre, rayon, (capDegres + 90.0 * signe + 360.0) % 360.0)
        return listOf(depart, p1, p2, p3, depart)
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
        // Triangle isocèle position -> M -> domicile de longueur cibleVolOiseau :
        // chaque côté vaut L = cibleVolOiseau / 2, demi-base = directe / 2, hauteur h = sqrt(L² - (directe/2)²).
        val demiBase = directe / 2.0
        val cote = cibleVolOiseau / 2.0
        val h = sqrt(max(0.0, cote * cote - demiBase * demiBase)).coerceAtMost(cibleVolOiseau * 0.45)
        val capRetour = GeometrieGps.capDegres(position, domicile)
        val milieu = GeometrieGps.deplacer(position, demiBase, capRetour)
        // Choisit le côté latéral le plus aligné avec le cap actuel du coureur pour éviter un demi-tour brutal.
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
        val facteur = facteurDetour.coerceIn(1.0, 3.0)
        val directe = GeometrieGps.distanceMetres(depart, arrivee)

        if (directe < SEUIL_POINTS_CONFONDUS_METRES) {
            if (cible < DISTANCE_BOUCLE_MIN_METRES) return listOf(depart, arrivee)
            val sensHoraire = ((variante % 2) + 2) % 2 == 0
            val bouclePts = boucle(
                depart = depart,
                distanceCibleMetres = cible,
                capDegres = capPourIndex(variante),
                facteurDetour = facteur,
                sensHoraire = sensHoraire,
            )
            return bouclePts.dropLast(1) + arrivee
        }

        val cibleVolOiseau = cible / facteur
        if (cibleVolOiseau <= directe * RATIO_DETOUR_MIN) {
            return listOf(depart, arrivee)
        }

        val cap = GeometrieGps.capDegres(depart, arrivee)
        val idxVariante = ((variante % NOMBRE_VARIANTES_TRAJET) + NOMBRE_VARIANTES_TRAJET) % NOMBRE_VARIANTES_TRAJET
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
}
