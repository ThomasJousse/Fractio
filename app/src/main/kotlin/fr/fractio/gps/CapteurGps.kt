package fr.fractio.gps

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import fr.fractio.core.PointGps
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withTimeoutOrNull

/** Une mesure GPS horodatée. */
data class MesureGps(
    val point: PointGps,
    val precisionMetres: Float,
    val instantElapsedMs: Long,
    val altitudeMetres: Double? = null,
)

/**
 * Accès natif au GPS via [LocationManager] (zéro dépendance Google Play Services).
 * - Pour la localisation ponctuelle avant départ : privilégie le fournisseur fusionné (rapide même en intérieur).
 * - Pour le suivi continu en sortie : privilégie la vraie puce [LocationManager.GPS_PROVIDER]
 *   (moins de bruit réseau et suivi plus stable écran éteint) et rejette les positions périmées en cache.
 */
object CapteurGps {

    private const val TAG = "FractioGps"
    internal const val AGE_MAX_MESURE_SUIVI_MS = 10_000L
    private const val TOLERANCE_HORLOGE_FUTURE_MS = 2_000L

    fun autorisationAccordee(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Récupère une position actuelle fraîche (ou dernière position récente < 2 min). */
    @SuppressLint("MissingPermission")
    suspend fun positionActuelle(context: Context, delaiMaxMs: Long = 8_000L): PointGps? {
        if (!autorisationAccordee(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null

        val recente = dernierePositionConnue(lm)
        if (recente != null) {
            val ageMs = (SystemClock.elapsedRealtimeNanos() - recente.elapsedRealtimeNanos) / 1_000_000L
            if (ageMs in 0..120_000L && recente.accuracy <= 45f) {
                return PointGps(recente.latitude, recente.longitude)
            }
        }

        val fournisseur = meilleurFournisseurPonctuel(lm) ?: return recente?.let { PointGps(it.latitude, it.longitude) }
        val resultat = CompletableDeferred<Location?>()
        val signal = CancellationSignal()
        try {
            LocationManagerCompat.getCurrentLocation(
                lm,
                fournisseur,
                signal,
                context.mainExecutor,
            ) { loc -> resultat.complete(loc) }
            val fraiche = withTimeoutOrNull(delaiMaxMs) { resultat.await() }
            if (fraiche != null) return PointGps(fraiche.latitude, fraiche.longitude)
        } catch (e: Exception) {
            Log.w(TAG, "Échec de la localisation ponctuelle ($fournisseur)", e)
        } finally {
            signal.cancel()
        }
        return recente?.let { PointGps(it.latitude, it.longitude) }
    }

    /** Flux continu de positions GPS fraîches pendant la sortie (toutes les ~1,5 s). */
    @SuppressLint("MissingPermission")
    fun suivre(context: Context, intervalleMs: Long = 1_500L): Flow<MesureGps> = callbackFlow {
        if (!autorisationAccordee(context)) {
            close()
            return@callbackFlow
        }
        val lm = context.getSystemService(LocationManager::class.java)
        if (lm == null) {
            close()
            return@callbackFlow
        }
        val fournisseur = fournisseurSuiviContinu(lm)
        if (fournisseur == null) {
            close()
            return@callbackFlow
        }
        val requete = LocationRequestCompat.Builder(intervalleMs)
            .setMinUpdateIntervalMillis(1_000L)
            .setMinUpdateDistanceMeters(0f)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
            .build()

        val ecouteur = LocationListenerCompat { loc ->
            convertirMesureSuivi(loc)?.let { trySend(it) }
        }
        try {
            LocationManagerCompat.requestLocationUpdates(lm, fournisseur, requete, ecouteur, Looper.getMainLooper())
        } catch (e: Exception) {
            Log.w(TAG, "Impossible de démarrer le suivi GPS ($fournisseur)", e)
            close()
            return@callbackFlow
        }
        awaitClose {
            try {
                LocationManagerCompat.removeUpdates(lm, ecouteur)
            } catch (e: Exception) {
                Log.w(TAG, "Échec lors de l'arrêt des mises à jour GPS", e)
            }
        }
    }

    /** Convertit un [Location] Android en [MesureGps] en écartant les fixes périmés ou sans précision valide. */
    internal fun convertirMesureSuivi(
        loc: Location,
        maintenantElapsedNanos: Long = SystemClock.elapsedRealtimeNanos(),
    ): MesureGps? {
        if (!loc.hasAccuracy() || !loc.accuracy.isFinite() || loc.accuracy <= 0f) return null
        if (!loc.latitude.isFinite() || !loc.longitude.isFinite()) return null
        val ageMs = (maintenantElapsedNanos - loc.elapsedRealtimeNanos) / 1_000_000L
        if (ageMs < -TOLERANCE_HORLOGE_FUTURE_MS || ageMs > AGE_MAX_MESURE_SUIVI_MS) return null
        val altitude = if (loc.hasAltitude() && loc.altitude.isFinite()) loc.altitude else null
        return MesureGps(
            point = PointGps(loc.latitude, loc.longitude),
            precisionMetres = loc.accuracy,
            instantElapsedMs = loc.elapsedRealtimeNanos / 1_000_000L,
            altitudeMetres = altitude,
        )
    }

    @SuppressLint("MissingPermission")
    private fun dernierePositionConnue(lm: LocationManager): Location? {
        val candidats = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }
        return candidats.mapNotNull { provider ->
            try {
                lm.getLastKnownLocation(provider)
            } catch (e: Exception) {
                Log.w(TAG, "Lecture dernière position impossible ($provider)", e)
                null
            }
        }.maxByOrNull { it.time }
    }

    internal fun fournisseurSuiviContinu(lm: LocationManager): String? {
        val ordre = buildList {
            add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }
        return choisirPremierFournisseur(lm, ordre)
    }

    private fun meilleurFournisseurPonctuel(lm: LocationManager): String? {
        val ordre = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }
        return choisirPremierFournisseur(lm, ordre)
    }

    private fun choisirPremierFournisseur(lm: LocationManager, ordre: List<String>): String? {
        val disponibles = try {
            lm.allProviders
        } catch (e: Exception) {
            Log.w(TAG, "Impossible de lister les fournisseurs de localisation", e)
            return null
        }
        return ordre.firstOrNull { provider ->
            try {
                disponibles.contains(provider) && lm.isProviderEnabled(provider)
            } catch (e: Exception) {
                Log.w(TAG, "Vérification fournisseur impossible ($provider)", e)
                false
            }
        } ?: ordre.firstOrNull { provider -> disponibles.contains(provider) }
    }
}
