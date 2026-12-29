package fr.fractio.core

import kotlinx.serialization.Serializable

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
