package fr.fractio.sortie

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fr.fractio.MainActivity
import fr.fractio.R
import fr.fractio.appli
import fr.fractio.core.AccumulateurCalibration
import fr.fractio.core.AccumulateurStatsSortie
import fr.fractio.core.AnalyseurProgression
import fr.fractio.core.Annonces
import fr.fractio.core.AnnoncesGps
import fr.fractio.core.COMPTE_A_REBOURS_SECONDES
import fr.fractio.core.EtatCalibration
import fr.fractio.core.EtatStatsSortie
import fr.fractio.core.GeometrieGps
import fr.fractio.core.GuidageGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Programme
import fr.fractio.core.Sauvegarde
import fr.fractio.core.Seance
import fr.fractio.core.Signal
import fr.fractio.core.Sortie
import fr.fractio.core.description
import fr.fractio.core.miseAPlat
import fr.fractio.gps.CapteurGps
import fr.fractio.gps.MesureGps
import fr.fractio.gps.RouteurBoucle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

/**
 * Service de premier plan qui joue la sortie. Tout ce qui doit tenir écran éteint vit ici :
 * le chrono (calculé depuis l'heure de départ, sans dérive), les signaux, le guidage GPS
 * optionnel et l'enregistrement au journal. L'écran ne fait que regarder [SortieEnDirect].
 */
class SortieService : Service() {

    /** Ce qu'il faut pour reprendre la sortie si Android relance le service. */
    @Serializable
    private data class Reprise(
        val seance: Seance,
        val departElapsedMs: Long,
        val debutEpochMs: Long,
        val parcours: ParcoursBoucle? = null,
        val etatStats: EtatStatsSortie? = null,
        val etatCalibration: EtatCalibration? = null,
    )

    private class Active(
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
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var boucle: Job? = null
    private var jobGps: Job? = null
    private var jobRecalcul: Job? = null
    private var compteurRecalcul = 0L
    private var jobFin: Job? = null
    private var sessionId = 0L
    private var active: Active? = null
    private var enDemarrage = false
    private var arretDemande = false
    private var lecteur: LecteurAudio? = null
    private var verrou: PowerManager.WakeLock? = null
    private var reveil: CompletableDeferred<Unit>? = null
    private lateinit var detecteur: DetecteurAppel
    private lateinit var notifications: NotificationManager
    private lateinit var powerManager: PowerManager
    private var derniereCleNotif: Any? = null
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
                if (active != null || enDemarrage) return START_STICKY
                val id = intent.getStringExtra(EXTRA_SEANCE)
                val parcours = parcoursEnAttente.also { parcoursEnAttente = null }
                derniereCleNotif = null
                if (!passerAuPremierPlan(notification("Préparation…", null, null), avecGps = parcours != null)) {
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
            ServiceCompat.startForeground(this, ID_NOTIF, n, typeService)
            true
        } catch (_: Exception) {
            // Repli sur MEDIA_PLAYBACK seul si Android refuse LOCATION
            try {
                ServiceCompat.startForeground(this, ID_NOTIF, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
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
                return@launch
            }
            val reprise = Reprise(seance, SystemClock.elapsedRealtime(), System.currentTimeMillis(), parcours)
            sauverReprise(reprise)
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
        if (ecoule < 0 || ecoule > programme.finMs + 60_000) {
            appli.reglages.sortieEnCours = null
            return false
        }
        if (!passerAuPremierPlan(notification("Reprise…", null, null), avecGps = reprise.parcours != null)) return false
        sessionId++
        val idSession = sessionId
        if (ecoule >= programme.finMs) {
            active = Active(
                seance = reprise.seance,
                programme = programme,
                departElapsedMs = reprise.departElapsedMs,
                debutEpochMs = reprise.debutEpochMs,
                guidage = null,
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
            terminer(terminee = true)
            return true
        }
        enDemarrage = true
        arretDemande = false
        scope.launch {
            prendreVerrou(reprise.seance)
            lecteur?.liberer()
            val audio = LecteurAudio(this@SortieService) { appli.reglages.volume.value }
            lecteur = audio
            audio.preparer()
            if (arretDemande || idSession != sessionId) {
                enDemarrage = false
                if (idSession == sessionId) {
                    SortieEnDirect.publier(SortieEnDirect.Vue.Aucune)
                    arreterService()
                }
                return@launch
            }
            lancer(reprise, depuisDebut = false)
            enDemarrage = false
        }
        return true
    }

    private fun construireReprise(a: Active): Reprise = Reprise(
        seance = a.seance,
        departElapsedMs = a.departElapsedMs,
        debutEpochMs = a.debutEpochMs,
        parcours = a.parcoursActif,
        etatStats = a.stats.exporterEtat(),
        etatCalibration = a.calibration.exporterEtat(),
    )

    private fun sauverReprise(reprise: Reprise, asynchrone: Boolean = false) {
        val json = Sauvegarde.jsonCompact.encodeToString(Reprise.serializer(), reprise)
        if (asynchrone) {
            appli.reglages.sauverSortieEnCoursAsync(json)
        } else {
            appli.reglages.sortieEnCours = json
        }
    }

    private fun lancer(reprise: Reprise, depuisDebut: Boolean) {
        val programme = Programme(reprise.seance.miseAPlat())
        val guidage = reprise.parcours?.let { GuidageGps(it) }
        val a = Active(
            seance = reprise.seance,
            programme = programme,
            departElapsedMs = reprise.departElapsedMs,
            debutEpochMs = reprise.debutEpochMs,
            guidage = guidage,
            parcoursActif = reprise.parcours,
            avecGuidageGps = guidage != null,
            domicile = reprise.parcours?.depart,
            calibration = AccumulateurCalibration(reprise.etatCalibration),
            stats = AccumulateurStatsSortie(
                programme = programme,
                avecGuidageGps = guidage != null,
                etatInitial = reprise.etatStats,
            ),
        )
        active = a
        boucle = scope.launch { derouler(a, depuisDebut) }
        if (guidage != null) {
            jobGps?.cancel()
            jobGps = scope.launch { suivreGps(a, guidage) }
        }
    }

    /** Suit le GPS en continu pendant la sortie : guidage vocal, recalcul et calibration. */
    private suspend fun suivreGps(a: Active, guidage: GuidageGps) {
        var derniereMesure: MesureGps? = null
        var derniereSauvegardeMs = SystemClock.elapsedRealtime()
        CapteurGps.suivre(this@SortieService).collect { mesure ->
            if (active !== a) return@collect
            val t = ecoule(a)
            val etat = a.programme.etatA(t)
            if (etat !is Programme.Etat.EnCours) return@collect
            val ecouleSeanceMs = (t - COMPTE_A_REBOURS_SECONDES * 1000L).coerceAtLeast(0L)
            val ecouleSeanceS = (ecouleSeanceMs / 1000L).toInt()
            val allureCourante = etat.etape.allure

            // Alimente les stats détaillées (source unique de distance, vitesse max, dénivelé, passages au km, tracé, allures)
            a.stats.enregistrerPoint(
                point = mesure.point,
                precisionMetres = mesure.precisionMetres,
                altitudeMetres = mesure.altitudeMetres,
                instantElapsedMs = mesure.instantElapsedMs,
                ecouleSeanceSecondes = ecouleSeanceMs / 1000.0,
                allureCourante = allureCourante,
            )

            // Alimente la calibration par allure sur les segments propres pendant la course
            val prec = derniereMesure
            if (prec != null) {
                val dtS = (mesure.instantElapsedMs - prec.instantElapsedMs) / 1000.0
                val d = GeometrieGps.distanceMetres(prec.point, mesure.point)
                a.calibration.enregistrerSegment(allureCourante, d, dtS, mesure.precisionMetres)
            }
            derniereMesure = mesure

            val maintenantMs = SystemClock.elapsedRealtime()
            if (maintenantMs - derniereSauvegardeMs >= INTERVALLE_SAUVEGARDE_REPRISE_MS) {
                derniereSauvegardeMs = maintenantMs
                sauverReprise(construireReprise(a), asynchrone = true)
            }

            val evenements = guidage.mettreAJour(
                position = mesure.point,
                precisionMetres = mesure.precisionMetres,
                instantMs = mesure.instantElapsedMs,
                ecouleSeanceSecondes = ecouleSeanceS,
                programme = a.programme,
                vitesses = appli.reglages.profilVitesses.value,
            )
            val enAppel = detecteur.enAppel()
            for (ev in evenements) {
                when (ev) {
                    is GuidageGps.Evenement.Annonce -> {
                        if (!enAppel) lecteur?.direSecondaire(ev.texte)
                    }
                    is GuidageGps.Evenement.RecalculHorsParcours -> {
                        lancerRecalcul(a, guidage, ev.position, ev.distanceRestanteCibleMetres, ev.capDegres, estAjustement = false)
                    }
                    is GuidageGps.Evenement.AjusterFinBoucle -> {
                        lancerRecalcul(a, guidage, ev.position, ev.distanceRestanteCibleMetres, ev.capDegres, estAjustement = true)
                    }
                }
            }
            if (powerManager.isInteractive) reveil?.complete(Unit)
        }
    }

    private fun lancerRecalcul(
        a: Active,
        guidage: GuidageGps,
        position: PointGps,
        distanceRestanteCibleMetres: Double,
        capDegres: Double,
        estAjustement: Boolean,
    ) {
        val domicile = a.domicile ?: run {
            guidage.recalculEnCours = false
            reveil?.complete(Unit)
            return
        }
        val idRecalcul = ++compteurRecalcul
        jobRecalcul?.cancel()
        jobRecalcul = scope.launch {
            try {
                val nouveau = RouteurBoucle.recalculerRetour(
                    position = position,
                    domicile = domicile,
                    distanceRestanteCibleMetres = distanceRestanteCibleMetres,
                    capActuelDegres = capDegres,
                    cleOrs = appli.reglages.cleOrs,
                )
                if (active !== a) return@launch
                a.parcoursActif = nouveau
                guidage.remplacerParcours(nouveau, SystemClock.elapsedRealtime())
                a.stats.enregistrerRecalcul()
                sauverReprise(construireReprise(a))
                if (!detecteur.enAppel()) {
                    lecteur?.direSecondaire(
                        if (estAjustement) AnnoncesGps.ajustementFinBoucle() else AnnoncesGps.parcoursRecalcule(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (active === a && !estAjustement && !detecteur.enAppel()) {
                    lecteur?.direSecondaire(AnnoncesGps.horsParcoursHorsLigne())
                }
            } finally {
                if (idRecalcul == compteurRecalcul) {
                    guidage.recalculEnCours = false
                    reveil?.complete(Unit)
                }
            }
        }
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
            if (fini || t >= a.programme.finMs) {
                terminer(terminee = true)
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
            reveil = signalReveil
            withTimeoutOrNull(attente) { signalReveil.await() }
            reveil = null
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
            SortieEnDirect.Vue.EnCours(
                nomSeance = a.seance.nom,
                etat = etat,
                suivante = suivante,
                nombreEtapes = a.programme.etapes.size,
                enAppel = enAppel,
                guidage = a.guidage?.etatCourant(distanceParcourueMetres = a.stats.distanceParcourueMetres),
            ),
        )
        mettreAJourNotification(a, etat)
    }

    private fun mettreAJourNotification(a: Active, etat: Programme.Etat) {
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

    /** Fin normale ou arrêt volontaire : on note la sortie au journal et on calibre les vitesses. */
    private fun terminer(terminee: Boolean) {
        val a = active ?: return
        active = null
        boucle?.cancel()
        jobGps?.cancel()
        jobRecalcul?.cancel()
        val idSession = sessionId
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
        val distanceMetres = a.stats.distanceParcourueMetres.takeIf { it > 0 }
        // Calibration automatique progressive des vitesses par allure
        if (a.avecGuidageGps) {
            appli.reglages.calibrerVitesses(a.calibration.vitessesObservees())
        }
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
        appli.reglages.sortieEnCours = null
        if (terminee) {
            appli.reglages.reinitialiserDecoche(seanceOriginaleId)
            if (a.seance.id != seanceOriginaleId) appli.reglages.reinitialiserDecoche(a.seance.id)
        }
        val vueFinie = SortieEnDirect.Vue.Finie(
            nomSeance = a.seance.nom,
            terminee = terminee,
            dureeSecondes = dureeSecondes,
            etapeAtteinte = etapeAtteinte,
            distanceMetres = distanceMetres,
            sortieId = sortie.id,
        )
        val audioFin = lecteur
        if (!terminee) audioFin?.couper()
        jobFin = scope.launch {
            withContext(NonCancellable) {
                val enregistree = try {
                    appli.depot.ajouterSortie(sortie)
                    true
                } catch (e: Exception) {
                    Log.e("FractioSortie", "Échec de l'enregistrement de la sortie", e)
                    false
                }
                SortieEnDirect.publier(if (enregistree) vueFinie else vueFinie.copy(sortieId = null))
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
        active?.let { sauverReprise(construireReprise(it)) }
        if (instance === this) instance = null
        try {
            unregisterReceiver(recepteurEcran)
        } catch (_: IllegalArgumentException) {
        }
        detecteur.arreter()
        boucle?.cancel()
        jobGps?.cancel()
        jobRecalcul?.cancel()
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

        private const val CANAL = "sortie"
        private const val ID_NOTIF = 1
        private const val ACTION_DEMARRER = "fr.fractio.DEMARRER"
        private const val ACTION_ARRETER = "fr.fractio.ARRETER"
        private const val EXTRA_SEANCE = "seance"

        private const val TOLERANCE_MS = 1_500L
        private const val TOUR_ECRAN_ALLUME_MS = 250L
        private const val TOUR_ECRAN_ETEINT_MS = 2_000L
        private const val TOUR_ECRAN_ETEINT_REACTIF_MS = 10_000L
        private const val INTERVALLE_SAUVEGARDE_REPRISE_MS = 15_000L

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
