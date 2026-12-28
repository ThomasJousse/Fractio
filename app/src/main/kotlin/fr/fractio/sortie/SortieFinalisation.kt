package fr.fractio.sortie

import android.util.Log
import fr.fractio.FractioAppli
import fr.fractio.core.AnalyseurProgression
import fr.fractio.core.Annonces
import fr.fractio.core.COMPTE_A_REBOURS_SECONDES
import fr.fractio.core.Programme
import fr.fractio.core.Sauvegarde
import fr.fractio.core.Sortie
import fr.fractio.core.description
import fr.fractio.donnees.Depot
import fr.fractio.donnees.Reglages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

private const val TAG_FINALISATION = "FractioSortie"

internal data class BilanSortie(
    val sortie: Sortie,
    val vueFinie: SortieEnDirect.Vue.Finie,
    val seanceOriginaleId: String,
)

internal data class ResultatFinalisationSortie(
    val sortie: Sortie,
    val vueFinie: SortieEnDirect.Vue.Finie,
    val enregistree: Boolean,
)

internal fun construireBilanSortie(
    a: SortieActive,
    terminee: Boolean,
    anticipee: Boolean = false,
): BilanSortie {
    val t = ecouleDepuisDepart(a)
    val etat = a.programme.etatA(t)
    val dureeReelleSecondes = ((t - COMPTE_A_REBOURS_SECONDES * 1000L) / 1000).toInt()
        .coerceIn(0, a.programme.dureeSeanceSecondes)
    val estValidationAnticipee = terminee && anticipee && dureeReelleSecondes < a.programme.dureeSeanceSecondes
    val dureeSecondes = if (terminee && !estValidationAnticipee) {
        a.programme.dureeSeanceSecondes
    } else {
        dureeReelleSecondes
    }
    val etapeAtteinte = if (terminee) {
        null
    } else {
        when (etat) {
            is Programme.Etat.CompteARebours -> "Avant le départ"
            is Programme.Etat.EnCours -> etat.etape.description(a.programme.etapes.size)
            is Programme.Etat.Terminee -> null
        }
    }
    val distanceMetres = a.stats.distanceParcourueMetres.takeIf { it > 0 }
    val statsSortie = a.stats.construire(
        dureeCourueSecondes = dureeSecondes,
        terminee = terminee,
        distanceFinaleMetres = distanceMetres,
        parcoursGuide = a.parcoursActif,
        anticipee = estValidationAnticipee,
    )
    val seanceOriginaleId = AnalyseurProgression.idSeanceOriginale(a.seance.id)
    val sortie = Sortie(
        debutEpochMs = a.debutEpochMs,
        nomSeance = a.seance.nom,
        terminee = terminee,
        etapeAtteinte = etapeAtteinte,
        dureeSecondes = dureeSecondes,
        distanceMetres = distanceMetres,
        stats = statsSortie,
        seanceId = a.seance.id,
        seanceOriginaleId = seanceOriginaleId,
    )
    val vueFinie = SortieEnDirect.Vue.Finie(
        nomSeance = a.seance.nom,
        terminee = terminee,
        dureeSecondes = dureeSecondes,
        etapeAtteinte = etapeAtteinte,
        distanceMetres = distanceMetres,
        sortieId = sortie.id,
        dureePrevueSecondes = a.programme.dureeSeanceSecondes.takeIf { estValidationAnticipee },
    )
    return BilanSortie(sortie = sortie, vueFinie = vueFinie, seanceOriginaleId = seanceOriginaleId)
}

internal suspend fun finaliserBilanSortie(
    a: SortieActive,
    terminee: Boolean,
    reglages: Reglages,
    depot: Depot,
    anticipee: Boolean = false,
    enregistrerSortie: suspend (Sortie) -> Unit = depot::ajouterSortie,
): ResultatFinalisationSortie {
    val bilan = construireBilanSortie(a, terminee, anticipee = anticipee)
    val enregistree = try {
        enregistrerSortie(bilan.sortie)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG_FINALISATION, "Échec de l'enregistrement de la sortie", e)
        false
    }
    if (enregistree) {
        effacerSortieEnCoursSiCorrespond(reglages, a)
        if (a.avecGuidageGps) reglages.calibrerVitesses(a.calibration.vitessesObservees())
        if (terminee) {
            reglages.reinitialiserDecoche(bilan.seanceOriginaleId)
            if (a.seance.id != bilan.seanceOriginaleId) reglages.reinitialiserDecoche(a.seance.id)
        }
    }
    val syncPrevue = enregistree && terminee && bilan.sortie.dureeSecondes > 0 && reglages.syncSanteConnectActive.value
    val vueFinie = if (enregistree) {
        bilan.vueFinie.copy(
            etatSanteConnect = if (syncPrevue) {
                SortieEnDirect.EtatSyncFinSortie.EnCours
            } else {
                SortieEnDirect.EtatSyncFinSortie.NonApplicable
            },
        )
    } else {
        bilan.vueFinie.copy(sortieId = null, etatSanteConnect = SortieEnDirect.EtatSyncFinSortie.NonApplicable)
    }
    return ResultatFinalisationSortie(sortie = bilan.sortie, vueFinie = vueFinie, enregistree = enregistree)
}

/**
 * Orchestre l'enregistrement et la synchro Santé Connect sur [FractioAppli.scopeAppli]
 * (indépendants de la destruction du service), tout en gardant l'audio et l'arrêt du service sur [scopeService].
 */
internal fun orchestrerFinSortie(
    a: SortieActive,
    terminee: Boolean,
    anticipee: Boolean,
    appli: FractioAppli,
    scopeService: CoroutineScope,
    audioFin: LecteurAudio?,
    enAppel: () -> Boolean,
    peutPublierFin: () -> Boolean,
    estSessionCourante: () -> Boolean,
    arreterService: () -> Unit,
): Job {
    val tacheFinalisation = appli.scopeAppli.async {
        finaliserBilanSortie(a, terminee, appli.reglages, appli.depot, anticipee = anticipee).also { res ->
            if (peutPublierFin()) {
                SortieEnDirect.publier(res.vueFinie)
            }
        }
    }
    val tacheSyncSanteConnect = appli.scopeAppli.launch {
        executerSyncSanteConnectFinSortie(
            finalisation = tacheFinalisation.await(),
            terminee = terminee,
            reglages = appli.reglages,
            syncSanteConnect = appli.syncSanteConnect,
            scope = appli.scopeAppli,
        )
    }
    return scopeService.launch {
        val finalisation = tacheFinalisation.await()
        if (anticipee && terminee && estSessionCourante() && !enAppel() && finalisation.sortie.dureeSecondes > 0) {
            audioFin?.dire(Annonces.fin(finalisation.sortie.dureeSecondes))
        }
        tacheSyncSanteConnect.join()
        if (terminee && estSessionCourante()) audioFin?.attendreSilence(10_000)
        if (estSessionCourante()) arreterService()
    }
}

private fun effacerSortieEnCoursSiCorrespond(reglages: Reglages, a: SortieActive) {
    val texte = reglages.sortieEnCours ?: return
    val reprise = try {
        Sauvegarde.jsonCompact.decodeFromString(RepriseSortie.serializer(), texte)
    } catch (e: Exception) {
        Log.w(TAG_FINALISATION, "Reprise illisible lors du nettoyage de fin de sortie", e)
        null
    }
    if (reprise == null || (reprise.debutEpochMs == a.debutEpochMs && reprise.departElapsedMs == a.departElapsedMs)) {
        reglages.sortieEnCours = null
    }
}
