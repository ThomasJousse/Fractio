package fr.fractio.ui

import fr.fractio.core.BoucleFavorite
import fr.fractio.core.CapCardinal
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Seance

/** Paramètres transmis au routeur pour générer une boucle. */
data class RequeteBoucle(
    val depart: PointGps,
    val distanceCibleMetres: Double,
    val indexCap: Int,
    val cleOrs: String,
    val capDegres: Double?,
    val sensHoraire: Boolean?,
    val pointsPassage: List<PointGps> = emptyList(),
    val tracesDejaVues: List<List<PointGps>> = emptyList(),
)

/** État complet de l'écran de préparation d'une boucle GPS avant le départ. */
data class EtatDepartBoucle(
    val seance: Seance? = null,
    val chargee: Boolean = false,
    val distanceBaseMetres: Double = 0.0,
    val ajustementDistanceMetres: Int = 0,
    val capChoisi: CapCardinal? = null,
    val sensHoraire: Boolean = true,
    val permissionGps: Boolean = false,
    val domicile: PointGps? = null,
    val depart: PointGps? = null,
    val utiliseDomicile: Boolean = false,
    val pointsPassage: List<PointGps> = emptyList(),
    val tracesSession: List<List<PointGps>> = emptyList(),
    val tracesJournal: List<List<PointGps>> = emptyList(),
    val parcours: ParcoursBoucle? = null,
    val chargement: String? = null,
    val erreur: String? = null,
    val bouclesFavorites: List<BoucleFavorite> = emptyList(),
    val boucleFavoriteActiveId: String? = null,
    val messageInfo: String? = null,
) {
    val boucleFavoriteActive: BoucleFavorite?
        get() = bouclesFavorites.firstOrNull { it.id == boucleFavoriteActiveId }

    val tracesDejaVues: List<List<PointGps>>
        get() = tracesSession + tracesJournal

    val limitePointsPassageAtteinte: Boolean
        get() = pointsPassage.size >= MAX_POINTS_PASSAGE

    val peutAjouterPointPassage: Boolean
        get() = !limitePointsPassageAtteinte

    val peutRetirerPointPassage: Boolean
        get() = pointsPassage.isNotEmpty()

    val distanceCibleMetres: Double
        get() = (distanceBaseMetres + ajustementDistanceMetres).coerceIn(
            GenerateurWaypoints.DISTANCE_BOUCLE_MIN_METRES,
            GenerateurWaypoints.DISTANCE_BOUCLE_MAX_METRES,
        )

    val peutReduireDistance: Boolean
        get() = distanceCibleMetres > GenerateurWaypoints.DISTANCE_BOUCLE_MIN_METRES + 1.0

    val peutAugmenterDistance: Boolean
        get() = distanceCibleMetres < GenerateurWaypoints.DISTANCE_BOUCLE_MAX_METRES - 1.0

    companion object {
        /** Nombre maximal de points de passage posés sur la carte dans une boucle. */
        const val MAX_POINTS_PASSAGE = 20
    }
}
