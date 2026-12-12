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
            compose.onAllNodesWithText(texte, substring = sousChaine).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `creer une seance avec un bloc`() {
        // Premier lancement : proposition d'exclusion de la batterie.
        attendreTexte("Plus tard")
        compose.onNodeWithText("Plus tard").performClick()

        attendreTexte("Aucune séance", sousChaine = true)
        compose.onNodeWithText("Nouvelle séance").performClick()

        attendreTexte("Nom de la séance")
        // Séance neuve : 10 min de footing + 5 min de marche.
        attendreTexte("15:00")

        // « + Bloc » de la partie Corps (le 2e des trois boutons Bloc)
        val boutonBloc = compose.onAllNodesWithText("Bloc")[1]
        boutonBloc.performScrollTo()
        boutonBloc.performClick()
        attendreTexte("6 ×")
        attendreTexte("27:00")
        compose.onNodeWithText("27:00").assertIsDisplayed()

        compose.onNodeWithContentDescriptionRetour()
        attendreTexte("27 min · 14 étapes")
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onNodeWithContentDescriptionRetour() {
        onNode(androidx.compose.ui.test.hasContentDescription("Retour")).performClick()
    }
}
