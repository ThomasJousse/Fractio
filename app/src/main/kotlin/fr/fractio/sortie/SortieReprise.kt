package fr.fractio.sortie

import fr.fractio.core.AccumulateurCalibration
import fr.fractio.core.AccumulateurStatsSortie
import fr.fractio.core.EtatCalibration
import fr.fractio.core.EtatStatsSortie
import fr.fractio.core.GuidageGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Programme
import fr.fractio.core.Sauvegarde
import fr.fractio.core.Seance
import fr.fractio.donnees.Reglages
import kotlinx.serialization.Serializable

/** Ce qu'il faut pour reprendre la sortie si Android relance le service. */
@Serializable
internal data class RepriseSortie(
    val seance: Seance,
    val departElapsedMs: Long,
    val debutEpochMs: Long,
    val parcours: ParcoursBoucle? = null,
    val etatStats: EtatStatsSortie? = null,
    val etatCalibration: EtatCalibration? = null,
)

/** État courant d'une sortie en cours dans [SortieService]. */
internal class SortieActive(
    val seance: Seance,
    val programme: Programme,
    val departElapsedMs: Long,
    val debutEpochMs: Long,
    val guidage: GuidageGps?,
    var parcoursActif: ParcoursBoucle?,
    val avecGuidageGps: Boolean,
    val domicile: PointGps?,
    val calibration: AccumulateurCalibration,
    val stats: AccumulateurStatsSortie,
) {
    fun versReprise(): RepriseSortie = RepriseSortie(
        seance = seance,
        departElapsedMs = departElapsedMs,
        debutEpochMs = debutEpochMs,
        parcours = parcoursActif,
        etatStats = stats.exporterEtat(),
        etatCalibration = calibration.exporterEtat(),
    )
}

internal fun sauverRepriseSortie(reglages: Reglages, reprise: RepriseSortie, asynchrone: Boolean = false) {
    val json = Sauvegarde.jsonCompact.encodeToString(RepriseSortie.serializer(), reprise)
    if (asynchrone) {
        reglages.sauverSortieEnCoursAsync(json)
    } else {
        reglages.sortieEnCours = json
    }
}
