package fr.fractio.sortie

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat

/**
 * Sait si un appel est en cours : appel téléphonique (sonnerie comprise) ou appel
 * d'appli (WhatsApp…). Sur Android 12+, utilise les écouteurs système réactifs
 * (zéro polling IPC) ; sur Android 10–11, interroge directement le système.
 */
class DetecteurAppel(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val telephonie = context.getSystemService(TelephonyManager::class.java)

    @Volatile
    private var etatTelephone = TelephonyManager.CALL_STATE_IDLE
    private var ecouteTelephoneActive = false
    private var callbackTelephone: Any? = null
    private var ecouteModeAudio: Any? = null

    /** Vrai si les changements d'appel réveillent immédiatement le service via écouteurs système. */
    val reactif: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && ecouteModeAudio != null

    /** Enregistre les écouteurs système (à appeler dans onCreate du service). */
    fun demarrer(onChangement: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            demarrerApi31(onChangement)
        }
    }

    /** Libère les écouteurs système (à appeler dans onDestroy du service). */
    fun arreter() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arreterApi31()
        }
    }

    fun enAppel(): Boolean {
        if (estModeAppel(audio.mode)) return true
        if (ecouteTelephoneActive) return etatTelephone != TelephonyManager.CALL_STATE_IDLE
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        return try {
            @Suppress("DEPRECATION")
            telephonie.callState != TelephonyManager.CALL_STATE_IDLE
        } catch (e: SecurityException) {
            Log.w(TAG, "Lecture de l'état d'appel refusée (${e::class.simpleName})")
            false
        }
    }

    private fun estModeAppel(mode: Int): Boolean =
        mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_RINGTONE ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && mode == AudioManager.MODE_CALL_SCREENING)

    @RequiresApi(Build.VERSION_CODES.S)
    private fun demarrerApi31(onChangement: () -> Unit) {
        val executeur = context.mainExecutor
        val listenerMode = AudioManager.OnModeChangedListener { onChangement() }
        try {
            audio.addOnModeChangedListener(executeur, listenerMode)
            ecouteModeAudio = listenerMode
        } catch (e: Exception) {
            Log.w(TAG, "Écoute des changements de mode audio indisponible (${e::class.simpleName}), repli direct")
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    etatTelephone = state
                    onChangement()
                }
            }
            try {
                telephonie.registerTelephonyCallback(executeur, cb)
                callbackTelephone = cb
                ecouteTelephoneActive = true
            } catch (e: SecurityException) {
                Log.w(TAG, "Enregistrement de l'écoute d'appel refusé (${e::class.simpleName})")
                ecouteTelephoneActive = false
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun arreterApi31() {
        (ecouteModeAudio as? AudioManager.OnModeChangedListener)?.let {
            try {
                audio.removeOnModeChangedListener(it)
            } catch (e: Exception) {
                Log.w(TAG, "Retrait de l'écouteur de mode audio échoué (${e::class.simpleName})")
            }
        }
        ecouteModeAudio = null
        (callbackTelephone as? TelephonyCallback)?.let {
            try {
                telephonie.unregisterTelephonyCallback(it)
            } catch (e: Exception) {
                Log.w(TAG, "Retrait de l'écouteur d'appel échoué (${e::class.simpleName})")
            }
        }
        callbackTelephone = null
        ecouteTelephoneActive = false
    }

    companion object {
        private const val TAG = "FractioAppel"
    }
}
