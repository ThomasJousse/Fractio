package fr.fractio

import android.os.RemoteException
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Sortie
import fr.fractio.sante.ConvertisseurSanteConnect
import fr.fractio.sante.EtatPermissionsSanteConnect
import fr.fractio.sante.PasserelleSanteConnect
import fr.fractio.sante.ResultatSyncSanteConnect
import fr.fractio.sante.StatutSdkSanteConnect
import fr.fractio.sante.SyncSanteConnect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Tests du Lot 2 : conversion pure, états SDK, permissions partielles, erreurs et idempotence Santé Connect. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SyncSanteConnectTest {

    private val fuseauParis = ZoneId.of("Europe/Paris")

    private class FaussePasserelle(
        var statut: StatutSdkSanteConnect = StatutSdkSanteConnect.DISPONIBLE,
        var permissions: Set<String> = SyncSanteConnect.PERMISSIONS_ECRITURE,
        var erreurStatut: Throwable? = null,
        var erreurPermissions: Throwable? = null,
        var erreurInsertion: Throwable? = null,
    ) : PasserelleSanteConnect {
        var appelsStatut = 0
        var appelsPermissions = 0
        var appelsInsertion = 0

        /** Simule la déduplication Santé Connect par type d'enregistrement + clientRecordId. */
        val stock = linkedMapOf<Pair<Class<out Record>, String?>, Record>()
        val historiqueLots = mutableListOf<List<Record>>()

        override fun statutSdk(): StatutSdkSanteConnect {
            appelsStatut++
            erreurStatut?.let { throw it }
            return statut
        }

        override suspend fun permissionsAccordees(): Set<String> {
            appelsPermissions++
            erreurPermissions?.let { throw it }
            return permissions
        }

        override suspend fun inserer(enregistrements: List<Record>) {
            appelsInsertion++
            erreurInsertion?.let { throw it }
            historiqueLots += enregistrements
            for (enregistrement in enregistrements) {
                stock[enregistrement::class.java to enregistrement.metadata.clientRecordId] = enregistrement
            }
        }
    }

    private fun sortieExemple(
        id: String = "abc-123",
        debutEpochMs: Long = Instant.parse("2026-06-15T06:30:00Z").toEpochMilli(),
        nomSeance: String = "Fractionné doux",
        terminee: Boolean = true,
        dureeSecondes: Int = 1800,
        distanceMetres: Int? = 5240,
        note: String? = "Note privée à ne pas envoyer",
        ressenti: Int? = 4,
    ) = Sortie(
        id = id,
        debutEpochMs = debutEpochMs,
        nomSeance = nomSeance,
        terminee = terminee,
        dureeSecondes = dureeSecondes,
        distanceMetres = distanceMetres,
        note = note,
        ressenti = ressenti,
    )

    @Test
    fun `constantes de permissions correspondent au manifeste`() {
        assertEquals("android.permission.health.WRITE_EXERCISE", SyncSanteConnect.PERMISSION_ECRITURE_EXERCICE)
        assertEquals("android.permission.health.WRITE_DISTANCE", SyncSanteConnect.PERMISSION_ECRITURE_DISTANCE)
        assertEquals(2, SyncSanteConnect.PERMISSIONS_ECRITURE.size)
    }

    @Test
    fun `conversion pure produit exercice course et distance avec metadonnees telephone et ids distincts`() {
        val sortie = sortieExemple()
        val resultat = ConvertisseurSanteConnect.convertir(
            sortie = sortie,
            inclureDistance = true,
            fuseau = fuseauParis,
        )

        assertNotNull(resultat)
        val exercice = resultat!!.exercice
        val distance = resultat.distance
        assertNotNull(distance)

        val debutAttendu = Instant.parse("2026-06-15T06:30:00Z")
        val finAttendue = Instant.parse("2026-06-15T07:00:00Z")

        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, exercice.exerciseType)
        assertEquals("Fractionné doux", exercice.title)
        assertNull("La note personnelle ne doit pas être envoyée à Santé Connect", exercice.notes)
        assertEquals(debutAttendu, exercice.startTime)
        assertEquals(finAttendue, exercice.endTime)
        assertEquals(ZoneOffset.ofHours(2), exercice.startZoneOffset)
        assertEquals(ZoneOffset.ofHours(2), exercice.endZoneOffset)
        assertEquals(Metadata.RECORDING_METHOD_ACTIVELY_RECORDED, exercice.metadata.recordingMethod)
        assertEquals(Device.TYPE_PHONE, exercice.metadata.device?.type)
        assertEquals("fractio-sortie-abc-123", exercice.metadata.clientRecordId)
        assertEquals(1L, exercice.metadata.clientRecordVersion)

        assertEquals(debutAttendu, distance!!.startTime)
        assertEquals(finAttendue, distance.endTime)
        assertEquals(ZoneOffset.ofHours(2), distance.startZoneOffset)
        assertEquals(ZoneOffset.ofHours(2), distance.endZoneOffset)
        assertEquals(5240.0, distance.distance.inMeters, 0.001)
        assertEquals(Metadata.RECORDING_METHOD_ACTIVELY_RECORDED, distance.metadata.recordingMethod)
        assertEquals(Device.TYPE_PHONE, distance.metadata.device?.type)
        assertEquals("fractio-distance-abc-123", distance.metadata.clientRecordId)
        assertEquals(1L, distance.metadata.clientRecordVersion)

        assertNotEquals(exercice.metadata.clientRecordId, distance.metadata.clientRecordId)
        assertEquals(2, resultat.versListe().size)
    }

    @Test
    fun `conversion gere changement d heure et titre vide`() {
        // Passage à l'heure d'hiver à Paris : 25 octobre 2026 (00:30Z = +02:00, 01:30Z = +01:00)
        val sortie = sortieExemple(
            debutEpochMs = Instant.parse("2026-10-25T00:30:00Z").toEpochMilli(),
            dureeSecondes = 3600,
            nomSeance = "   ",
            distanceMetres = null,
        )

        val resultat = ConvertisseurSanteConnect.convertir(
            sortie = sortie,
            inclureDistance = true,
            fuseau = fuseauParis,
        )!!

        assertEquals(ConvertisseurSanteConnect.TITRE_DEFAUT, resultat.exercice.title)
        assertEquals(ZoneOffset.ofHours(2), resultat.exercice.startZoneOffset)
        assertEquals(ZoneOffset.ofHours(1), resultat.exercice.endZoneOffset)
        assertNull(resultat.distance)
        assertEquals(1, resultat.versListe().size)
    }

    @Test
    fun `conversion refuse duree nulle negative ou id vide`() {
        assertNull(ConvertisseurSanteConnect.convertir(sortieExemple(dureeSecondes = 0), inclureDistance = true))
        assertNull(ConvertisseurSanteConnect.convertir(sortieExemple(dureeSecondes = -30), inclureDistance = true))
        assertNull(ConvertisseurSanteConnect.convertir(sortieExemple(id = "   "), inclureDistance = true))
    }

    @Test
    fun `conversion omet la distance si absente nulle negative aberrante ou non autorisee`() {
        val sansDistance = ConvertisseurSanteConnect.convertir(sortieExemple(distanceMetres = null), true)!!
        val distanceNulle = ConvertisseurSanteConnect.convertir(sortieExemple(distanceMetres = 0), true)!!
        val distanceNegative = ConvertisseurSanteConnect.convertir(sortieExemple(distanceMetres = -50), true)!!
        val distanceAberrante = ConvertisseurSanteConnect.convertir(
            sortieExemple(distanceMetres = ConvertisseurSanteConnect.DISTANCE_MAX_METRES + 1),
            true,
        )!!
        val distanceRefusee = ConvertisseurSanteConnect.convertir(sortieExemple(distanceMetres = 5000), false)!!

        assertNull(sansDistance.distance)
        assertNull(distanceNulle.distance)
        assertNull(distanceNegative.distance)
        assertNull(distanceAberrante.distance)
        assertNull(distanceRefusee.distance)
    }

    @Test
    fun `envoyerSortie renvoie DureeInvalide sans appeler Sante Connect`() = runBlocking {
        val passerelle = FaussePasserelle()
        val sync = SyncSanteConnect(passerelle) { fuseauParis }

        assertEquals(ResultatSyncSanteConnect.DureeInvalide, sync.envoyerSortie(sortieExemple(dureeSecondes = 0)))
        assertEquals(ResultatSyncSanteConnect.DureeInvalide, sync.envoyerSortie(sortieExemple(dureeSecondes = -1)))
        assertEquals(ResultatSyncSanteConnect.DureeInvalide, sync.envoyerSortie(sortieExemple(id = "")))
        assertEquals(0, passerelle.appelsStatut)
        assertEquals(0, passerelle.appelsPermissions)
        assertEquals(0, passerelle.appelsInsertion)
    }

    @Test
    fun `envoyerSortie gere les trois etats du SDK et une exception sur statutSdk`() = runBlocking {
        val passerelle = FaussePasserelle(statut = StatutSdkSanteConnect.MISE_A_JOUR_REQUISE)
        val sync = SyncSanteConnect(passerelle) { fuseauParis }

        assertEquals(StatutSdkSanteConnect.MISE_A_JOUR_REQUISE, sync.statutSdk())
        assertEquals(ResultatSyncSanteConnect.MiseAJourRequise, sync.envoyerSortie(sortieExemple()))
        assertEquals(EtatPermissionsSanteConnect(false, false), sync.etatPermissions())
        assertEquals(0, passerelle.appelsPermissions)
        assertEquals(0, passerelle.appelsInsertion)

        passerelle.statut = StatutSdkSanteConnect.INDISPONIBLE
        assertEquals(StatutSdkSanteConnect.INDISPONIBLE, sync.statutSdk())
        assertEquals(ResultatSyncSanteConnect.Indisponible, sync.envoyerSortie(sortieExemple()))
        assertEquals(0, passerelle.appelsInsertion)

        passerelle.erreurStatut = RuntimeException("IPC indisponible")
        assertEquals(StatutSdkSanteConnect.INDISPONIBLE, sync.statutSdk())
        assertEquals(ResultatSyncSanteConnect.Indisponible, sync.envoyerSortie(sortieExemple()))
    }

    @Test
    fun `permission partielle ecrit uniquement l exercice sans la distance`() = runBlocking {
        val passerelle = FaussePasserelle(
            permissions = setOf(SyncSanteConnect.PERMISSION_ECRITURE_EXERCICE),
        )
        val sync = SyncSanteConnect(passerelle) { fuseauParis }

        val etat = sync.etatPermissions()
        assertTrue(etat.exerciceAutorise)
        assertFalse(etat.distanceAutorisee)
        assertTrue(etat.partielle)
        assertFalse(etat.toutesAutorisees)

        val resultat = sync.envoyerSortie(sortieExemple(distanceMetres = 4200))
        assertEquals(ResultatSyncSanteConnect.Envoye(avecDistance = false), resultat)
        assertEquals(1, passerelle.stock.size)
        assertTrue(passerelle.stock.values.single() is ExerciseSessionRecord)
    }

    @Test
    fun `permission exercice manquante ou distance seule bloque l envoi sans ecrire`() = runBlocking {
        val passerelle = FaussePasserelle(permissions = emptySet())
        val sync = SyncSanteConnect(passerelle) { fuseauParis }

        assertEquals(ResultatSyncSanteConnect.PermissionManquante, sync.envoyerSortie(sortieExemple()))
        assertEquals(0, passerelle.appelsInsertion)

        passerelle.permissions = setOf(SyncSanteConnect.PERMISSION_ECRITURE_DISTANCE)
        val etat = sync.etatPermissions()
        assertFalse(etat.exerciceAutorise)
        assertTrue(etat.distanceAutorisee)
        assertFalse(etat.partielle)
        assertEquals(ResultatSyncSanteConnect.PermissionManquante, sync.envoyerSortie(sortieExemple()))
        assertEquals(0, passerelle.appelsInsertion)
    }

    @Test
    fun `erreurs systeme et revocation sont gerees proprement sans plantage ni fuite technique`() = runBlocking {
        val passerelle = FaussePasserelle(erreurInsertion = SecurityException("WRITE_EXERCISE revoked"))
        val sync = SyncSanteConnect(passerelle) { fuseauParis }

        assertEquals(ResultatSyncSanteConnect.PermissionManquante, sync.envoyerSortie(sortieExemple()))

        val erreurs = listOf(
            RemoteException("Binder mort"),
            IOException("E/S KO"),
            IllegalStateException("Provider indisponible"),
            RuntimeException("detail-interne-secret"),
        )
        for (erreur in erreurs) {
            passerelle.erreurInsertion = erreur
            val resultat = sync.envoyerSortie(sortieExemple())
            assertTrue("Attendu Erreur pour ${erreur::class.simpleName}, reçu $resultat", resultat is ResultatSyncSanteConnect.Erreur)
            val message = (resultat as ResultatSyncSanteConnect.Erreur).message
            assertTrue(message.isNotBlank())
            assertFalse("Le message utilisateur ne doit pas exposer d'exception interne", message.contains("Exception"))
            assertFalse(message.contains("detail-interne-secret"))
            assertFalse(message.contains("Binder"))
        }

        // Erreur lors de la lecture des permissions
        passerelle.erreurInsertion = null
        passerelle.erreurPermissions = IllegalStateException("lecture KO")
        assertEquals(EtatPermissionsSanteConnect(false, false), sync.etatPermissions())
        assertTrue(sync.envoyerSortie(sortieExemple()) is ResultatSyncSanteConnect.Erreur)
    }

    @Test
    fun `annulation coroutine n est jamais avalee`() = runBlocking {
        val passerelle = FaussePasserelle(erreurPermissions = CancellationException("annulé"))
        val sync = SyncSanteConnect(passerelle) { fuseauParis }

        try {
            sync.etatPermissions()
            fail("etatPermissions doit propager CancellationException")
        } catch (_: CancellationException) {
            // Attendu
        }

        try {
            sync.envoyerSortie(sortieExemple())
            fail("envoyerSortie doit propager CancellationException")
        } catch (_: CancellationException) {
            // Attendu
        }

        passerelle.erreurPermissions = null
        passerelle.erreurInsertion = CancellationException("timeout")
        try {
            sync.envoyerSortie(sortieExemple())
            fail("envoyerSortie doit propager CancellationException à l'insertion")
        } catch (_: CancellationException) {
            // Attendu
        }
    }

    @Test
    fun `envoi repete de la meme sortie est idempotent et enrichit la distance si autorisee ensuite`() = runBlocking {
        val passerelle = FaussePasserelle(
            permissions = setOf(SyncSanteConnect.PERMISSION_ECRITURE_EXERCICE),
        )
        val sync = SyncSanteConnect(passerelle) { fuseauParis }
        val sortie = sortieExemple(id = "idem-1", distanceMetres = 6100)

        // 1er envoi avec permission partielle -> seulement l'exercice
        assertEquals(ResultatSyncSanteConnect.Envoye(avecDistance = false), sync.envoyerSortie(sortie))
        assertEquals(1, passerelle.stock.size)

        // 2e envoi avec permission complète -> même clientRecordId exercice + ajout distance
        passerelle.permissions = SyncSanteConnect.PERMISSIONS_ECRITURE
        assertEquals(ResultatSyncSanteConnect.Envoye(avecDistance = true), sync.envoyerSortie(sortie))
        assertEquals(2, passerelle.stock.size)

        // 3e envoi identique -> aucun doublon créé
        assertEquals(ResultatSyncSanteConnect.Envoye(avecDistance = true), sync.envoyerSortie(sortie))
        assertEquals(2, passerelle.stock.size)
        assertTrue(passerelle.stock.containsKey(ExerciseSessionRecord::class.java to "fractio-sortie-idem-1"))
        assertTrue(passerelle.stock.containsKey(DistanceRecord::class.java to "fractio-distance-idem-1"))

        // Envoi d'une autre sortie -> identifiants distincts
        val autre = sortieExemple(id = "idem-2", distanceMetres = 3000)
        assertEquals(ResultatSyncSanteConnect.Envoye(avecDistance = true), sync.envoyerSortie(autre))
        assertEquals(4, passerelle.stock.size)
        assertTrue(passerelle.stock.containsKey(ExerciseSessionRecord::class.java to "fractio-sortie-idem-2"))
        assertTrue(passerelle.stock.containsKey(DistanceRecord::class.java to "fractio-distance-idem-2"))
    }
}
