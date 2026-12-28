package fr.fractio

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Sortie
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.ui.EcranJournal
import fr.fractio.ui.EcranSortie
import fr.fractio.ui.ThemeFractio
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Tests d'intégration du ressenti (RPE 1–5) et de la note courte en fin de sortie et dans le journal. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class RessentiSortieTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()

    private fun attendre(condition: () -> Boolean) {
        compose.waitUntil(5_000) { condition() }
    }

    private fun attendreSortie(id: String, condition: (Sortie) -> Boolean): Sortie {
        val limiteNs = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < limiteNs) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            val trouvee = runBlocking { appli.depot.journal.first() }.firstOrNull { it.id == id }
            if (trouvee != null && condition(trouvee)) return trouvee
            Thread.sleep(20)
        }
        return runBlocking { appli.depot.journal.first() }.first { it.id == id }
    }

    @Test
    fun `depot normalise et efface ressenti et note`() {
        val sortie = Sortie(
            id = "s-rpe-depot",
            debutEpochMs = 1_767_000_000_000L,
            nomSeance = "Footing",
            terminee = true,
            dureeSecondes = 1800,
        )
        runBlocking {
            appli.depot.ajouterSortie(sortie)
            appli.depot.mettreAJourRessenti(sortie.id, 5, "  Séance \n exigeante  ")
        }
        val enregistree = attendreSortie(sortie.id) { it.ressenti == 5 && it.note == "Séance exigeante" }
        assertEquals(5, enregistree.ressenti)
        assertEquals("Séance exigeante", enregistree.note)

        runBlocking { appli.depot.mettreAJourRessenti(sortie.id, 99, "   ") }
        val effacee = attendreSortie(sortie.id) { it.ressenti == null && it.note == null }
        assertNull(effacee.ressenti)
        assertNull(effacee.note)
    }

    @Test
    fun `fin de sortie enregistre rpe et note avant fermeture`() {
        val sortie = Sortie(
            id = "s-rpe-fin",
            debutEpochMs = 1_767_000_100_000L,
            nomSeance = "Fractionné 6 × 1 min",
            terminee = true,
            dureeSecondes = 1500,
        )
        runBlocking { appli.depot.ajouterSortie(sortie) }
        var fermee = false
        val vue = SortieEnDirect.Vue.Finie(
            nomSeance = sortie.nomSeance,
            terminee = true,
            dureeSecondes = sortie.dureeSecondes,
            etapeAtteinte = null,
            distanceMetres = 4200,
            sortieId = sortie.id,
        )

        compose.setContent { ThemeFractio { EcranSortie(vue = vue, onFermer = { fermee = true }) } }
        compose.waitForIdle()

        compose.onNode(hasContentDescription("RPE 4 sur 5, Difficile")).performScrollTo().performClick()
        compose.onNodeWithText("Note courte (optionnel)").performScrollTo().performTextReplacement("Vent de face")
        compose.onNodeWithText("Enregistrer et fermer").performScrollTo().performClick()

        attendre { fermee }
        val maj = attendreSortie(sortie.id) { it.ressenti == 4 && it.note == "Vent de face" }
        assertEquals(4, maj.ressenti)
        assertEquals("Vent de face", maj.note)
        assertTrue(fermee)
    }

    @Test
    fun `journal affiche et permet de modifier le ressenti`() {
        val sortie = Sortie(
            id = "s-rpe-journal",
            debutEpochMs = 1_767_000_200_000L,
            nomSeance = "Sortie calme",
            terminee = true,
            dureeSecondes = 1800,
            ressenti = 4,
            note = "Jambes lourdes",
        )
        runBlocking { appli.depot.ajouterSortie(sortie) }

        compose.setContent { ThemeFractio { EcranJournal() } }
        attendre {
            compose.onAllNodesWithText("RPE 4/5", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Sortie calme", useUnmergedTree = true).performClick()
        attendre {
            compose.onAllNodesWithText("Modifier", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Modifier", useUnmergedTree = true).performScrollTo().performClick()
        attendre {
            compose.onAllNodesWithText("Enregistrer", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasContentDescription("RPE 2 sur 5, Facile")).performClick()
        compose.onNodeWithText("Note courte (optionnel)").performTextReplacement("Finalement très agréable")
        compose.onNodeWithText("Enregistrer").performClick()
        compose.waitForIdle()

        val maj = attendreSortie(sortie.id) { it.ressenti == 2 && it.note == "Finalement très agréable" }
        assertEquals(2, maj.ressenti)
        assertEquals("Finalement très agréable", maj.note)
    }
}
