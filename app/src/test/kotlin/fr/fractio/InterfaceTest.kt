package fr.fractio

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Parcours d'interface : créer une séance, y ajouter un bloc, revenir à la liste. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class InterfaceTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun attendreTexte(texte: String, sousChaine: Boolean = false) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(texte, substring = sousChaine, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `creer une seance avec un bloc`() {
        // Premier lancement : proposition d'exclusion de la batterie, puis (dans le simulateur,
        // sans voix française) l'avertissement sur la voix. On les ferme tous les deux.
        attendreTexte("Plus tard")
        repeat(20) {
            val dialogues = compose.onAllNodesWithText("Plus tard", useUnmergedTree = true).fetchSemanticsNodes()
            if (dialogues.isNotEmpty()) compose.onAllNodesWithText("Plus tard", useUnmergedTree = true)[0].performClick()
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
        }

        attendreTexte("Aucune séance", sousChaine = true)
        compose.onNodeWithText("Nouvelle séance", useUnmergedTree = true).performClick()

        attendreTexte("Nom de la séance")
        // Séance neuve : 10 min de footing + 5 min de marche.
        attendreTexte("15:00")

        // « + Bloc » de la partie Corps (le 2e des trois boutons Bloc)
        val boutonBloc = compose.onAllNodesWithText("Bloc", useUnmergedTree = true)[1]
        boutonBloc.performScrollTo()
        boutonBloc.performClick()
        attendreTexte("6 ×")
        attendreTexte("27:00")
        compose.onNodeWithText("27:00", useUnmergedTree = true).assertIsDisplayed()

        compose.onNodeWithContentDescriptionRetour()
        attendreTexte("27 min · 14 étapes")
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onNodeWithContentDescriptionRetour() {
        onNode(androidx.compose.ui.test.hasContentDescription("Retour")).performClick()
    }
}
