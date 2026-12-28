package fr.fractio.sortie

import android.app.Notification
import android.app.Service
import android.content.pm.ServiceInfo
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import fr.fractio.core.COMPTE_A_REBOURS_SECONDES
import fr.fractio.core.Seance
import fr.fractio.gps.CapteurGps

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
    } catch (_: Exception) {
        try {
            ServiceCompat.startForeground(this, NotificationsSortie.ID_NOTIF, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            true
        } catch (_: Exception) {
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
