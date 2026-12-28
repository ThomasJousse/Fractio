package fr.fractio

import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.Bloc
import fr.fractio.core.Etape
import fr.fractio.core.Seance
import fr.fractio.core.Sortie
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.sortie.SortieService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
}
