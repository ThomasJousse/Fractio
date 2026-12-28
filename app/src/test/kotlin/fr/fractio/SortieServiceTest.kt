package fr.fractio

import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.health.connect.client.records.Record
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.Bloc
import fr.fractio.core.Etape
import fr.fractio.core.Seance
import fr.fractio.core.Sortie
import fr.fractio.sante.ConvertisseurSanteConnect
import fr.fractio.sante.PasserelleSanteConnect
import fr.fractio.sante.StatutSdkSanteConnect
import fr.fractio.sante.SyncSanteConnect
import fr.fractio.sortie.ResultatFinalisationSortie
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.sortie.SortieService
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

/** Joue une vraie séance dans le service, horloge simulée, jusqu'au journal. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SortieServiceTest {

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()

    // 2 × (5 s Vite / 5 s Marche) = 20 s
    private val seance = Seance(
        nom = "Test salon",
        corps = listOf(
            Bloc(
                repetitions = 2,
                etapes = listOf(Etape(dureeSecondes = 5, allure = Allure.VITE), Etape(dureeSecondes = 5, allure = Allure.MARCHE)),
            ),
        ),
    )

    /** Fait avancer l'horloge du téléphone, en laissant travailler la base de données. */
    private fun avancer(secondes: Int) {
        repeat(secondes * 4) {
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            // La voix « répond » qu'elle est prête dès qu'elle est créée.
            ShadowTextToSpeech.getLastTextToSpeechInstance()?.let { tts ->
                shadowOf(tts).onInitListener?.onInit(TextToSpeech.SUCCESS)
            }
        }
    }

    private fun demarrer(): ServiceController<SortieService> {
        runBlocking { appli.depot.enregistrer(seance) }
        SortieService.demarrer(appli, seance.id)
        val intent = shadowOf(appli).nextStartedService
        return Robolectric.buildService(SortieService::class.java, intent).create().startCommand(0, 1)
    }

    private fun journal(): List<Sortie> = runBlocking { appli.depot.journal.first() }

    private fun attendreJournal(): List<Sortie> {
        repeat(200) {
            val j = journal()
            if (j.isNotEmpty()) return j
            avancer(1)
        }
        return journal()
    }

    private fun attendreEnCours() {
        repeat(40) {
            if (SortieEnDirect.vue.value is SortieEnDirect.Vue.EnCours) return
            avancer(1)
        }
    }

    @Test
    fun `sortie complete notee terminee`() {
        demarrer()
        attendreEnCours()
        val vue = SortieEnDirect.vue.value
        assertTrue("vue = $vue", vue is SortieEnDirect.Vue.EnCours)
        avancer(40)

        val sorties = attendreJournal()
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
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertEquals(1, sorties.size)
        assertFalse(sorties[0].terminee)
        assertEquals("Corps · étape 2 sur 4 · Marche 1 / 2", sorties[0].etapeAtteinte)
        assertTrue(sorties[0].dureeSecondes in 6..8)
        assertTrue(SortieEnDirect.vue.value is SortieEnDirect.Vue.Finie)
        SortieEnDirect.acquitter()
    }

    private lateinit var syncOriginale: SyncSanteConnect

    private class FaussePasserelleSanteConnect(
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
        SortieEnDirect.acquitter()
    }

    private fun attendreServiceArrete(controller: ServiceController<SortieService>) {
        repeat(80) {
            if (shadowOf(controller.get()).isStoppedBySelf) return
            avancer(1)
        }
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
}
