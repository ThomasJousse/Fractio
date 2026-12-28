package fr.fractio.sortie

import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fr.fractio.appli
import fr.fractio.core.AccumulateurCalibration
import fr.fractio.core.AccumulateurStatsSortie
import fr.fractio.core.COMPTE_A_REBOURS_SECONDES
import fr.fractio.core.GuidageGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.Programme
import fr.fractio.core.Sauvegarde
import fr.fractio.core.Seance
import fr.fractio.core.miseAPlat
import fr.fractio.gps.CapteurGps
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Service de premier plan qui joue la sortie. Tout ce qui doit tenir écran éteint vit ici :
 * le chrono (calculé depuis l'heure de départ, sans dérive), les signaux, le guidage GPS
 * optionnel et l'enregistrement au journal. L'écran ne fait que regarder [SortieEnDirect].
 */
class SortieService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var boucle: Job? = null
    private var jobFin: Job? = null
    private var sessionId = 0L
    private var active: SortieActive? = null
    private var enDemarrage = false
    private var arretDemande = false
    private var lecteur: LecteurAudio? = null
    private var verrou: PowerManager.WakeLock? = null
    private var reveil: CompletableDeferred<Unit>? = null
    private lateinit var detecteur: DetecteurAppel
    private lateinit var notifications: NotificationsSortie
    private lateinit var gpsControleur: SortieGpsControleur
    private lateinit var powerManager: PowerManager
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
                val parcours = parcoursEnAttente.also { parcoursEnAttente = null }
                notifications.reinitialiser()
                if (!passerAuPremierPlan(notifications.creer("Préparation…", null, null), avecGps = parcours != null)) {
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
            else -> {
                if (active == null && !enDemarrage && !reprendre()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return START_STICKY
    }

    private fun passerAuPremierPlan(n: Notification, avecGps: Boolean): Boolean {
        val typeService = if (avecGps && CapteurGps.autorisationAccordee(this)) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        }
        return try {
            ServiceCompat.startForeground(this, NotificationsSortie.ID_NOTIF, n, typeService)
            true
        } catch (_: Exception) {
            try {
                ServiceCompat.startForeground(this, NotificationsSortie.ID_NOTIF, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                true
            } catch (_: Exception) {
                stopSelf()
                false
            }
        }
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
        val texte = appli.reglages.sortieEnCours ?: return false
        val reprise = try {
            Sauvegarde.jsonCompact.decodeFromString(RepriseSortie.serializer(), texte)
        } catch (_: Exception) {
            appli.reglages.sortieEnCours = null
            return false
        }
        val programme = Programme(reprise.seance.miseAPlat())
        val ecoule = SystemClock.elapsedRealtime() - reprise.departElapsedMs
        if (ecoule < 0 || ecoule > programme.finMs + 60_000) {
            appli.reglages.sortieEnCours = null
            return false
        }
        if (!passerAuPremierPlan(notifications.creer("Reprise…", null, null), avecGps = reprise.parcours != null)) return false
        sessionId++
        val idSession = sessionId
        if (ecoule >= programme.finMs) {
            active = creerSortieActive(reprise, programme, guidage = null)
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
        prendreVerrou(seance)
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

    private fun creerSortieActive(reprise: RepriseSortie, programme: Programme, guidage: GuidageGps?) = SortieActive(
        seance = reprise.seance,
        programme = programme,
        departElapsedMs = reprise.departElapsedMs,
        debutEpochMs = reprise.debutEpochMs,
        guidage = guidage,
        parcoursActif = reprise.parcours,
        avecGuidageGps = reprise.parcours != null,
        domicile = reprise.parcours?.depart,
        calibration = AccumulateurCalibration(reprise.etatCalibration),
        stats = AccumulateurStatsSortie(
            programme = programme,
            avecGuidageGps = reprise.parcours != null,
            etatInitial = reprise.etatStats,
        ),
    )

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
                publier = ::publier,
                enregistrerReveil = { reveil = it },
                onTerminee = { terminer(terminee = true) },
            )
        }
        if (guidage != null) gpsControleur.demarrer(a, guidage)
    }

    private fun publier(a: SortieActive, etat: Programme.Etat, enAppel: Boolean) {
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

    /** Fin normale ou arrêt volontaire : on note la sortie au journal et on calibre les vitesses. */
    private fun terminer(terminee: Boolean) {
        val a = active ?: return
        active = null
        boucle?.cancel()
        gpsControleur.arreter()
        val idSession = sessionId
        if (a.avecGuidageGps) appli.reglages.calibrerVitesses(a.calibration.vitessesObservees())
        val bilan = construireBilanSortie(a, terminee)
        appli.reglages.sortieEnCours = null
        if (terminee) {
            appli.reglages.reinitialiserDecoche(bilan.seanceOriginaleId)
            if (a.seance.id != bilan.seanceOriginaleId) appli.reglages.reinitialiserDecoche(a.seance.id)
        }
        val audioFin = lecteur
        if (!terminee) audioFin?.couper()
        jobFin = scope.launch {
            withContext(NonCancellable) {
                val enregistree = try {
                    appli.depot.ajouterSortie(bilan.sortie)
                    true
                } catch (e: Exception) {
                    Log.e("FractioSortie", "Échec de l'enregistrement de la sortie", e)
                    false
                }
                SortieEnDirect.publier(if (enregistree) bilan.vueFinie else bilan.vueFinie.copy(sortieId = null))
                if (terminee && idSession == sessionId) audioFin?.attendreSilence(10_000)
            }
            if (idSession == sessionId) arreterService()
        }
    }

    private fun arreterService() {
        lecteur?.liberer()
        lecteur = null
        relacherVerrou()
        if (SortieEnDirect.vue.value !is SortieEnDirect.Vue.Finie) SortieEnDirect.publier(SortieEnDirect.Vue.Aucune)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun prendreVerrou(seance: Seance) {
        relacherVerrou()
        verrou = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Fractio:sortie").apply {
            setReferenceCounted(false)
            acquire((COMPTE_A_REBOURS_SECONDES + seance.dureeTotaleSecondes) * 1000L + 30 * 60_000L)
        }
    }

    private fun relacherVerrou() {
        verrou?.let { if (it.isHeld) it.release() }
        verrou = null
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
        relacherVerrou()
        scope.cancel()
        if (SortieEnDirect.active && active != null) SortieEnDirect.publier(SortieEnDirect.Vue.Aucune)
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instance: SortieService? = null

        @Volatile
        private var parcoursEnAttente: ParcoursBoucle? = null

        private const val ACTION_DEMARRER = "fr.fractio.DEMARRER"
        private const val ACTION_ARRETER = "fr.fractio.ARRETER"
        private const val EXTRA_SEANCE = "seance"

        fun demarrer(context: Context, seanceId: String, parcours: ParcoursBoucle? = null) {
            parcoursEnAttente = parcours
            val intent = Intent(context, SortieService::class.java)
                .setAction(ACTION_DEMARRER)
                .putExtra(EXTRA_SEANCE, seanceId)
            ContextCompat.startForegroundService(context, intent)
        }

        fun arreter(context: Context) {
            context.startService(Intent(context, SortieService::class.java).setAction(ACTION_ARRETER))
        }

        /** Réveille immédiatement la boucle du chrono (ex. retour sur l'écran de sortie). */
        fun reveiller() {
            instance?.reveil?.complete(Unit)
        }
    }
}
