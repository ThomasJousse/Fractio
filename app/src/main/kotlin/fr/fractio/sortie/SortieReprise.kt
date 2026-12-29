package fr.fractio.sortie

import android.os.SystemClock
import android.util.Log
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
import fr.fractio.core.miseAPlat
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

/** Reprise validée avec son programme aplati et le temps déjà écoulé. */
internal data class RepriseValidee(
    val reprise: RepriseSortie,
    val programme: Programme,
    val ecouleMs: Long,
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
    val destination: PointGps?,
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

private const val TAG_REPRISE = "FractioReprise"

internal fun lireRepriseSortie(reglages: Reglages): RepriseValidee? {
    val texte = reglages.sortieEnCours ?: return null
    val reprise = try {
        Sauvegarde.jsonCompact.decodeFromString(RepriseSortie.serializer(), texte)
    } catch (e: Exception) {
        Log.w(TAG_REPRISE, "Impossible de relire la reprise de sortie (${e::class.simpleName}), état réinitialisé")
        reglages.sortieEnCours = null
        return null
    }
    val programme = Programme(reprise.seance.miseAPlat())
    val ecoule = SystemClock.elapsedRealtime() - reprise.departElapsedMs
    if (ecoule < 0 || ecoule > programme.finMs + 60_000) {
        reglages.sortieEnCours = null
        return null
    }
    return RepriseValidee(reprise, programme, ecoule)
}

internal fun creerSortieActive(reprise: RepriseSortie, programme: Programme, guidage: GuidageGps?) = SortieActive(
    seance = reprise.seance,
    programme = programme,
    departElapsedMs = reprise.departElapsedMs,
    debutEpochMs = reprise.debutEpochMs,
    guidage = guidage,
    parcoursActif = reprise.parcours,
    avecGuidageGps = reprise.parcours != null,
    destination = reprise.parcours?.let { if (it.estBoucle) it.depart else it.arrivee },
    calibration = AccumulateurCalibration(reprise.etatCalibration),
    stats = AccumulateurStatsSortie(
        programme = programme,
        avecGuidageGps = reprise.parcours != null,
        etatInitial = reprise.etatStats,
    ),
)
