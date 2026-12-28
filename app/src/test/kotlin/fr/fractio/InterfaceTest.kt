package fr.fractio

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Parcours d'interface : créer une séance, y ajouter un bloc, revenir à la liste. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class InterfaceTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun attendreTexte(texte: String, sousChaine: Boolean = false) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(texte, substring = sousChaine, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun fermerDialoguesDemarrage() {
        attendreTexte("Plus tard")
        repeat(20) {
            val dialogues = compose.onAllNodesWithText("Plus tard", useUnmergedTree = true).fetchSemanticsNodes()
            if (dialogues.isNotEmpty()) compose.onAllNodesWithText("Plus tard", useUnmergedTree = true)[0].performClick()
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
        }
    }

    @Test
    fun `creer une seance avec un bloc`() {
        // Premier lancement : proposition d'exclusion de la batterie, puis (dans le simulateur,
        // sans voix française) l'avertissement sur la voix. On les ferme tous les deux.
        fermerDialoguesDemarrage()

        attendreTexte("Aucune séance", sousChaine = true)
        compose.onNodeWithText("Nouvelle séance", useUnmergedTree = true).performClick()

        attendreTexte("Nom de la séance")
        // Séance neuve : 10 min de footing (8 km/h) + 5 min de marche (5 km/h) = 15:00 et ~1,8 km.
        attendreTexte("15:00")
        attendreTexte("~1,8 km")

        // « + Bloc » de la partie Corps (le 2e des trois boutons Bloc)
        val boutonBloc = compose.onAllNodesWithText("Bloc", useUnmergedTree = true)[1]
        boutonBloc.performScrollTo()
        boutonBloc.performClick()
        attendreTexte("6 ×")
        attendreTexte("27:00")
        attendreTexte("~3,4 km")
        compose.onNodeWithText("27:00", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("~3,4 km", useUnmergedTree = true).assertIsDisplayed()

        compose.onNodeWithContentDescriptionRetour()
        attendreTexte("27 min · 14 étapes")
    }

    @Test
    fun `parcourir les programmes et copier un circuit`() {
        fermerDialoguesDemarrage()

        attendreTexte("Programmes")
        compose.onNodeWithText("Programmes", useUnmergedTree = true).performClick()

        // Vue Plans : faire défiler jusqu'à « Premiers pas : 0 → 15 min » et l'ouvrir
        val listePlans = compose.onAllNodes(hasScrollAction())[0]
        listePlans.performScrollToNode(hasText("Premiers pas : 0 → 15 min"))
        compose.onNodeWithText("Premiers pas : 0 → 15 min", useUnmergedTree = true).performClick()
        attendreTexte("Semaine 1 · Apprivoiser la foulée")
        attendreTexte("0 / 12 séances terminées")

        // Retour à la liste, bascule sur Circuits, déplier et copier un circuit
        compose.onNodeWithContentDescriptionRetour()
        attendreTexte("Circuits (", sousChaine = true)
        compose.onNodeWithText("Circuits (", substring = true, useUnmergedTree = true).performClick()

        // Faire défiler la liste verticale jusqu'au circuit puis jusqu'au bouton de copie
        val liste = compose.onAllNodes(hasScrollAction())[0]
        liste.performScrollToNode(hasText("Circuit Découverte 30/90"))
        compose.onNodeWithText("Circuit Découverte 30/90", useUnmergedTree = true).performClick()
        attendreTexte("Copier dans mes séances")
        liste.performScrollToNode(hasText("Copier dans mes séances"))
        compose.onNodeWithText("Copier dans mes séances", useUnmergedTree = true).performClick()

        // L'éditeur s'ouvre sur la copie, puis retour sur « Séances » où elle apparaît
        attendreTexte("Nom de la séance")
        attendreTexte("22:00")
        compose.onNodeWithContentDescriptionRetour()
        attendreTexte("Circuit Découverte 30/90")
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onNodeWithContentDescriptionRetour() {
        onNode(androidx.compose.ui.test.hasContentDescription("Retour")).performClick()
    }
}
