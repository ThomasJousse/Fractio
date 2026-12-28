package fr.fractio.sortie

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fr.fractio.appli
import fr.fractio.core.Annonces
import fr.fractio.core.COMPTE_A_REBOURS_SECONDES
import fr.fractio.core.GuidageGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.Programme
import fr.fractio.core.Seance
import fr.fractio.core.miseAPlat
import fr.fractio.sante.ResultatSyncSanteConnect
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Service de premier plan qui joue la sortie. Tout ce qui doit tenir écran éteint vit ici :
 * le chrono (calculé depuis l'heure de départ, sans dérive), les signaux, le guidage GPS
 * optionnel et l'enregistrement au journal. L'écran ne fait que regarder [SortieEnDirect].
 */
class SortieService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var boucle: Job? = null
    private var jobFin: Job? = null
    @Volatile
    private var sessionId = 0L
    private var active: SortieActive? = null
    private var enDemarrage = false
    private var arretDemande = false
    private var lecteur: LecteurAudio? = null
    private var reveil: CompletableDeferred<Unit>? = null
    private lateinit var detecteur: DetecteurAppel
    private lateinit var notifications: NotificationsSortie
    private lateinit var gpsControleur: SortieGpsControleur
    private lateinit var powerManager: PowerManager
    private lateinit var verrou: VerrouReveilSortie
    private val recepteurEcran = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            reveil?.complete(Unit)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        powerManager = getSystemService(PowerManager::class.java)
        verrou = VerrouReveilSortie(powerManager)
        detecteur = DetecteurAppel(this).also {
            it.demarrer { reveil?.complete(Unit) }
        }
        ContextCompat.registerReceiver(
            this,
            recepteurEcran,
            IntentFilter(Intent.ACTION_SCREEN_ON),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        notifications = NotificationsSortie(this)
        gpsControleur = SortieGpsControleur(
            context = this,
            scope = scope,
            reglages = appli.reglages,
            powerManager = powerManager,
            estActive = { active === it },
            enAppel = { detecteur.enAppel() },
            direSecondaire = { lecteur?.direSecondaire(it) },
            reveiller = { reveil?.complete(Unit) },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DEMARRER -> {
                if (active != null || enDemarrage) return START_STICKY
                val id = intent.getStringExtra(EXTRA_SEANCE)
                val parcours = appli.reglages.parcoursADemarrer.also { appli.reglages.parcoursADemarrer = null }
                notifications.reinitialiser()
                if (!passerAuPremierPlanSortie(notifications.creer("Préparation…", null, null), avecGps = parcours != null)) {
                    return START_NOT_STICKY
                }
                if (id != null) {
                    jobFin?.cancel()
                    jobFin = null
                    sessionId++
                    demarrer(id, parcours, sessionId)
                } else {
                    arreterService()
                    return START_NOT_STICKY
                }
            }
            ACTION_ARRETER -> {
                when {
                    active != null -> terminer(terminee = false)
                    enDemarrage -> arretDemande = true
                    else -> stopSelf()
                }
            }
            ACTION_TERMINER_VALIDEE -> {
                val a = active
                when {
                    a != null -> {
                        val ecouleMs = ecouleDepuisDepart(a)
                        val etat = a.programme.etatA(ecouleMs)
                        val dureeReelle = ((ecouleMs - COMPTE_A_REBOURS_SECONDES * 1000L) / 1000).toInt()
                        if (etat is Programme.Etat.CompteARebours || dureeReelle <= 0) {
                            terminer(terminee = false)
                        } else {
                            terminer(terminee = true, anticipee = true)
                        }
                    }
                    enDemarrage -> arretDemande = true
                    else -> stopSelf()
                }
            }
            else -> {
                if (active == null && !enDemarrage && !reprendre()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return START_STICKY
    }

    private fun demarrer(seanceId: String, parcours: ParcoursBoucle?, idSession: Long) {
        enDemarrage = true
        arretDemande = false
        scope.launch {
            val seance = appli.depot.seance(seanceId)
            if (seance == null || !seance.estJouable) {
                enDemarrage = false
                if (idSession == sessionId) arreterService()
                return@launch
            }
            SortieEnDirect.publier(SortieEnDirect.Vue.Preparation(seance.nom))
            preparerAudioEtLancer(
                seance = seance,
                construireReprise = {
                    RepriseSortie(seance, SystemClock.elapsedRealtime(), System.currentTimeMillis(), parcours)
                },
                depuisDebut = true,
                sauvegarder = true,
                idSession = idSession,
            )
        }
    }

    private fun reprendre(): Boolean {
        val validee = lireRepriseSortie(appli.reglages) ?: return false
        val reprise = validee.reprise
        if (!passerAuPremierPlanSortie(notifications.creer("Reprise…", null, null), avecGps = reprise.parcours != null)) return false
        sessionId++
        val idSession = sessionId
        if (validee.ecouleMs >= validee.programme.finMs) {
            active = creerSortieActive(reprise, validee.programme, guidage = null)
            terminer(terminee = true)
            return true
        }
        enDemarrage = true
        arretDemande = false
        scope.launch {
            preparerAudioEtLancer(
                seance = reprise.seance,
                construireReprise = { reprise },
                depuisDebut = false,
                sauvegarder = false,
                idSession = idSession,
            )
        }
        return true
    }

    private suspend fun preparerAudioEtLancer(
        seance: Seance,
        construireReprise: () -> RepriseSortie,
        depuisDebut: Boolean,
        sauvegarder: Boolean,
        idSession: Long,
    ) {
        verrou.prendre(seance)
        lecteur?.liberer()
        // La voix démarre avant le chrono : « Départ dans 10 secondes » part à l'heure.
        val audio = LecteurAudio(this@SortieService) { appli.reglages.volume.value }
        lecteur = audio
        audio.preparer()
        if (arretDemande || idSession != sessionId) {
            enDemarrage = false
            if (idSession == sessionId) {
                SortieEnDirect.publier(SortieEnDirect.Vue.Aucune)
                arreterService()
            }
            return
        }
        val reprise = construireReprise()
        if (sauvegarder) sauverRepriseSortie(appli.reglages, reprise)
        lancer(reprise, depuisDebut = depuisDebut)
        enDemarrage = false
    }

    private fun lancer(reprise: RepriseSortie, depuisDebut: Boolean) {
        val programme = Programme(reprise.seance.miseAPlat())
        val guidage = reprise.parcours?.let { GuidageGps(it) }
        val a = creerSortieActive(reprise, programme, guidage)
        active = a
        boucle = scope.launch {
            deroulerChronoSortie(
                a = a,
                depuisDebut = depuisDebut,
                detecteur = detecteur,
                powerManager = powerManager,
                lecteur = { lecteur },
                publier = { act, etat, enAppel -> publierVueSortie(act, etat, enAppel, notifications) },
                enregistrerReveil = { reveil = it },
                onTerminee = { terminer(terminee = true) },
            )
        }
        if (guidage != null) gpsControleur.demarrer(a, guidage)
    }

    /** Fin normale, fin anticipée validée ou arrêt sans validation : on note au journal et on calibre les vitesses. */
    private fun terminer(terminee: Boolean, anticipee: Boolean = false) {
        val a = active ?: return
        active = null
        boucle?.cancel()
        gpsControleur.arreter()
        val idSession = sessionId
        val audioFin = lecteur
        if (!terminee || anticipee) audioFin?.couper()
        val tacheFinalisation = appli.scopeAppli.async {
            finaliserBilanSortie(a, terminee, appli.reglages, appli.depot, anticipee = anticipee).also { res ->
                if ((instance === this@SortieService && idSession == sessionId) || instance == null) {
                    SortieEnDirect.publier(res.vueFinie)
                }
            }
        }
        jobFin = scope.launch {
            val finalisation = tacheFinalisation.await()
            if (anticipee && terminee && idSession == sessionId && !detecteur.enAppel() && finalisation.sortie.dureeSecondes > 0) {
                audioFin?.dire(Annonces.fin(finalisation.sortie.dureeSecondes))
            }
            if (idSession == sessionId && finalisation.vueFinie.etatSanteConnect is SortieEnDirect.EtatSyncFinSortie.EnCours) {
                var etatFinal: SortieEnDirect.EtatSyncFinSortie = SortieEnDirect.EtatSyncFinSortie.Echec(null)
                try {
                    val resultatSync = synchroniserSanteConnectAutomatique(
                        finalisation = finalisation,
                        terminee = terminee,
                        reglages = appli.reglages,
                        syncSanteConnect = appli.syncSanteConnect,
                        scope = appli.scopeAppli,
                    )
                    etatFinal = when (resultatSync) {
                        is ResultatSyncSanteConnect.Envoye ->
                            SortieEnDirect.EtatSyncFinSortie.Envoyee(resultatSync.avecDistance)
                        else ->
                            SortieEnDirect.EtatSyncFinSortie.Echec(resultatSync)
                    }
                } finally {
                    SortieEnDirect.mettreAJourSanteConnect(finalisation.sortie.id, etatFinal)
                }
            }
            if (terminee && idSession == sessionId) audioFin?.attendreSilence(10_000)
            if (idSession == sessionId) arreterService()
        }
    }

    private fun arreterService() {
        lecteur?.liberer()
        lecteur = null
        verrou.relacher()
        if (SortieEnDirect.vue.value !is SortieEnDirect.Vue.Finie) SortieEnDirect.publier(SortieEnDirect.Vue.Aucune)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        active?.let { sauverRepriseSortie(appli.reglages, it.versReprise()) }
        if (instance === this) instance = null
        try {
            unregisterReceiver(recepteurEcran)
        } catch (_: IllegalArgumentException) {
        }
        detecteur.arreter()
        boucle?.cancel()
        gpsControleur.arreter()
        lecteur?.liberer()
        lecteur = null
        verrou.relacher()
        scope.cancel()
        if (SortieEnDirect.active && active != null) SortieEnDirect.publier(SortieEnDirect.Vue.Aucune)
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instance: SortieService? = null

        private const val ACTION_DEMARRER = "fr.fractio.DEMARRER"
        private const val ACTION_ARRETER = "fr.fractio.ARRETER"
        private const val ACTION_TERMINER_VALIDEE = "fr.fractio.TERMINER_VALIDEE"
        private const val EXTRA_SEANCE = "seance"

        fun demarrer(context: Context, seanceId: String, parcours: ParcoursBoucle? = null) {
            context.appli.reglages.parcoursADemarrer = parcours
            val intent = Intent(context, SortieService::class.java)
                .setAction(ACTION_DEMARRER)
                .putExtra(EXTRA_SEANCE, seanceId)
            ContextCompat.startForegroundService(context, intent)
        }

        fun arreter(context: Context) {
            context.startService(Intent(context, SortieService::class.java).setAction(ACTION_ARRETER))
        }

        fun terminerEtValider(context: Context) {
            context.startService(Intent(context, SortieService::class.java).setAction(ACTION_TERMINER_VALIDEE))
        }

        /** Réveille immédiatement la boucle du chrono (ex. retour sur l'écran de sortie). */
        fun reveiller() {
            instance?.reveil?.complete(Unit)
        }
    }
}
