package fr.fractio.gps

import fr.fractio.core.DirectionVirage
import fr.fractio.core.InstructionBruteGps

internal const val VALHALLA_ROND_POINT_ENTREE = 26
internal const val VALHALLA_ROND_POINT_SORTIE = 27
internal const val ORS_ROND_POINT_SORTIE = 8

/** Rattache le nom de rue et le point de sortie d'une étape « sortie de rond-point » à son entrée. */
internal fun fusionnerSortieRondPoint(
    instructions: MutableList<InstructionBruteGps>,
    nomRueSortie: String,
    distanceSortieMetres: Double,
) {
    val indexRondPoint = (instructions.lastIndex downTo 0).firstOrNull { idx ->
        val dir = instructions[idx].instruction.direction
        if (dir == DirectionVirage.ROND_POINT) return@firstOrNull true
        val estFaible = dir == DirectionVirage.LEGER_GAUCHE ||
            dir == DirectionVirage.LEGER_DROITE ||
            dir == DirectionVirage.TOUT_DROIT
        if (!estFaible) return
        false
    } ?: return
    val precedent = instructions[indexRondPoint]
    val dEntree = precedent.instruction.distanceDepuisDepartMetres
    val finEstimee = precedent.distanceSortieMetres ?: dEntree
    val ecartMax = if (finEstimee > dEntree) 30.0 else 250.0
    if (distanceSortieMetres - finEstimee > ecartMax) return
    val rueFinale = nomRueSortie.takeIf { it.isNotBlank() } ?: precedent.instruction.nomRue
    instructions[indexRondPoint] = precedent.copy(
        instruction = precedent.instruction.copy(nomRue = rueFinale),
        distanceSortieMetres = distanceSortieMetres.coerceAtLeast(precedent.instruction.distanceDepuisDepartMetres),
    )
}

internal fun directionValhalla(type: Int): DirectionVirage? = when (type) {
    1, 2, 3 -> DirectionVirage.DEPART
    4, 5, 6 -> DirectionVirage.ARRIVEE
    7, 8 -> DirectionVirage.TOUT_DROIT
    9, 18, 20 -> DirectionVirage.LEGER_DROITE
    10, 22 -> DirectionVirage.DROITE
    11 -> DirectionVirage.FORT_DROITE
    12, 13 -> DirectionVirage.DEMI_TOUR
    14 -> DirectionVirage.FORT_GAUCHE
    15, 23 -> DirectionVirage.GAUCHE
    16, 19, 21 -> DirectionVirage.LEGER_GAUCHE
    VALHALLA_ROND_POINT_ENTREE -> DirectionVirage.ROND_POINT
    else -> null
}

internal fun directionOsrm(type: String, modifier: String): DirectionVirage? = when (type) {
    "depart" -> DirectionVirage.DEPART
    "arrive" -> DirectionVirage.ARRIVEE
    "roundabout", "rotary", "roundabout turn" -> DirectionVirage.ROND_POINT
    "turn", "end of road", "fork", "new name", "continue" -> when (modifier) {
        "straight" -> if (type == "turn") DirectionVirage.TOUT_DROIT else null
        else -> directionDepuisModificateurOsrm(modifier)
    }
    else -> null
}

internal fun directionDepuisModificateurOsrm(modifier: String): DirectionVirage? = when (modifier) {
    "right" -> DirectionVirage.DROITE
    "slight right" -> DirectionVirage.LEGER_DROITE
    "sharp right" -> DirectionVirage.FORT_DROITE
    "left" -> DirectionVirage.GAUCHE
    "slight left" -> DirectionVirage.LEGER_GAUCHE
    "sharp left" -> DirectionVirage.FORT_GAUCHE
    "uturn" -> DirectionVirage.DEMI_TOUR
    "straight" -> DirectionVirage.TOUT_DROIT
    else -> null
}

internal fun directionOrs(type: Int): DirectionVirage? = when (type) {
    0 -> DirectionVirage.GAUCHE
    1 -> DirectionVirage.DROITE
    2 -> DirectionVirage.FORT_GAUCHE
    3 -> DirectionVirage.FORT_DROITE
    4 -> DirectionVirage.LEGER_GAUCHE
    5 -> DirectionVirage.LEGER_DROITE
    6 -> DirectionVirage.TOUT_DROIT
    7 -> DirectionVirage.ROND_POINT
    9 -> DirectionVirage.DEMI_TOUR
    10 -> DirectionVirage.ARRIVEE
    11 -> DirectionVirage.DEPART
    12 -> DirectionVirage.LEGER_GAUCHE
    13 -> DirectionVirage.LEGER_DROITE
    else -> null
}
