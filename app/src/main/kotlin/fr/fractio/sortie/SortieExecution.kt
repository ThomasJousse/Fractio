package fr.fractio.sortie

import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import fr.fractio.donnees.Depot
import fr.fractio.donnees.Reglages
import fr.fractio.sante.ResultatSyncSanteConnect
import fr.fractio.sante.SyncSanteConnect
import fr.fractio.core.AnalyseurProgression
import fr.fractio.core.Annonces
import fr.fractio.core.COMPTE_A_REBOURS_SECONDES
import fr.fractio.core.Programme
import fr.fractio.core.Sauvegarde
import fr.fractio.core.Signal
import fr.fractio.core.Sortie
import fr.fractio.core.description
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

private const val TAG_SORTIE = "FractioSortie"
private const val TOLERANCE_MS = 1_500L
private const val TOUR_ECRAN_ALLUME_MS = 250L
private const val TOUR_ECRAN_ETEINT_MS = 2_000L
private const val TOUR_ECRAN_ETEINT_REACTIF_MS = 10_000L
internal const val DELAI_MAX_SYNC_SANTE_CONNECT_MS = 5_000L

internal data class BilanSortie(
    val sortie: Sortie,
    val vueFinie: SortieEnDirect.Vue.Finie,
    val seanceOriginaleId: String,
)

/** Boucle monotone du chronomètre : tout se calcule depuis l'heure de départ, jamais par additions. */
internal suspend fun deroulerChronoSortie(
    a: SortieActive,
    depuisDebut: Boolean,
    detecteur: DetecteurAppel,
    powerManager: PowerManager,
    lecteur: () -> LecteurAudio?,
    publier: (SortieActive, Programme.Etat, Boolean) -> Unit,
    enregistrerReveil: (CompletableDeferred<Unit>?) -> Unit,
    onTerminee: () -> Unit,
) {
    val signaux = a.programme.signaux
    var i = if (depuisDebut) 0 else a.programme.premierSignalApres(ecouleDepuisDepart(a))
    var etaitEnAppel = false
    if (!depuisDebut) Annonces.recalage(a.programme.etatA(ecouleDepuisDepart(a)))?.let { lecteur()?.dire(it) }

    while (coroutineContext.isActive) {
        val t = ecouleDepuisDepart(a)
        val enAppel = detecteur.enAppel()
        if (enAppel && !etaitEnAppel) lecteur()?.couper()
        if (!enAppel && etaitEnAppel) {
            Annonces.recalage(a.programme.etatA(t))?.let { lecteur()?.dire(it) }
        }
        etaitEnAppel = enAppel

        var fini = false
        while (i < signaux.size && signaux[i].instantMs <= t) {
            val s = signaux[i++]
            val retard = t - s.instantMs
            if (s is Signal.Fin) {
                if (!enAppel) jouerSignalSortie(lecteur(), s)
                fini = true
            } else if (!enAppel && retard <= TOLERANCE_MS) {
                jouerSignalSortie(lecteur(), s)
            }
        }
        publier(a, a.programme.etatA(t), enAppel)
        if (fini || t >= a.programme.finMs) {
            onTerminee()
            return
        }
        val prochain = signaux.getOrNull(i)?.instantMs ?: a.programme.finMs
        val plafond = when {
            powerManager.isInteractive -> TOUR_ECRAN_ALLUME_MS
            detecteur.reactif -> TOUR_ECRAN_ETEINT_REACTIF_MS
            else -> TOUR_ECRAN_ETEINT_MS
        }
        val attente = (prochain - t).coerceIn(5, plafond)
        val signalReveil = CompletableDeferred<Unit>()
        enregistrerReveil(signalReveil)
        withTimeoutOrNull(attente) { signalReveil.await() }
        enregistrerReveil(null)
    }
}

internal fun ecouleDepuisDepart(a: SortieActive): Long = SystemClock.elapsedRealtime() - a.departElapsedMs

internal fun jouerSignalSortie(lecteur: LecteurAudio?, signal: Signal) {
    val l = lecteur ?: return
    when (signal) {
        is Signal.Depart -> l.dire(Annonces.depart())
        is Signal.Bip -> l.bip()
        is Signal.DebutEtape -> l.sequence(
            buildList {
                if (signal.etape.premiereDeLaPartie) add(LecteurAudio.Morceau.Parole(Annonces.partie(signal.etape.partie)))
                add(LecteurAudio.Morceau.Son(signal.etape.allure))
                add(LecteurAudio.Morceau.Parole(Annonces.etape(signal.etape)))
            },
        )
        is Signal.MiEtape -> l.dire(Annonces.miEtape(signal.restantSecondes))
        is Signal.Fin -> l.dire(Annonces.fin(signal.dureeSecondes))
    }
}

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

internal fun publierVueSortie(
    a: SortieActive,
    etat: Programme.Etat,
    enAppel: Boolean,
    notifications: NotificationsSortie,
) {
    val suivante = when (etat) {
        is Programme.Etat.CompteARebours -> a.programme.etapes.firstOrNull()
        is Programme.Etat.EnCours -> a.programme.etapes.getOrNull(etat.etape.index + 1)
        is Programme.Etat.Terminee -> null
    }
    SortieEnDirect.publier(
        SortieEnDirect.Vue.EnCours(
            nomSeance = a.seance.nom,
            etat = etat,
            suivante = suivante,
            nombreEtapes = a.programme.etapes.size,
            enAppel = enAppel,
            guidage = a.guidage?.etatCourant(distanceParcourueMetres = a.stats.distanceParcourueMetres),
        ),
    )
    notifications.mettreAJour(a, etat)
}

internal data class ResultatFinalisationSortie(
    val sortie: Sortie,
    val vueFinie: SortieEnDirect.Vue.Finie,
    val enregistree: Boolean,
)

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
        Log.e(TAG_SORTIE, "Échec de l'enregistrement de la sortie", e)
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

private fun effacerSortieEnCoursSiCorrespond(reglages: Reglages, a: SortieActive) {
    val texte = reglages.sortieEnCours ?: return
    val reprise = try {
        Sauvegarde.jsonCompact.decodeFromString(RepriseSortie.serializer(), texte)
    } catch (e: Exception) {
        Log.w(TAG_SORTIE, "Reprise illisible lors du nettoyage de fin de sortie", e)
        null
    }
    if (reprise == null || (reprise.debutEpochMs == a.debutEpochMs && reprise.departElapsedMs == a.departElapsedMs)) {
        reglages.sortieEnCours = null
    }
}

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
            Log.w(TAG_SORTIE, "Erreur inattendue lors de l'envoi automatique Santé Connect (${e::class.simpleName})")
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
        Log.w(TAG_SORTIE, "Envoi automatique Santé Connect interrompu après délai maximal.")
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
            Log.w(TAG_SORTIE, "Envoi automatique Santé Connect ignoré : indisponible.")
        ResultatSyncSanteConnect.MiseAJourRequise ->
            Log.w(TAG_SORTIE, "Envoi automatique Santé Connect ignoré : mise à jour requise.")
        ResultatSyncSanteConnect.PermissionManquante ->
            Log.w(TAG_SORTIE, "Envoi automatique Santé Connect ignoré : autorisation manquante.")
        is ResultatSyncSanteConnect.Erreur ->
            Log.w(TAG_SORTIE, "Envoi automatique Santé Connect échoué : ${resultat.message}")
    }
}
