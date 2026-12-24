package fr.fractio.sortie

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fr.fractio.MainActivity
import fr.fractio.R
import fr.fractio.appli
import fr.fractio.core.Annonces
import fr.fractio.core.COMPTE_A_REBOURS_SECONDES
import fr.fractio.core.Programme
import fr.fractio.core.Sauvegarde
import fr.fractio.core.Seance
import fr.fractio.core.Signal
import fr.fractio.core.Sortie
import fr.fractio.core.description
import fr.fractio.core.miseAPlat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * Service de premier plan qui joue la sortie. Tout ce qui doit tenir écran éteint vit ici :
 * le chrono (calculé depuis l'heure de départ, sans dérive), les signaux et l'enregistrement
 * au journal. L'écran ne fait que regarder [SortieEnDirect].
 */
class SortieService : Service() {

    /** Ce qu'il faut pour reprendre la sortie si Android relance le service. */
    @Serializable
    private data class Reprise(
        val seance: Seance,
        val departElapsedMs: Long,
        val debutEpochMs: Long,
    )

    private class Active(
        val seance: Seance,
        val programme: Programme,
        val departElapsedMs: Long,
        val debutEpochMs: Long,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var boucle: Job? = null
    private var active: Active? = null
    private var enDemarrage = false
    private var arretDemande = false
    private var lecteur: LecteurAudio? = null
    private var verrou: PowerManager.WakeLock? = null
    private lateinit var detecteur: DetecteurAppel
    private lateinit var notifications: NotificationManager
    private var derniereCleNotif: Any? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        detecteur = DetecteurAppel(this)
        notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(CANAL, "Sortie en cours", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Affichée pendant une sortie"
                setShowBadge(false)
            },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DEMARRER -> {
                val id = intent.getStringExtra(EXTRA_SEANCE)
                derniereCleNotif = null
                if (!passerAuPremierPlan(notification("Préparation…", null, null))) return START_NOT_STICKY
                if (active == null && !enDemarrage && id != null) demarrer(id)
            }
            ACTION_ARRETER -> {
                when {
                    active != null -> terminer(terminee = false)
                    enDemarrage -> arretDemande = true
                    else -> stopSelf()
                }
            }
            else -> {
                // Relance par Android après un arrêt forcé : on reprend là où on en était.
                if (active == null && !enDemarrage && !reprendre()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return START_STICKY
    }

    private fun passerAuPremierPlan(n: Notification): Boolean = try {
        ServiceCompat.startForeground(this, ID_NOTIF, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        true
    } catch (e: Exception) {
        stopSelf()
        false
    }

    private fun demarrer(seanceId: String) {
        enDemarrage = true
        scope.launch {
            val seance = appli.depot.seance(seanceId)
            if (seance == null || !seance.estJouable) {
                enDemarrage = false
                arreterService()
                return@launch
            }
            SortieEnDirect.publier(SortieEnDirect.Vue.Preparation(seance.nom))
            prendreVerrou(seance)
            // La voix démarre avant le chrono : « Départ dans 10 secondes » part à l'heure.
            val audio = LecteurAudio(this@SortieService) { appli.reglages.volume.value }
            lecteur = audio
            audio.preparer()
            if (arretDemande) {
                enDemarrage = false
                SortieEnDirect.publier(SortieEnDirect.Vue.Aucune)
                arreterService()
                return@launch
            }
            val reprise = Reprise(seance, SystemClock.elapsedRealtime(), System.currentTimeMillis())
            appli.reglages.sortieEnCours = Sauvegarde.jsonCompact.encodeToString(Reprise.serializer(), reprise)
            lancer(reprise, depuisDebut = true)
            enDemarrage = false
        }
    }

    private fun reprendre(): Boolean {
        val texte = appli.reglages.sortieEnCours ?: return false
        val reprise = try {
            Sauvegarde.jsonCompact.decodeFromString(Reprise.serializer(), texte)
        } catch (e: Exception) {
            appli.reglages.sortieEnCours = null
            return false
        }
        val programme = Programme(reprise.seance.miseAPlat())
        val ecoule = SystemClock.elapsedRealtime() - reprise.departElapsedMs
        // Redémarrage du téléphone (horloge remise à zéro) ou sortie déjà finie : on n'insiste pas.
        if (ecoule < 0 || ecoule > programme.finMs + 60_000) {
            appli.reglages.sortieEnCours = null
            return false
        }
        if (!passerAuPremierPlan(notification("Reprise…", null, null))) return false
        enDemarrage = true
        scope.launch {
            prendreVerrou(reprise.seance)
            val audio = LecteurAudio(this@SortieService) { appli.reglages.volume.value }
            lecteur = audio
            audio.preparer()
            lancer(reprise, depuisDebut = false)
            enDemarrage = false
        }
        return true
    }

    private fun lancer(reprise: Reprise, depuisDebut: Boolean) {
        val programme = Programme(reprise.seance.miseAPlat())
        val a = Active(reprise.seance, programme, reprise.departElapsedMs, reprise.debutEpochMs)
        active = a
        boucle = scope.launch { derouler(a, depuisDebut) }
    }

    /** Le chrono : tout se calcule depuis l'heure de départ, jamais par additions. */
    private suspend fun derouler(a: Active, depuisDebut: Boolean) {
        val signaux = a.programme.signaux
        var i = if (depuisDebut) 0 else a.programme.premierSignalApres(ecoule(a))
        var etaitEnAppel = false
        if (!depuisDebut) Annonces.recalage(a.programme.etatA(ecoule(a)))?.let { lecteur?.dire(it) }

        while (scope.isActive) {
            val t = ecoule(a)
            val enAppel = detecteur.enAppel()
            if (enAppel && !etaitEnAppel) lecteur?.couper()
            if (!enAppel && etaitEnAppel) {
                // Fin d'appel : on recale l'oreille sur l'étape en cours.
                Annonces.recalage(a.programme.etatA(t))?.let { lecteur?.dire(it) }
            }
            etaitEnAppel = enAppel

            var fini = false
            while (i < signaux.size && signaux[i].instantMs <= t) {
                val s = signaux[i++]
                val retard = t - s.instantMs
                if (s is Signal.Fin) {
                    if (!enAppel) jouer(s)
                    fini = true
                } else if (!enAppel && retard <= TOLERANCE_MS) {
                    jouer(s)
                }
            }
            publier(a, a.programme.etatA(t), enAppel)
            if (fini) {
                terminer(terminee = true)
                return
            }
            val prochain = signaux.getOrNull(i)?.instantMs ?: (t + TOUR_MAX_MS)
            delay((prochain - t).coerceIn(5, TOUR_MAX_MS))
        }
    }

    private fun ecoule(a: Active) = SystemClock.elapsedRealtime() - a.departElapsedMs

    private fun jouer(s: Signal) {
        val l = lecteur ?: return
        when (s) {
            is Signal.Depart -> l.dire(Annonces.depart())
            is Signal.Bip -> l.bip()
            is Signal.DebutEtape -> l.sequence(
                buildList {
                    if (s.etape.premiereDeLaPartie) add(LecteurAudio.Morceau.Parole(Annonces.partie(s.etape.partie)))
                    add(LecteurAudio.Morceau.Son(s.etape.allure))
                    add(LecteurAudio.Morceau.Parole(Annonces.etape(s.etape)))
                },
            )
            is Signal.MiEtape -> l.dire(Annonces.miEtape(s.restantSecondes))
            is Signal.Fin -> l.dire(Annonces.fin(s.dureeSecondes))
        }
    }

    private fun publier(a: Active, etat: Programme.Etat, enAppel: Boolean) {
        val suivante = when (etat) {
            is Programme.Etat.CompteARebours -> a.programme.etapes.firstOrNull()
            is Programme.Etat.EnCours -> a.programme.etapes.getOrNull(etat.etape.index + 1)
            is Programme.Etat.Terminee -> null
        }
        SortieEnDirect.publier(
            SortieEnDirect.Vue.EnCours(a.seance.nom, etat, suivante, a.programme.etapes.size, enAppel),
        )
        mettreAJourNotification(a, etat)
    }

    private fun mettreAJourNotification(a: Active, etat: Programme.Etat) {
        // Une mise à jour par étape : le décompte de la notification tourne tout seul.
        val cle: Any = when (etat) {
            is Programme.Etat.CompteARebours -> "depart"
            is Programme.Etat.EnCours -> etat.etape.index
            is Programme.Etat.Terminee -> "fin"
        }
        if (cle == derniereCleNotif) return
        derniereCleNotif = cle
        val n = when (etat) {
            is Programme.Etat.CompteARebours ->
                notification("Départ imminent", a.seance.nom, System.currentTimeMillis() + etat.restantMs)
            is Programme.Etat.EnCours -> {
                val e = etat.etape
                val texte = buildString {
                    append(e.allure.libelle)
                    e.position?.let { append(" · $it") }
                    append(" · ${e.partie.libelle}")
                }
                notification(texte, a.seance.nom, System.currentTimeMillis() + etat.restantEtapeMs)
            }
            is Programme.Etat.Terminee -> notification("Séance terminée", a.seance.nom, null)
        }
        notifications.notify(ID_NOTIF, n)
    }

    private fun notification(titre: String, texte: String?, finEtapeEpochMs: Long?): Notification {
        val ouvrir = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(titre)
            .setContentText(texte)
            .setContentIntent(ouvrir)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply {
                if (finEtapeEpochMs != null) {
                    setWhen(finEtapeEpochMs)
                    setShowWhen(true)
                    setUsesChronometer(true)
                    setChronometerCountDown(true)
                } else {
                    setShowWhen(false)
                }
            }
            .build()
    }

    /** Fin normale ou arrêt volontaire : on note la sortie au journal puis on s'en va. */
    private fun terminer(terminee: Boolean) {
        val a = active ?: return
        active = null
        boucle?.cancel()
        val t = ecoule(a)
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
        val sortie = Sortie(
            debutEpochMs = a.debutEpochMs,
            nomSeance = a.seance.nom,
            terminee = terminee,
            etapeAtteinte = etapeAtteinte,
            dureeSecondes = dureeSecondes,
        )
        appli.reglages.sortieEnCours = null
        if (terminee) appli.reglages.reinitialiserDecoche(a.seance.id)
        SortieEnDirect.publier(SortieEnDirect.Vue.Finie(a.seance.nom, terminee, dureeSecondes, etapeAtteinte))
        if (!terminee) lecteur?.couper()
        scope.launch {
            withContext(NonCancellable) {
                appli.depot.ajouterSortie(sortie)
                // On laisse finir « Séance terminée, 42 minutes ».
                if (terminee) lecteur?.attendreSilence(10_000)
            }
            arreterService()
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
        if (verrou != null) return
        val pm = getSystemService(PowerManager::class.java)
        verrou = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Fractio:sortie").apply {
            setReferenceCounted(false)
            // Garde-fou : jamais plus que la séance + 30 min.
            acquire((COMPTE_A_REBOURS_SECONDES + seance.dureeTotaleSecondes) * 1000L + 30 * 60_000L)
        }
    }

    private fun relacherVerrou() {
        verrou?.let { if (it.isHeld) it.release() }
        verrou = null
    }

    override fun onDestroy() {
        boucle?.cancel()
        lecteur?.liberer()
        lecteur = null
        relacherVerrou()
        scope.cancel()
        if (SortieEnDirect.active && active != null) SortieEnDirect.publier(SortieEnDirect.Vue.Aucune)
        super.onDestroy()
    }

    companion object {
        private const val CANAL = "sortie"
        private const val ID_NOTIF = 1
        private const val ACTION_DEMARRER = "fr.fractio.DEMARRER"
        private const val ACTION_ARRETER = "fr.fractio.ARRETER"
        private const val EXTRA_SEANCE = "seance"

        /** Un signal en retard de plus que ça (téléphone figé, reprise) n'est plus joué. */
        private const val TOLERANCE_MS = 1_500L
        private const val TOUR_MAX_MS = 250L

        fun demarrer(context: Context, seanceId: String) {
            val intent = Intent(context, SortieService::class.java)
                .setAction(ACTION_DEMARRER)
                .putExtra(EXTRA_SEANCE, seanceId)
            ContextCompat.startForegroundService(context, intent)
        }

        fun arreter(context: Context) {
            context.startService(Intent(context, SortieService::class.java).setAction(ACTION_ARRETER))
        }
    }
}
