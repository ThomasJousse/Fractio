package fr.fractio.sortie

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/**
 * Sait si un appel est en cours : appel téléphonique (sonnerie comprise) ou appel
 * d'appli (WhatsApp…). Interrogé à chaque tour du chrono, sans écouteur à gérer.
 */
class DetecteurAppel(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val telephonie = context.getSystemService(TelephonyManager::class.java)

    fun enAppel(): Boolean {
        val mode = audio.mode
        if (mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_RINGTONE ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && mode == AudioManager.MODE_CALL_SCREENING)
        ) {
            return true
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        return try {
            @Suppress("DEPRECATION")
            telephonie.callState != TelephonyManager.CALL_STATE_IDLE
        } catch (e: SecurityException) {
            false
        }
    }
}
