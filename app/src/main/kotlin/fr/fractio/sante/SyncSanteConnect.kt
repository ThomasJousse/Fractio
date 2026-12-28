package fr.fractio.sante

import android.content.Context
import android.os.RemoteException
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Length
import fr.fractio.core.Sortie
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.time.Instant
import java.time.ZoneId

/** État de disponibilité de Santé Connect sur l'appareil. */
enum class StatutSdkSanteConnect {
    DISPONIBLE,
    MISE_A_JOUR_REQUISE,
    INDISPONIBLE,
}

/** Autorisations d'écriture accordées par l'utilisateur dans Santé Connect. */
data class EtatPermissionsSanteConnect(
    val exerciceAutorise: Boolean,
    val distanceAutorisee: Boolean,
) {
    val toutesAutorisees: Boolean get() = exerciceAutorise && distanceAutorisee
    val partielle: Boolean get() = exerciceAutorise && !distanceAutorisee
}

/** Résultat d'une tentative d'envoi d'une [Sortie] vers Santé Connect. */
sealed interface ResultatSyncSanteConnect {
    /** Envoi réussi (`avecDistance = true` si la distance GPS a aussi été enregistrée). */
    data class Envoye(val avecDistance: Boolean) : ResultatSyncSanteConnect

    /** Sortie ignorée car sa durée est nulle/négative ou son identifiant est vide. */
    data object DureeInvalide : ResultatSyncSanteConnect

    /** Santé Connect n'est pas disponible sur cet appareil. */
    data object Indisponible : ResultatSyncSanteConnect

    /** Santé Connect doit être installé ou mis à jour avant de synchroniser. */
    data object MiseAJourRequise : ResultatSyncSanteConnect

    /** L'autorisation d'écriture d'exercice n'est pas accordée (ou a été révoquée). */
    data object PermissionManquante : ResultatSyncSanteConnect

    /** Erreur technique non bloquante, avec message clair prêt à afficher. */
    data class Erreur(val message: String) : ResultatSyncSanteConnect
}

/** Enregistrements Santé Connect prêts à être insérés pour une [Sortie]. */
data class EnregistrementsSanteConnect(
    val exercice: ExerciseSessionRecord,
    val distance: DistanceRecord?,
) {
    fun versListe(): List<Record> = listOfNotNull(exercice, distance)
}

/**
 * Conversion pure d'une [Sortie] Fractio vers les enregistrements Santé Connect.
 * N'envoie que les données annoncées sur l'écran de confidentialité : date, durée, titre et distance GPS optionnelle.
 */
object ConvertisseurSanteConnect {
    const val PREFIXE_ID_SORTIE = "fractio-sortie-"
    const val PREFIXE_ID_DISTANCE = "fractio-distance-"
    const val DISTANCE_MAX_METRES = 1_000_000
    const val VERSION_ENREGISTREMENT = 1L
    const val TITRE_DEFAUT = "Sortie Fractio"

    fun idClientSortie(sortieId: String): String = "$PREFIXE_ID_SORTIE$sortieId"

    fun idClientDistance(sortieId: String): String = "$PREFIXE_ID_DISTANCE$sortieId"

    /**
     * Convertit une [sortie] en enregistrements Santé Connect.
     * Retourne `null` si l'identifiant est vide ou la durée <= 0.
     */
    fun convertir(
        sortie: Sortie,
        inclureDistance: Boolean,
        fuseau: ZoneId = ZoneId.systemDefault(),
    ): EnregistrementsSanteConnect? {
        if (sortie.id.isBlank() || sortie.dureeSecondes <= 0) return null

        val debut = Instant.ofEpochMilli(sortie.debutEpochMs)
        val fin = debut.plusSeconds(sortie.dureeSecondes.toLong())
        val offsetDebut = fuseau.rules.getOffset(debut)
        val offsetFin = fuseau.rules.getOffset(fin)
        val appareil = Device(type = Device.TYPE_PHONE)
        val titre = sortie.nomSeance.trim().ifEmpty { TITRE_DEFAUT }

        val exercice = ExerciseSessionRecord(
            startTime = debut,
            startZoneOffset = offsetDebut,
            endTime = fin,
            endZoneOffset = offsetFin,
            metadata = Metadata.activelyRecorded(
                device = appareil,
                clientRecordId = idClientSortie(sortie.id),
                clientRecordVersion = VERSION_ENREGISTREMENT,
            ),
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
            title = titre,
        )

        val metres = sortie.distanceMetres?.takeIf { inclureDistance && it in 1..DISTANCE_MAX_METRES }
        val distance = metres?.let {
            DistanceRecord(
                startTime = debut,
                startZoneOffset = offsetDebut,
                endTime = fin,
                endZoneOffset = offsetFin,
                distance = Length.meters(it.toDouble()),
                metadata = Metadata.activelyRecorded(
                    device = appareil,
                    clientRecordId = idClientDistance(sortie.id),
                    clientRecordVersion = VERSION_ENREGISTREMENT,
                ),
            )
        }

        return EnregistrementsSanteConnect(exercice = exercice, distance = distance)
    }
}

/** Passerelle injectable vers [HealthConnectClient] pour garder la synchronisation testable. */
interface PasserelleSanteConnect {
    fun statutSdk(): StatutSdkSanteConnect
    suspend fun permissionsAccordees(): Set<String>
    suspend fun inserer(enregistrements: List<Record>)
}

/** Implémentation Android réelle reposant sur [HealthConnectClient]. */
class PasserelleSanteConnectAndroid(context: Context) : PasserelleSanteConnect {
    private val appContext = context.applicationContext

    override fun statutSdk(): StatutSdkSanteConnect = try {
        when (HealthConnectClient.getSdkStatus(appContext)) {
            HealthConnectClient.SDK_AVAILABLE -> StatutSdkSanteConnect.DISPONIBLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> StatutSdkSanteConnect.MISE_A_JOUR_REQUISE
            else -> StatutSdkSanteConnect.INDISPONIBLE
        }
    } catch (e: Exception) {
        Log.w(TAG, "Impossible de vérifier la disponibilité de Santé Connect (${e::class.simpleName})")
        StatutSdkSanteConnect.INDISPONIBLE
    }

    override suspend fun permissionsAccordees(): Set<String> =
        HealthConnectClient.getOrCreate(appContext).permissionController.getGrantedPermissions()

    override suspend fun inserer(enregistrements: List<Record>) {
        HealthConnectClient.getOrCreate(appContext).insertRecords(enregistrements)
    }

    companion object {
        private const val TAG = "FractioSanteConnect"
    }
}

/**
 * Orchestre la vérification d'état, des autorisations et l'envoi idempotent d'une [Sortie]
 * vers Santé Connect sans jamais bloquer ni faire planter Fractio.
 */
class SyncSanteConnect(
    private val passerelle: PasserelleSanteConnect,
    private val fuseau: () -> ZoneId = ZoneId::systemDefault,
) {
    constructor(context: Context) : this(PasserelleSanteConnectAndroid(context))

    fun statutSdk(): StatutSdkSanteConnect = try {
        passerelle.statutSdk()
    } catch (e: Exception) {
        Log.w(TAG, "Erreur lors de la lecture du statut Santé Connect (${e::class.simpleName})")
        StatutSdkSanteConnect.INDISPONIBLE
    }

    suspend fun etatPermissions(): EtatPermissionsSanteConnect {
        if (statutSdk() != StatutSdkSanteConnect.DISPONIBLE) {
            return EtatPermissionsSanteConnect(exerciceAutorise = false, distanceAutorisee = false)
        }
        return try {
            val accordees = passerelle.permissionsAccordees()
            EtatPermissionsSanteConnect(
                exerciceAutorise = PERMISSION_ECRITURE_EXERCICE in accordees,
                distanceAutorisee = PERMISSION_ECRITURE_DISTANCE in accordees,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Erreur lors de la lecture des permissions Santé Connect (${e::class.simpleName})")
            EtatPermissionsSanteConnect(exerciceAutorise = false, distanceAutorisee = false)
        }
    }

    suspend fun envoyerSortie(sortie: Sortie): ResultatSyncSanteConnect {
        if (sortie.id.isBlank() || sortie.dureeSecondes <= 0) {
            return ResultatSyncSanteConnect.DureeInvalide
        }

        when (statutSdk()) {
            StatutSdkSanteConnect.MISE_A_JOUR_REQUISE -> return ResultatSyncSanteConnect.MiseAJourRequise
            StatutSdkSanteConnect.INDISPONIBLE -> return ResultatSyncSanteConnect.Indisponible
            StatutSdkSanteConnect.DISPONIBLE -> Unit
        }

        return try {
            val accordees = passerelle.permissionsAccordees()
            if (PERMISSION_ECRITURE_EXERCICE !in accordees) {
                return ResultatSyncSanteConnect.PermissionManquante
            }
            val distanceAutorisee = PERMISSION_ECRITURE_DISTANCE in accordees
            val enregistrements = ConvertisseurSanteConnect.convertir(
                sortie = sortie,
                inclureDistance = distanceAutorisee,
                fuseau = fuseau(),
            ) ?: return ResultatSyncSanteConnect.DureeInvalide

            passerelle.inserer(enregistrements.versListe())
            ResultatSyncSanteConnect.Envoye(avecDistance = enregistrements.distance != null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Log.w(TAG, "Autorisation Santé Connect refusée ou révoquée (${e::class.simpleName})")
            ResultatSyncSanteConnect.PermissionManquante
        } catch (e: RemoteException) {
            Log.w(TAG, "Santé Connect injoignable (${e::class.simpleName})")
            ResultatSyncSanteConnect.Erreur("Santé Connect n'a pas répondu pour le moment.")
        } catch (e: IOException) {
            Log.w(TAG, "Erreur d'échange avec Santé Connect (${e::class.simpleName})")
            ResultatSyncSanteConnect.Erreur("Santé Connect n'a pas répondu pour le moment.")
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Santé Connect indisponible (${e::class.simpleName})")
            ResultatSyncSanteConnect.Erreur("Santé Connect est temporairement indisponible.")
        } catch (e: Exception) {
            Log.w(TAG, "Échec d'envoi vers Santé Connect (${e::class.simpleName})")
            ResultatSyncSanteConnect.Erreur("Impossible d'enregistrer la sortie dans Santé Connect.")
        }
    }

    companion object {
        private const val TAG = "FractioSanteConnect"

        val PERMISSION_ECRITURE_EXERCICE: String =
            HealthPermission.getWritePermission(ExerciseSessionRecord::class)
        val PERMISSION_ECRITURE_DISTANCE: String =
            HealthPermission.getWritePermission(DistanceRecord::class)
        val PERMISSIONS_ECRITURE: Set<String> = setOf(
            PERMISSION_ECRITURE_EXERCICE,
            PERMISSION_ECRITURE_DISTANCE,
        )
    }
}
