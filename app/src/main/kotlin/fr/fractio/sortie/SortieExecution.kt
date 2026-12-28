package fr.fractio.sortie

import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import fr.fractio.donnees.Depot
import fr.fractio.donnees.Reglages
import fr.fractio.core.AnalyseurProgression
import fr.fractio.core.Annonces
import fr.fractio.core.COMPTE_A_REBOURS_SECONDES
import fr.fractio.core.Programme
import fr.fractio.core.Signal
import fr.fractio.core.Sortie
import fr.fractio.core.description
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

private const val TOLERANCE_MS = 1_500L
private const val TOUR_ECRAN_ALLUME_MS = 250L
private const val TOUR_ECRAN_ETEINT_MS = 2_000L
private const val TOUR_ECRAN_ETEINT_REACTIF_MS = 10_000L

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

internal fun construireBilanSortie(a: SortieActive, terminee: Boolean): BilanSortie {
    val t = ecouleDepuisDepart(a)
    val etat = a.programme.etatA(t)
    val dureeSecondes = if (terminee) {
        a.programme.dureeSeanceSecondes
    } else {
        ((t - COMPTE_A_REBOURS_SECONDES * 1000L) / 1000).toInt().coerceIn(0, a.programme.dureeSeanceSecondes)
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
    val statsSortie = a.stats.construire(dureeSecondes, terminee, distanceMetres, parcoursGuide = a.parcoursActif)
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

internal suspend fun finaliserBilanSortie(
    a: SortieActive,
    terminee: Boolean,
    reglages: Reglages,
    depot: Depot,
): SortieEnDirect.Vue.Finie {
    if (a.avecGuidageGps) reglages.calibrerVitesses(a.calibration.vitessesObservees())
    val bilan = construireBilanSortie(a, terminee)
    reglages.sortieEnCours = null
    if (terminee) {
        reglages.reinitialiserDecoche(bilan.seanceOriginaleId)
        if (a.seance.id != bilan.seanceOriginaleId) reglages.reinitialiserDecoche(a.seance.id)
    }
    val enregistree = try {
        depot.ajouterSortie(bilan.sortie)
        true
    } catch (e: Exception) {
        Log.e("FractioSortie", "Échec de l'enregistrement de la sortie", e)
        false
    }
    return if (enregistree) bilan.vueFinie else bilan.vueFinie.copy(sortieId = null)
}
