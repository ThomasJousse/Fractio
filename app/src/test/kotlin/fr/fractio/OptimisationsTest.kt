package fr.fractio

import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.Catalogue
import fr.fractio.core.Etape
import fr.fractio.core.Seance
import fr.fractio.maj.MiseAJour
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.sortie.SortieService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Tests de non-régression pour le catalogue, la sauvegarde, les mises à jour et la reprise du service. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class OptimisationsTest {

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()

    @Test
    fun `depot resout le catalogue et copie avec nom unique`() = runBlocking {
        val seanceCat = appli.depot.seance("cat-circuit-decouverte-30-90")
        assertNotNull(seanceCat)
        assertEquals("Circuit Découverte 30/90", seanceCat!!.nom)

        val copie1 = appli.depot.copierDepuisCatalogue(seanceCat)
        val copie2 = appli.depot.copierDepuisCatalogue(seanceCat)
        assertNotEquals(seanceCat.id, copie1.id)
        assertNotEquals(copie1.id, copie2.id)
        assertEquals("Circuit Découverte 30/90", copie1.nom)
        assertEquals("Circuit Découverte 30/90 (2)", copie2.nom)
    }

    @Test
    fun `coches de programme et export import conservent la progression`() = runBlocking {
        val id1 = "cat-plan-premiers-pas-s1-1"
        val id2 = "cat-plan-premiers-pas-s1-2"

        appli.reglages.basculerSeanceProgramme(id1, faiteParJournal = false)
        assertTrue(id1 in appli.reglages.seancesCochees.value)

        // Une séance déjà au journal qu'on décoche passe dans seancesDecochees
        appli.reglages.basculerSeanceProgramme(id2, faiteParJournal = true)
        assertTrue(id2 in appli.reglages.seancesDecochees.value)

        // Export puis réinitialisation puis import
        val json = appli.depot.exporter(appli.reglages)
        appli.reglages.appliquerProgressionProgramme(emptySet(), emptySet())
        assertTrue(appli.reglages.seancesCochees.value.isEmpty())

        appli.depot.importer(json, appli.reglages)
        assertTrue(id1 in appli.reglages.seancesCochees.value)
        assertTrue(id2 in appli.reglages.seancesDecochees.value)

        // Refaire la séance réinitialise sa décoche
        appli.reglages.reinitialiserDecoche(id2)
        assertFalse(id2 in appli.reglages.seancesDecochees.value)
    }

    @Test
    fun `reprise apres la fin enregistre la sortie sans boucler`() {
        val seance = Seance(nom = "Reprise finie", corps = listOf(Etape(dureeSecondes = 10, allure = Allure.FOOTING)))
        // finMs = (10 + 10) * 1000 = 20 000 ms ; on simule une reprise 5 s après la fin (25 000 ms).
        val maintenant = SystemClock.elapsedRealtime()
        val departPasse = maintenant - 25_000L
        val repriseJson = """{"seance":${fr.fractio.core.Sauvegarde.jsonCompact.encodeToString(Seance.serializer(), seance)},"departElapsedMs":$departPasse,"debutEpochMs":1765000000000}"""
        appli.reglages.sortieEnCours = repriseJson

        val service = Robolectric.buildService(SortieService::class.java, Intent(appli, SortieService::class.java))
            .create()
            .startCommand(0, 1)
        assertNotNull(service.get())

        repeat(40) {
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        }

        val sorties = runBlocking { appli.depot.journal.first() }
        assertTrue("La sortie reprise après fin doit être enregistrée", sorties.any { it.nomSeance == "Reprise finie" && it.terminee })
        assertNull(appli.reglages.sortieEnCours)
        assertTrue(SortieEnDirect.vue.value is SortieEnDirect.Vue.Finie)
        SortieEnDirect.acquitter()
    }

    @Test
    fun `parsing release github et comparaison de version`() {
        val json = """
            {
              "tag_name": "v14",
              "name": "Fractio 1.0.14",
              "assets": [
                {"name": "notes.txt", "url": "https://api.github.com/a/1", "size": 12},
                {"name": "fractio-1.0.14.apk", "url": "https://api.github.com/a/2", "size": 3456789}
              ]
            }
        """.trimIndent()
        val v = MiseAJour.parserRelease(json)
        assertEquals(14, v.code)
        assertEquals("Fractio 1.0.14", v.nom)
        assertEquals("https://api.github.com/a/2", v.urlApk)
        assertEquals(3_456_789L, v.taille)
        assertTrue(MiseAJour.estPlusRecente(v, codeCourant = 13))
        assertFalse(MiseAJour.estPlusRecente(v, codeCourant = 14))

        // Vérifie que le catalogue a bien une séance correspondante pour le smoke test
        assertNotNull(Catalogue.planParId("cat-plan-objectif-30"))
    }

    @Test
    fun `preference de theme persiste dans reglages`() {
        assertEquals(fr.fractio.donnees.ModeTheme.SYSTEME, appli.reglages.modeTheme.value)
        appli.reglages.changerModeTheme(fr.fractio.donnees.ModeTheme.SOMBRE)
        assertEquals(fr.fractio.donnees.ModeTheme.SOMBRE, appli.reglages.modeTheme.value)
        appli.reglages.changerModeTheme(fr.fractio.donnees.ModeTheme.CLAIR)
        assertEquals(fr.fractio.donnees.ModeTheme.CLAIR, appli.reglages.modeTheme.value)
        appli.reglages.changerModeTheme(fr.fractio.donnees.ModeTheme.SYSTEME)
    }
}
