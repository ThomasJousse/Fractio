package fr.fractio.sortie

import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fr.fractio.core.COMPTE_A_REBOURS_SECONDES
import fr.fractio.core.Seance
import fr.fractio.gps.CapteurGps

private const val TAG_SYSTEME = "FractioSortie"

/** Démarre le service au premier plan avec le type adapté (média seul, ou média + localisation). */
internal fun Service.passerAuPremierPlanSortie(notification: Notification, avecGps: Boolean): Boolean {
    val typeService = if (avecGps && CapteurGps.autorisationAccordee(this)) {
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
    } else {
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
    }
    return try {
        ServiceCompat.startForeground(this, NotificationsSortie.ID_NOTIF, notification, typeService)
        true
    } catch (e: Exception) {
        if (avecGps) {
            Log.w(TAG_SYSTEME, "Passage au premier plan avec localisation refusé, repli sur média seul", e)
        }
        try {
            ServiceCompat.startForeground(this, NotificationsSortie.ID_NOTIF, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            true
        } catch (eRepli: Exception) {
            Log.e(TAG_SYSTEME, "Impossible de passer le service de sortie au premier plan", eRepli)
            stopSelf()
            false
        }
    }
}

/** Gère le wake lock partiel pendant la durée d'une sortie écran éteint. */
internal class VerrouReveilSortie(private val powerManager: PowerManager) {
    private var verrou: PowerManager.WakeLock? = null

    fun prendre(seance: Seance) {
        relacher()
        verrou = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Fractio:sortie").apply {
            setReferenceCounted(false)
            acquire((COMPTE_A_REBOURS_SECONDES + seance.dureeTotaleSecondes) * 1000L + 30 * 60_000L)
        }
    }

    fun relacher() {
        verrou?.let { if (it.isHeld) it.release() }
        verrou = null
    }
}

/** Écoute le réveil de l'écran pour rafraîchir immédiatement le chronomètre de sortie. */
internal class RecepteurEcranSortie(
    private val context: Context,
    private val surReveil: () -> Unit,
) {
    private val recepteur = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            surReveil()
        }
    }

    fun enregistrer() {
        ContextCompat.registerReceiver(
            context,
            recepteur,
            IntentFilter(Intent.ACTION_SCREEN_ON),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun desenregistrer() {
        try {
            context.unregisterReceiver(recepteur)
        } catch (_: IllegalArgumentException) {
        }
    }
}
