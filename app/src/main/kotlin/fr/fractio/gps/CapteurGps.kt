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
 */
object CapteurGps {

    fun autorisationAccordee(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Récupère une position actuelle fraîche (ou dernière position récente < 2 min). */
    @SuppressLint("MissingPermission")
    suspend fun positionActuelle(context: Context, delaiMaxMs: Long = 8_000L): PointGps? {
        if (!autorisationAccordee(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null

        // Si une position très récente (< 2 min) et précise (< 45 m) existe déjà, réponse instantanée.
        val recente = dernierePositionConnue(lm)
        if (recente != null) {
            val ageMs = (SystemClock.elapsedRealtimeNanos() - recente.elapsedRealtimeNanos) / 1_000_000L
            if (ageMs in 0..120_000L && recente.accuracy <= 45f) {
                return PointGps(recente.latitude, recente.longitude)
            }
        }

        val fournisseur = meilleurFournisseur(lm) ?: return recente?.let { PointGps(it.latitude, it.longitude) }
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
        } catch (_: Exception) {
        } finally {
            signal.cancel()
        }
        return recente?.let { PointGps(it.latitude, it.longitude) }
    }

    /** Flux continu de positions GPS pendant la sortie (toutes les ~2 s ou 3 m). */
    @SuppressLint("MissingPermission")
    fun suivre(context: Context, intervalleMs: Long = 2_000L): Flow<MesureGps> = callbackFlow {
        if (!autorisationAccordee(context)) {
            close()
            return@callbackFlow
        }
        val lm = context.getSystemService(LocationManager::class.java)
        if (lm == null) {
            close()
            return@callbackFlow
        }
        val fournisseur = meilleurFournisseur(lm)
        if (fournisseur == null) {
            close()
            return@callbackFlow
        }
        val requete = LocationRequestCompat.Builder(intervalleMs)
            .setMinUpdateIntervalMillis(1_000L)
            .setMinUpdateDistanceMeters(2f)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
            .build()

        val ecouteur = LocationListenerCompat { loc ->
            trySend(
                MesureGps(
                    point = PointGps(loc.latitude, loc.longitude),
                    precisionMetres = loc.accuracy,
                    instantElapsedMs = loc.elapsedRealtimeNanos / 1_000_000L,
                    altitudeMetres = if (loc.hasAltitude()) loc.altitude else null,
                ),
            )
        }
        try {
            LocationManagerCompat.requestLocationUpdates(lm, fournisseur, requete, ecouteur, Looper.getMainLooper())
        } catch (_: Exception) {
            close()
            return@callbackFlow
        }
        awaitClose {
            try {
                LocationManagerCompat.removeUpdates(lm, ecouteur)
            } catch (_: Exception) {
            }
        }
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
            } catch (_: Exception) {
                null
            }
        }.maxByOrNull { it.time }
    }

    private fun meilleurFournisseur(lm: LocationManager): String? {
        val ordre = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }
        return ordre.firstOrNull { provider ->
            try {
                lm.allProviders.contains(provider) && lm.isProviderEnabled(provider)
            } catch (_: Exception) {
                false
            }
        } ?: ordre.firstOrNull { provider ->
            try {
                lm.allProviders.contains(provider)
            } catch (_: Exception) {
                false
            }
        }
    }
}
