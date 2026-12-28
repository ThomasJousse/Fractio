package fr.fractio

import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.Record
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.Bloc
import fr.fractio.core.DirectionVirage
import fr.fractio.core.Etape
import fr.fractio.core.GeometrieGps
import fr.fractio.core.InstructionGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Programme
import fr.fractio.core.Sauvegarde
import fr.fractio.core.Seance
import fr.fractio.core.Sortie
import fr.fractio.core.miseAPlat
import fr.fractio.donnees.Reglages
import fr.fractio.sante.ConvertisseurSanteConnect
import fr.fractio.sante.PasserelleSanteConnect
import fr.fractio.sante.ResultatSyncSanteConnect
import fr.fractio.sante.StatutSdkSanteConnect
import fr.fractio.sante.SyncSanteConnect
import fr.fractio.sortie.RepriseSortie
import fr.fractio.sortie.ResultatFinalisationSortie
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.sortie.SortieService
import fr.fractio.sortie.creerSortieActive
import fr.fractio.sortie.executerSyncSanteConnectFinSortie
import fr.fractio.sortie.finaliserBilanSortie
import fr.fractio.sortie.synchroniserSanteConnectAutomatique
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Socle commun pour exécuter une vraie séance dans [SortieService] sous Robolectric. */
abstract class BaseSortieServiceTest {

    protected val appli: FractioAppli = ApplicationProvider.getApplicationContext()

    // 2 × (5 s Vite / 5 s Marche) = 20 s
    protected val seance = Seance(
        nom = "Test salon",
        corps = listOf(
            Bloc(
                repetitions = 2,
                etapes = listOf(Etape(dureeSecondes = 5, allure = Allure.VITE), Etape(dureeSecondes = 5, allure = Allure.MARCHE)),
            ),
        ),
    )

    private lateinit var syncOriginale: SyncSanteConnect

    protected class FaussePasserelleSanteConnect(
        var statut: StatutSdkSanteConnect = StatutSdkSanteConnect.DISPONIBLE,
        var permissions: Set<String> = SyncSanteConnect.PERMISSIONS_ECRITURE,
        var erreurInsertion: Throwable? = null,
        var avantInsertion: (() -> Unit)? = null,
    ) : PasserelleSanteConnect {
        @Volatile
        var appelsStatut = 0

        @Volatile
        var appelsInsertion = 0

        val enregistrementsRecus = mutableListOf<Record>()

        override fun statutSdk(): StatutSdkSanteConnect {
            appelsStatut++
            return statut
        }

        override suspend fun permissionsAccordees(): Set<String> = permissions

        override suspend fun inserer(enregistrements: List<Record>) {
            avantInsertion?.invoke()
            appelsInsertion++
            erreurInsertion?.let { throw it }
            synchronized(enregistrementsRecus) {
                enregistrementsRecus.addAll(enregistrements)
            }
        }
    }

    @Before
    fun preparer() {
        syncOriginale = appli.syncSanteConnect
        appli.reglages.changerSyncSanteConnectActive(false)
        SortieEnDirect.acquitter()
    }

    @After
    fun nettoyer() {
        appli.syncSanteConnect = syncOriginale
        appli.reglages.changerSyncSanteConnectActive(false)
        appli.reglages.sortieEnCours = null
        appli.reglages.parcoursADemarrer = null
        SortieEnDirect.acquitter()
    }

    /** Fait avancer l'horloge du téléphone, en laissant travailler la base de données. */
    protected fun avancer(secondes: Int) {
        repeat(secondes * 4) {
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            // La voix « répond » qu'elle est prête dès qu'elle est créée.
            ShadowTextToSpeech.getLastTextToSpeechInstance()?.let { tts ->
                shadowOf(tts).onInitListener?.onInit(TextToSpeech.SUCCESS)
            }
        }
    }

    protected fun demarrer(): ServiceController<SortieService> {
        runBlocking { appli.depot.enregistrer(seance) }
        SortieService.demarrer(appli, seance.id)
        val intent = shadowOf(appli).nextStartedService
        return Robolectric.buildService(SortieService::class.java, intent).create().startCommand(0, 1)
    }

    protected fun journal(): List<Sortie> = runBlocking { appli.depot.journal.first() }

    protected fun attendreJournal(): List<Sortie> {
        repeat(200) {
            val j = journal()
            if (j.isNotEmpty()) return j
            avancer(1)
        }
        return journal()
    }

    protected fun attendreEnCours() {
        repeat(40) {
            if (SortieEnDirect.vue.value is SortieEnDirect.Vue.EnCours) return
            avancer(1)
        }
    }

    protected fun attendreVueFinie() {
        repeat(80) {
            if (SortieEnDirect.vue.value is SortieEnDirect.Vue.Finie) return
            avancer(1)
        }
    }

    protected fun attendreServiceArrete(controller: ServiceController<SortieService>) {
        repeat(80) {
            if (shadowOf(controller.get()).isStoppedBySelf) return
            avancer(1)
        }
    }

    protected fun attendreSyncFinSortieResolue(): SortieEnDirect.Vue.Finie {
        repeat(200) {
            val vue = SortieEnDirect.vue.value
            if (vue is SortieEnDirect.Vue.Finie && vue.etatSanteConnect !is SortieEnDirect.EtatSyncFinSortie.EnCours) {
                return vue
            }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        }
        return SortieEnDirect.vue.value as SortieEnDirect.Vue.Finie
    }

    protected fun avancerJusquaPremiereSecondeApresDepart(): Programme.Etat.EnCours {
        repeat(120) {
            val vue = SortieEnDirect.vue.value as? SortieEnDirect.Vue.EnCours
            val etat = vue?.etat
            if (etat is Programme.Etat.EnCours) return etat
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            ShadowTextToSpeech.getLastTextToSpeechInstance()?.let { tts ->
                shadowOf(tts).onInitListener?.onInit(TextToSpeech.SUCCESS)
            }
        }
        error("État EnCours non atteint, vue = ${SortieEnDirect.vue.value}")
    }
}

/** Joue une vraie séance dans le service, horloge simulée, jusqu'au journal. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SortieServiceTest : BaseSortieServiceTest() {

    @Test
    fun `sortie complete notee terminee`() {
        demarrer()
        attendreEnCours()
        val vue = SortieEnDirect.vue.value
        assertTrue("vue = $vue", vue is SortieEnDirect.Vue.EnCours)
        avancer(40)

        val sorties = attendreJournal()
        attendreVueFinie()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertEquals(1, sorties.size)
        assertTrue(sorties[0].terminee)
        assertEquals(20, sorties[0].dureeSecondes)
        assertEquals("Test salon", sorties[0].nomSeance)

        val dits = ShadowTextToSpeech.getLastTextToSpeechInstance()?.let { shadowOf(it).spokenTextList }.orEmpty()
        assertEquals("Départ dans 10 secondes", dits.firstOrNull())
        assertTrue("dits = $dits", "Corps de séance" in dits)
        assertTrue("dits = $dits", "Vite, 5 secondes, 1 sur 2" in dits)
        assertTrue(appli.reglages.sortieEnCours == null)
        SortieEnDirect.acquitter()
    }

    @Test
    fun `arret en cours note l'etape atteinte`() {
        val service = demarrer()
        attendreEnCours()
        assertTrue(SortieEnDirect.vue.value is SortieEnDirect.Vue.EnCours)
        // Laisse passer le compte à rebours et la 1re étape (5 s) : on est dans « Marche 1 / 2 ».
        val etat = SortieEnDirect.vue.value as SortieEnDirect.Vue.EnCours
        val restantAvantDepart = (etat.etat as? fr.fractio.core.Programme.Etat.CompteARebours)?.restantMs ?: 0L
        avancer(((restantAvantDepart / 1000).toInt() + 7))

        SortieService.arreter(appli)
        service.get().onStartCommand(shadowOf(appli).nextStartedService, 0, 2)
        val sorties = attendreJournal()
        attendreVueFinie()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertEquals(1, sorties.size)
        assertFalse(sorties[0].terminee)
        assertEquals("Corps · étape 2 sur 4 · Marche 1 / 2", sorties[0].etapeAtteinte)
        assertTrue(sorties[0].dureeSecondes in 6..8)
        assertTrue(SortieEnDirect.vue.value is SortieEnDirect.Vue.Finie)
        SortieEnDirect.acquitter()
    }

    @Test
    fun `sortie terminee avec sync active envoie vers Sante Connect apres sauvegarde et ecran de fin`() {
        val passerelle = FaussePasserelleSanteConnect()
        appli.syncSanteConnect = SyncSanteConnect(passerelle)
        appli.reglages.changerSyncSanteConnectActive(true)

        val controller = demarrer()
        var etaitSauvee = false
        var etaitVueFinie = false
        var serviceEncoreActif = false
        passerelle.avantInsertion = {
            etaitSauvee = runBlocking { appli.depot.journal.first().isNotEmpty() }
            etaitVueFinie = SortieEnDirect.vue.value is SortieEnDirect.Vue.Finie
            serviceEncoreActif = !shadowOf(controller.get()).isStoppedBySelf
        }

        attendreEnCours()
        avancer(40)
        val sorties = attendreJournal()
        attendreServiceArrete(controller)

        assertEquals(1, sorties.size)
        assertTrue(sorties[0].terminee)
        assertEquals(20, sorties[0].dureeSecondes)
        assertEquals(1, passerelle.appelsInsertion)
        assertTrue("La sortie doit déjà être sauvegardée avant l'envoi", etaitSauvee)
        assertTrue("L'écran de fin doit déjà être affiché avant l'envoi", etaitVueFinie)
        assertTrue("Le service doit rester actif le temps de l'envoi", serviceEncoreActif)
        assertTrue("Le service doit se fermer après l'envoi", shadowOf(controller.get()).isStoppedBySelf)
        val attendu = ConvertisseurSanteConnect.idClientSortie(sorties[0].id)
        assertTrue(passerelle.enregistrementsRecus.any { it.metadata.clientRecordId == attendu })
    }

    @Test
    fun `sortie terminee avec sync desactivee n envoie pas vers Sante Connect`() {
        val passerelle = FaussePasserelleSanteConnect()
        appli.syncSanteConnect = SyncSanteConnect(passerelle)
        appli.reglages.changerSyncSanteConnectActive(false)

        val controller = demarrer()
        attendreEnCours()
        avancer(40)
        val sorties = attendreJournal()
        attendreServiceArrete(controller)

        assertEquals(1, sorties.size)
        assertTrue(sorties[0].terminee)
        assertEquals(0, passerelle.appelsStatut)
        assertEquals(0, passerelle.appelsInsertion)
    }

    @Test
    fun `sortie arretee avec sync active n envoie pas vers Sante Connect`() {
        val passerelle = FaussePasserelleSanteConnect()
        appli.syncSanteConnect = SyncSanteConnect(passerelle)
        appli.reglages.changerSyncSanteConnectActive(true)

        val service = demarrer()
        attendreEnCours()
        val etat = SortieEnDirect.vue.value as SortieEnDirect.Vue.EnCours
        val restantAvantDepart = (etat.etat as? fr.fractio.core.Programme.Etat.CompteARebours)?.restantMs ?: 0L
        avancer(((restantAvantDepart / 1000).toInt() + 7))

        SortieService.arreter(appli)
        service.get().onStartCommand(shadowOf(appli).nextStartedService, 0, 2)
        val sorties = attendreJournal()
        attendreServiceArrete(service)

        assertEquals(1, sorties.size)
        assertFalse(sorties[0].terminee)
        assertEquals(0, passerelle.appelsStatut)
        assertEquals(0, passerelle.appelsInsertion)
        assertTrue(SortieEnDirect.vue.value is SortieEnDirect.Vue.Finie)
    }

    @Test
    fun `sortie terminee reste enregistree et ferme le service malgre une erreur Sante Connect`() {
        val passerelle = FaussePasserelleSanteConnect(erreurInsertion = RuntimeException("IPC KO"))
        appli.syncSanteConnect = SyncSanteConnect(passerelle)
        appli.reglages.changerSyncSanteConnectActive(true)

        val controller = demarrer()
        attendreEnCours()
        avancer(40)
        val sorties = attendreJournal()
        attendreServiceArrete(controller)

        assertEquals(1, sorties.size)
        assertTrue(sorties[0].terminee)
        assertEquals(20, sorties[0].dureeSecondes)
        assertEquals(1, passerelle.appelsInsertion)
        val vue = SortieEnDirect.vue.value as? SortieEnDirect.Vue.Finie
        assertEquals(sorties[0].id, vue?.sortieId)
        assertTrue("Le service doit se fermer même si Santé Connect échoue", shadowOf(controller.get()).isStoppedBySelf)
    }

    @Test
    fun `sync auto ignore echec de sauvegarde ou duree nulle et respecte le delai plafond`() = runBlocking {
        val passerelle = FaussePasserelleSanteConnect()
        val sync = SyncSanteConnect(passerelle)
        appli.reglages.changerSyncSanteConnectActive(true)
        val scopeTest = CoroutineScope(SupervisorJob())
        try {
            val sortieValide = Sortie(
                id = "s-ok",
                debutEpochMs = 1_765_000_000_000L,
                nomSeance = "Test",
                terminee = true,
                dureeSecondes = 60,
            )
            val vue = SortieEnDirect.Vue.Finie("Test", true, 60, null, null, sortieValide.id)

            assertNull(
                synchroniserSanteConnectAutomatique(
                    finalisation = ResultatFinalisationSortie(sortieValide, vue.copy(sortieId = null), enregistree = false),
                    terminee = true,
                    reglages = appli.reglages,
                    syncSanteConnect = sync,
                    scope = scopeTest,
                ),
            )
            val sortieNulle = sortieValide.copy(dureeSecondes = 0)
            assertNull(
                synchroniserSanteConnectAutomatique(
                    finalisation = ResultatFinalisationSortie(sortieNulle, vue.copy(dureeSecondes = 0), enregistree = true),
                    terminee = true,
                    reglages = appli.reglages,
                    syncSanteConnect = sync,
                    scope = scopeTest,
                ),
            )
            assertEquals(0, passerelle.appelsStatut)
            assertEquals(0, passerelle.appelsInsertion)

            passerelle.avantInsertion = {
                try {
                    Thread.sleep(2_000L)
                } catch (_: InterruptedException) {
                }
            }
            val debutNs = System.nanoTime()
            val resultat = synchroniserSanteConnectAutomatique(
                finalisation = ResultatFinalisationSortie(sortieValide, vue, enregistree = true),
                terminee = true,
                reglages = appli.reglages,
                syncSanteConnect = sync,
                scope = scopeTest,
                delaiMaxMs = 100L,
            )
            val ecouleMs = (System.nanoTime() - debutNs) / 1_000_000L
            assertNull(resultat)
            assertTrue("La synchro auto ne doit pas bloquer au-delà du plafond ($ecouleMs ms)", ecouleMs < 1_000L)
        } finally {
            scopeTest.cancel()
        }
    }

    @Test
    fun `finaliserBilanSortie conserve sortieEnCours et ne calibre pas si ecriture echoue`() = runBlocking {
        val reprise = RepriseSortie(
            seance = seance,
            departElapsedMs = SystemClock.elapsedRealtime() - 15_000L,
            debutEpochMs = 1_765_000_000_000L,
            parcours = ParcoursBoucle(
                depart = PointGps(48.8566, 2.3522),
                points = listOf(PointGps(48.8566, 2.3522), PointGps(48.8600, 2.3560)),
                distanceTotaleMetres = 1200,
                instructions = emptyList(),
            ),
        )
        val jsonReprise = Sauvegarde.jsonCompact.encodeToString(RepriseSortie.serializer(), reprise)
        appli.reglages.sortieEnCours = jsonReprise
        appli.reglages.basculerSeanceProgramme(seance.id, faiteParJournal = true)
        val active = creerSortieActive(reprise, Programme(seance.miseAPlat()), guidage = null)
        repeat(5) {
            active.calibration.enregistrerSegment(Allure.FOOTING, distanceMetres = 28.0, dureeSecondes = 10.0, precisionMetres = 5f)
        }
        val vitessesAvant = appli.reglages.profilVitesses.value

        val echec = finaliserBilanSortie(
            a = active,
            terminee = true,
            reglages = appli.reglages,
            depot = appli.depot,
            enregistrerSortie = { throw IllegalStateException("Disque plein") },
        )
        assertFalse(echec.enregistree)
        assertNull(echec.vueFinie.sortieId)
        assertEquals(jsonReprise, appli.reglages.sortieEnCours)
        assertEquals(vitessesAvant, appli.reglages.profilVitesses.value)
        assertTrue(seance.id in appli.reglages.seancesDecochees.value)

        // Une reprise d'une autre sortie plus récente ne doit pas être effacée par la finalisation de la précédente.
        val reprisePlusRecente = reprise.copy(debutEpochMs = 1_765_000_099_999L, departElapsedMs = reprise.departElapsedMs + 99_999L)
        val jsonPlusRecente = Sauvegarde.jsonCompact.encodeToString(RepriseSortie.serializer(), reprisePlusRecente)
        appli.reglages.sortieEnCours = jsonPlusRecente
        val succesAutre = finaliserBilanSortie(
            a = active,
            terminee = true,
            reglages = appli.reglages,
            depot = appli.depot,
            enregistrerSortie = {},
        )
        assertTrue(succesAutre.enregistree)
        assertEquals(jsonPlusRecente, appli.reglages.sortieEnCours)
        assertTrue(appli.reglages.profilVitesses.value != vitessesAvant)

        // Quand sortieEnCours correspond bien à la sortie enregistrée, il est effacé une fois l'écriture réussie.
        appli.reglages.sortieEnCours = jsonReprise
        val succes = finaliserBilanSortie(
            a = active,
            terminee = true,
            reglages = appli.reglages,
            depot = appli.depot,
            enregistrerSortie = {},
        )
        assertTrue(succes.enregistree)
        assertEquals(succes.sortie.id, succes.vueFinie.sortieId)
        assertNull(appli.reglages.sortieEnCours)
        assertFalse(seance.id in appli.reglages.seancesDecochees.value)
    }

    @Test
    fun `arret suivi immediatement de onDestroy enregistre la sortie sur scopeAppli`() {
        val service = demarrer()
        attendreEnCours()
        avancer(12)

        SortieService.arreter(appli)
        service.get().onStartCommand(shadowOf(appli).nextStartedService, 0, 2)
        service.destroy()

        val sorties = attendreJournal()
        attendreVueFinie()
        assertEquals(1, sorties.size)
        assertFalse(sorties[0].terminee)
        assertNull(appli.reglages.sortieEnCours)
        assertTrue(SortieEnDirect.vue.value is SortieEnDirect.Vue.Finie)
    }

    @Test
    fun `demarrer persiste parcoursADemarrer et le service le consomme`() {
        val parcours = ParcoursBoucle(
            depart = PointGps(48.8566, 2.3522),
            points = listOf(PointGps(48.8566, 2.3522), PointGps(48.8600, 2.3560), PointGps(48.8566, 2.3522)),
            distanceTotaleMetres = 1200,
            instructions = listOf(InstructionGps(DirectionVirage.DEPART, "Rue Test", PointGps(48.8566, 2.3522), 0.0)),
        )
        runBlocking { appli.depot.enregistrer(seance) }

        SortieService.demarrer(appli, seance.id, parcours)
        val intent = shadowOf(appli).nextStartedService
        // Une nouvelle instance de Reglages relit bien le parcours persisté avant même onStartCommand.
        assertEquals(parcours, Reglages(appli).parcoursADemarrer)

        val controller = Robolectric.buildService(SortieService::class.java, intent).create().startCommand(0, 1)
        assertNull(appli.reglages.parcoursADemarrer)
        attendreEnCours()
        val vue = SortieEnDirect.vue.value as? SortieEnDirect.Vue.EnCours
        assertTrue("Le guidage GPS doit être actif à partir du parcours persisté", vue?.guidage != null)

        SortieService.arreter(appli)
        controller.get().onStartCommand(shadowOf(appli).nextStartedService, 0, 2)
        attendreJournal()
        attendreServiceArrete(controller)

        // Un démarrage sans parcours efface un éventuel ancien parcours restant.
        appli.reglages.parcoursADemarrer = parcours
        SortieService.demarrer(appli, seance.id, parcours = null)
        assertNull(appli.reglages.parcoursADemarrer)
    }

    @Test
    fun `fin anticipee validee enregistre duree reelle progression et synchronise Sante Connect`() {
        val passerelle = FaussePasserelleSanteConnect()
        var etatPendantEnvoi: SortieEnDirect.EtatSyncFinSortie? = null
        passerelle.avantInsertion = {
            etatPendantEnvoi = (SortieEnDirect.vue.value as? SortieEnDirect.Vue.Finie)?.etatSanteConnect
        }
        appli.syncSanteConnect = SyncSanteConnect(passerelle)
        appli.reglages.changerSyncSanteConnectActive(true)
        appli.reglages.basculerSeanceProgramme(seance.id, faiteParJournal = true)
        assertTrue(seance.id in appli.reglages.seancesDecochees.value)

        val controller = demarrer()
        attendreEnCours()
        val etat = SortieEnDirect.vue.value as SortieEnDirect.Vue.EnCours
        val restantAvantDepart = (etat.etat as? fr.fractio.core.Programme.Etat.CompteARebours)?.restantMs ?: 0L
        avancer(((restantAvantDepart / 1000).toInt() + 7))

        SortieService.terminerEtValider(appli)
        controller.get().onStartCommand(shadowOf(appli).nextStartedService, 0, 2)
        val sorties = attendreJournal()
        attendreServiceArrete(controller)

        assertEquals(1, sorties.size)
        val sortie = sorties[0]
        assertTrue(sortie.terminee)
        assertTrue("duree=${sortie.dureeSecondes}", sortie.dureeSecondes in 6..8)
        assertNull(sortie.etapeAtteinte)
        assertEquals(1, sortie.stats?.etapesTerminees)
        assertEquals(4, sortie.stats?.etapesTotales)
        assertEquals(20, sortie.stats?.dureePrevueSecondes)
        assertFalse("Une sortie validée en avance doit compter pour la progression", seance.id in appli.reglages.seancesDecochees.value)
        assertNull(appli.reglages.sortieEnCours)

        assertEquals(1, passerelle.appelsInsertion)
        val exercice = passerelle.enregistrementsRecus.filterIsInstance<ExerciseSessionRecord>().single()
        assertEquals(ConvertisseurSanteConnect.idClientSortie(sortie.id), exercice.metadata.clientRecordId)
        assertEquals(
            sortie.dureeSecondes.toLong(),
            Duration.between(exercice.startTime, exercice.endTime).seconds,
        )
        assertEquals(SortieEnDirect.EtatSyncFinSortie.EnCours, etatPendantEnvoi)
        val vue = SortieEnDirect.vue.value as SortieEnDirect.Vue.Finie
        assertEquals(20, vue.dureePrevueSecondes)
        assertEquals(SortieEnDirect.EtatSyncFinSortie.Envoyee(avecDistance = false), vue.etatSanteConnect)
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
    }

    @Test
    fun `fin anticipee validee preserve la distance GPS reelle et l envoie vers Sante Connect`() = runBlocking {
        val reprise = RepriseSortie(
            seance = seance,
            departElapsedMs = SystemClock.elapsedRealtime() - 22_000L, // 10 s compte à rebours + 12 s de course
            debutEpochMs = 1_765_000_500_000L,
            parcours = ParcoursBoucle(
                depart = PointGps(48.8566, 2.3522),
                points = listOf(PointGps(48.8566, 2.3522), PointGps(48.8600, 2.3560)),
                distanceTotaleMetres = 2000,
                instructions = emptyList(),
            ),
        )
        val active = creerSortieActive(reprise, Programme(seance.miseAPlat()), guidage = null)
        // 12 s de course réaliste à 3 m/s (~10,8 km/h) = ~36 m
        var pos = PointGps(48.8566, 2.3522)
        for (sec in 0..12 step 2) {
            if (sec > 0) pos = GeometrieGps.deplacer(pos, 6.0, 45.0)
            val allure = if (sec < 5) Allure.VITE else Allure.MARCHE
            active.stats.enregistrerPoint(pos, 5f, 50.0, 10_000L + sec * 1_000L, sec.toDouble(), allure)
        }
        val distanceAttendue = active.stats.distanceParcourueMetres
        assertTrue("distance GPS attendue > 0, reçu $distanceAttendue", distanceAttendue in 30..45)

        appli.reglages.changerSyncSanteConnectActive(true)
        val passerelle = FaussePasserelleSanteConnect()
        val sync = SyncSanteConnect(passerelle)
        val res = finaliserBilanSortie(
            a = active,
            terminee = true,
            reglages = appli.reglages,
            depot = appli.depot,
            anticipee = true,
            enregistrerSortie = {},
        )
        assertTrue(res.enregistree)
        assertTrue(res.sortie.terminee)
        assertTrue("duree=${res.sortie.dureeSecondes}", res.sortie.dureeSecondes in 11..13)
        assertEquals(distanceAttendue, res.sortie.distanceMetres)
        assertEquals(SortieEnDirect.EtatSyncFinSortie.EnCours, res.vueFinie.etatSanteConnect)

        val resultatSync = synchroniserSanteConnectAutomatique(
            finalisation = res,
            terminee = true,
            reglages = appli.reglages,
            syncSanteConnect = sync,
            scope = this,
        )
        assertEquals(ResultatSyncSanteConnect.Envoye(avecDistance = true), resultatSync)
        val recDistance = passerelle.enregistrementsRecus.filterIsInstance<DistanceRecord>().single()
        assertEquals(distanceAttendue.toDouble(), recDistance.distance.inMeters, 0.01)
    }

    @Test
    fun `fin anticipee validee avec erreur Sante Connect garde la sortie et affiche echec discret`() {
        val passerelle = FaussePasserelleSanteConnect(statut = StatutSdkSanteConnect.DISPONIBLE, permissions = emptySet())
        appli.syncSanteConnect = SyncSanteConnect(passerelle)
        appli.reglages.changerSyncSanteConnectActive(true)

        val controller = demarrer()
        attendreEnCours()
        val etat = SortieEnDirect.vue.value as SortieEnDirect.Vue.EnCours
        val restantAvantDepart = (etat.etat as? fr.fractio.core.Programme.Etat.CompteARebours)?.restantMs ?: 0L
        avancer(((restantAvantDepart / 1000).toInt() + 7))

        SortieService.terminerEtValider(appli)
        controller.get().onStartCommand(shadowOf(appli).nextStartedService, 0, 2)
        val sorties = attendreJournal()
        attendreServiceArrete(controller)

        assertEquals(1, sorties.size)
        assertTrue(sorties[0].terminee)
        val vue = SortieEnDirect.vue.value as SortieEnDirect.Vue.Finie
        assertEquals(
            SortieEnDirect.EtatSyncFinSortie.Echec(ResultatSyncSanteConnect.PermissionManquante),
            vue.etatSanteConnect,
        )
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
    }

    @Test
    fun `terminerEtValider pendant le compte a rebours bascule en arret sans validation`() {
        val passerelle = FaussePasserelleSanteConnect()
        appli.syncSanteConnect = SyncSanteConnect(passerelle)
        appli.reglages.changerSyncSanteConnectActive(true)

        val controller = demarrer()
        attendreEnCours()
        val etat = SortieEnDirect.vue.value as SortieEnDirect.Vue.EnCours
        assertTrue(etat.etat is fr.fractio.core.Programme.Etat.CompteARebours)

        SortieService.terminerEtValider(appli)
        controller.get().onStartCommand(shadowOf(appli).nextStartedService, 0, 2)
        val sorties = attendreJournal()
        attendreServiceArrete(controller)

        assertEquals(1, sorties.size)
        assertFalse(sorties[0].terminee)
        assertEquals("Avant le départ", sorties[0].etapeAtteinte)
        assertEquals(0, passerelle.appelsInsertion)
        val vue = SortieEnDirect.vue.value as SortieEnDirect.Vue.Finie
        assertEquals(SortieEnDirect.EtatSyncFinSortie.NonApplicable, vue.etatSanteConnect)
    }
}

/** Cas limites de fin de sortie anticipée et de synchro Santé Connect en cas de destruction du service. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SortieServiceFinEtSyncTest : BaseSortieServiceTest() {

    @Test
    fun `fin anticipee validee suivie immediatement de onDestroy termine la sync Sante Connect`() {
        val passerelle = FaussePasserelleSanteConnect()
        appli.syncSanteConnect = SyncSanteConnect(passerelle)
        appli.reglages.changerSyncSanteConnectActive(true)

        val controller = demarrer()
        attendreEnCours()
        val etat = SortieEnDirect.vue.value as SortieEnDirect.Vue.EnCours
        val restantAvantDepart = (etat.etat as? Programme.Etat.CompteARebours)?.restantMs ?: 0L
        avancer(((restantAvantDepart / 1000).toInt() + 7))

        SortieService.terminerEtValider(appli)
        controller.get().onStartCommand(shadowOf(appli).nextStartedService, 0, 2)
        controller.destroy()

        val sorties = attendreJournal()
        val vue = attendreSyncFinSortieResolue()
        assertEquals(1, sorties.size)
        assertTrue(sorties[0].terminee)
        assertEquals(20, vue.dureePrevueSecondes)
        assertEquals(1, passerelle.appelsInsertion)
        assertEquals(SortieEnDirect.EtatSyncFinSortie.Envoyee(avecDistance = false), vue.etatSanteConnect)
    }

    @Test
    fun `fin normale avec sync active suivie de onDestroy pendant l envoi ne fige pas l ecran`() {
        val envoiDemarre = CountDownLatch(1)
        val autoriserFinEnvoi = CountDownLatch(1)
        val passerelle = FaussePasserelleSanteConnect(
            avantInsertion = {
                envoiDemarre.countDown()
                autoriserFinEnvoi.await(5, TimeUnit.SECONDS)
            },
        )
        appli.syncSanteConnect = SyncSanteConnect(passerelle)
        appli.reglages.changerSyncSanteConnectActive(true)

        val controller = demarrer()
        attendreEnCours()
        avancer(40)
        assertTrue("L'envoi Santé Connect aurait dû démarrer", envoiDemarre.await(5, TimeUnit.SECONDS))
        assertEquals(
            SortieEnDirect.EtatSyncFinSortie.EnCours,
            (SortieEnDirect.vue.value as? SortieEnDirect.Vue.Finie)?.etatSanteConnect,
        )

        // Destruction du service en plein envoi : la synchro sur scopeAppli doit aller au bout.
        controller.destroy()
        autoriserFinEnvoi.countDown()

        val sorties = attendreJournal()
        val vue = attendreSyncFinSortieResolue()
        assertEquals(1, sorties.size)
        assertTrue(sorties[0].terminee)
        assertEquals(20, sorties[0].dureeSecondes)
        assertNull(vue.dureePrevueSecondes)
        assertEquals(1, passerelle.appelsInsertion)
        assertEquals(SortieEnDirect.EtatSyncFinSortie.Envoyee(avecDistance = false), vue.etatSanteConnect)
    }

    @Test
    fun `desactivation de sync Sante Connect entre sauvegarde et synchro evite un faux echec`() = runBlocking {
        val passerelle = FaussePasserelleSanteConnect()
        val sync = SyncSanteConnect(passerelle)
        appli.reglages.changerSyncSanteConnectActive(true)
        val reprise = RepriseSortie(
            seance = seance,
            departElapsedMs = SystemClock.elapsedRealtime() - 18_000L,
            debutEpochMs = 1_765_000_700_000L,
            parcours = null,
        )
        val active = creerSortieActive(reprise, Programme(seance.miseAPlat()), guidage = null)
        val res = finaliserBilanSortie(
            a = active,
            terminee = true,
            reglages = appli.reglages,
            depot = appli.depot,
            anticipee = true,
            enregistrerSortie = {},
        )
        assertEquals(SortieEnDirect.EtatSyncFinSortie.EnCours, res.vueFinie.etatSanteConnect)
        SortieEnDirect.publier(res.vueFinie)

        // L'utilisateur désactive la synchro juste après la sauvegarde et avant le lancement de l'envoi.
        appli.reglages.changerSyncSanteConnectActive(false)
        executerSyncSanteConnectFinSortie(
            finalisation = res,
            terminee = true,
            reglages = appli.reglages,
            syncSanteConnect = sync,
            scope = this,
        )

        assertEquals(0, passerelle.appelsStatut)
        assertEquals(0, passerelle.appelsInsertion)
        val vue = SortieEnDirect.vue.value as SortieEnDirect.Vue.Finie
        assertEquals(SortieEnDirect.EtatSyncFinSortie.NonApplicable, vue.etatSanteConnect)
    }

    @Test
    fun `terminerEtValider dans la premiere seconde apres le depart bascule en arret sans validation`() {
        val passerelle = FaussePasserelleSanteConnect()
        appli.syncSanteConnect = SyncSanteConnect(passerelle)
        appli.reglages.changerSyncSanteConnectActive(true)

        val controller = demarrer()
        attendreEnCours()
        val etatEnCours = avancerJusquaPremiereSecondeApresDepart()
        assertTrue("ecouleSeanceMs=${etatEnCours.ecouleSeanceMs}", etatEnCours.ecouleSeanceMs < 1_000L)

        SortieService.terminerEtValider(appli)
        controller.get().onStartCommand(shadowOf(appli).nextStartedService, 0, 2)
        val sorties = attendreJournal()
        attendreServiceArrete(controller)

        assertEquals(1, sorties.size)
        assertFalse(sorties[0].terminee)
        assertEquals(0, sorties[0].dureeSecondes)
        assertEquals("Corps · étape 1 sur 4 · Vite 1 / 2", sorties[0].etapeAtteinte)
        assertEquals(0, passerelle.appelsInsertion)
        val vue = SortieEnDirect.vue.value as SortieEnDirect.Vue.Finie
        assertEquals(SortieEnDirect.EtatSyncFinSortie.NonApplicable, vue.etatSanteConnect)
        assertNull(vue.dureePrevueSecondes)
    }
}
