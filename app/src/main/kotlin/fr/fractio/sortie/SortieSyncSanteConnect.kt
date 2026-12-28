package fr.fractio.sortie

import android.util.Log
import fr.fractio.donnees.Reglages
import fr.fractio.sante.ResultatSyncSanteConnect
import fr.fractio.sante.SyncSanteConnect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG_SYNC_SANTE = "FractioSortie"
internal const val DELAI_MAX_SYNC_SANTE_CONNECT_MS = 5_000L

/**
 * Envoie automatiquement une sortie réellement terminée vers Santé Connect si le réglage est actif.
 * Exécuté avec un court délai plafond pour ne jamais bloquer la fermeture de [SortieService].
 */
internal suspend fun synchroniserSanteConnectAutomatique(
    finalisation: ResultatFinalisationSortie,
    terminee: Boolean,
    reglages: Reglages,
    syncSanteConnect: SyncSanteConnect,
    scope: CoroutineScope,
    delaiMaxMs: Long = DELAI_MAX_SYNC_SANTE_CONNECT_MS,
): ResultatSyncSanteConnect? {
    if (!finalisation.enregistree || !terminee || finalisation.sortie.dureeSecondes <= 0) {
        return null
    }
    if (!reglages.syncSanteConnectActive.value) return null

    val reponse = CompletableDeferred<ResultatSyncSanteConnect?>()
    val tache = scope.launch(Dispatchers.IO) {
        val resultat = try {
            syncSanteConnect.envoyerSortie(finalisation.sortie)
        } catch (e: CancellationException) {
            reponse.complete(null)
            throw e
        } catch (e: Exception) {
            Log.w(TAG_SYNC_SANTE, "Erreur inattendue lors de l'envoi automatique Santé Connect (${e::class.simpleName})")
            null
        }
        reponse.complete(resultat)
    }

    val termineAvantDelai = try {
        withTimeoutOrNull(delaiMaxMs) {
            reponse.await()
            true
        } ?: false
    } catch (e: CancellationException) {
        tache.cancel()
        throw e
    }
    if (!termineAvantDelai) {
        tache.cancel()
        Log.w(TAG_SYNC_SANTE, "Envoi automatique Santé Connect interrompu après délai maximal.")
        return null
    }
    val resultat = reponse.await()
    if (resultat != null) journaliserResultatSyncSanteConnect(resultat)
    return resultat
}

/**
 * Orchestre la synchro automatique Santé Connect sur [scope] et met toujours à jour l'écran de fin,
 * même si [SortieService] est détruit entre-temps ou si le réglage vient d'être désactivé.
 */
internal suspend fun executerSyncSanteConnectFinSortie(
    finalisation: ResultatFinalisationSortie,
    terminee: Boolean,
    reglages: Reglages,
    syncSanteConnect: SyncSanteConnect,
    scope: CoroutineScope,
    delaiMaxMs: Long = DELAI_MAX_SYNC_SANTE_CONNECT_MS,
) {
    if (finalisation.vueFinie.etatSanteConnect !is SortieEnDirect.EtatSyncFinSortie.EnCours) return
    var etatFinal: SortieEnDirect.EtatSyncFinSortie = SortieEnDirect.EtatSyncFinSortie.Echec(null)
    try {
        etatFinal = if (!reglages.syncSanteConnectActive.value) {
            SortieEnDirect.EtatSyncFinSortie.NonApplicable
        } else {
            val resultatSync = synchroniserSanteConnectAutomatique(
                finalisation = finalisation,
                terminee = terminee,
                reglages = reglages,
                syncSanteConnect = syncSanteConnect,
                scope = scope,
                delaiMaxMs = delaiMaxMs,
            )
            when {
                resultatSync is ResultatSyncSanteConnect.Envoye ->
                    SortieEnDirect.EtatSyncFinSortie.Envoyee(resultatSync.avecDistance)
                resultatSync == null && !reglages.syncSanteConnectActive.value ->
                    SortieEnDirect.EtatSyncFinSortie.NonApplicable
                else ->
                    SortieEnDirect.EtatSyncFinSortie.Echec(resultatSync)
            }
        }
    } finally {
        SortieEnDirect.mettreAJourSanteConnect(finalisation.sortie.id, etatFinal)
    }
}

private fun journaliserResultatSyncSanteConnect(resultat: ResultatSyncSanteConnect) {
    when (resultat) {
        is ResultatSyncSanteConnect.Envoye -> Unit
        ResultatSyncSanteConnect.DureeInvalide -> Unit
        ResultatSyncSanteConnect.Indisponible ->
            Log.w(TAG_SYNC_SANTE, "Envoi automatique Santé Connect ignoré : indisponible.")
        ResultatSyncSanteConnect.MiseAJourRequise ->
            Log.w(TAG_SYNC_SANTE, "Envoi automatique Santé Connect ignoré : mise à jour requise.")
        ResultatSyncSanteConnect.PermissionManquante ->
            Log.w(TAG_SYNC_SANTE, "Envoi automatique Santé Connect ignoré : autorisation manquante.")
        is ResultatSyncSanteConnect.Erreur ->
            Log.w(TAG_SYNC_SANTE, "Envoi automatique Santé Connect échoué : ${resultat.message}")
    }
}
