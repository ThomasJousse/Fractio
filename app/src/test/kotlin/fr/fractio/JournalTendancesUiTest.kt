package fr.fractio

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.Sortie
import fr.fractio.core.StatAllure
import fr.fractio.core.StatsSortie
import fr.fractio.ui.EcranJournal
import fr.fractio.ui.ThemeFractio
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Tests d'interface des graphiques de tendance et filtres rapides dans le Journal. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class JournalTendancesUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()

    private fun attendreTexte(texte: String, sousChaine: Boolean = false) {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(texte, substring = sousChaine, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `filtres rapides et bascule volume vers allures fonctionnent`() {
        val maintenant = System.currentTimeMillis()
        val jour = 86_400_000L
        runBlocking {
            appli.depot.ajouterSortie(
                Sortie(
                    id = "j-gps-terminee",
                    debutEpochMs = maintenant - jour,
                    nomSeance = "Footing GPS",
                    terminee = true,
                    dureeSecondes = 1800,
                    distanceMetres = 4500,
                    stats = StatsSortie(
                        dureePrevueSecondes = 1800,
                        etapesTerminees = 3,
                        etapesTotales = 3,
                        parAllure = listOf(StatAllure(Allure.FOOTING, 1800, 4500, 9.0)),
                    ),
                ),
            )
            appli.depot.ajouterSortie(
                Sortie(
                    id = "j-arretee-sans-gps",
                    debutEpochMs = maintenant - 4 * jour,
                    nomSeance = "Séance courte arrêtée",
                    terminee = false,
                    etapeAtteinte = "Corps · étape 2 sur 5",
                    dureeSecondes = 600,
                    distanceMetres = null,
                    stats = StatsSortie(
                        dureePrevueSecondes = 1200,
                        etapesTerminees = 2,
                        etapesTotales = 5,
                    ),
                ),
            )
        }

        compose.setContent { ThemeFractio { EcranJournal() } }
        attendreTexte("Toutes (2)")
        attendreTexte("Volume 10 j")
        compose.onNodeWithText("Footing GPS", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Séance courte arrêtée", useUnmergedTree = true).assertIsDisplayed()

        // Filtre « Terminées » : masque la sortie arrêtée
        compose.onNodeWithText("Terminées (1)", useUnmergedTree = true).performClick()
        attendreTexte("1 / 2 sorties", sousChaine = true)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Séance courte arrêtée", useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Footing GPS", useUnmergedTree = true).assertIsDisplayed()

        // Filtre « Avec GPS »
        compose.onNodeWithText("Avec GPS (1)", useUnmergedTree = true).performClick()
        attendreTexte("Footing GPS")

        // Retour sur « Toutes »
        compose.onNodeWithText("Toutes (2)", useUnmergedTree = true).performClick()
        attendreTexte("Séance courte arrêtée")

        // Bascule vers l'onglet « Allures »
        compose.onNodeWithText("Allures", useUnmergedTree = true).performClick()
        attendreTexte("Profil calibré actuel (1 mesure)", sousChaine = true)

        // Replier et déplier la carte Tendances
        compose.onNodeWithContentDescription("Replier les tendances").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Allures", useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithContentDescription("Afficher les tendances").assertIsDisplayed()
        compose.onNodeWithContentDescription("Afficher les tendances").performClick()
        attendreTexte("Allures")
    }

    @Test
    fun `onglet allures trace la courbe des 2 mesures gps et selectionne une autre allure`() {
        val maintenant = System.currentTimeMillis()
        val jour = 86_400_000L
        runBlocking {
            appli.depot.ajouterSortie(
                Sortie(
                    id = "j-courbe-1",
                    debutEpochMs = maintenant - 8 * jour,
                    nomSeance = "Footing 1",
                    terminee = true,
                    dureeSecondes = 1800,
                    distanceMetres = 4200,
                    stats = StatsSortie(
                        dureePrevueSecondes = 1800,
                        etapesTerminees = 2,
                        etapesTotales = 2,
                        parAllure = listOf(
                            StatAllure(Allure.FOOTING, 1200, 3000, 9.0),
                            StatAllure(Allure.MARCHE, 600, 800, 4.8),
                        ),
                    ),
                ),
            )
            appli.depot.ajouterSortie(
                Sortie(
                    id = "j-courbe-2",
                    debutEpochMs = maintenant - 2 * jour,
                    nomSeance = "Footing 2",
                    terminee = true,
                    dureeSecondes = 1800,
                    distanceMetres = 4600,
                    stats = StatsSortie(
                        dureePrevueSecondes = 1800,
                        etapesTerminees = 2,
                        etapesTotales = 2,
                        parAllure = listOf(
                            StatAllure(Allure.FOOTING, 1200, 3400, 10.2),
                            StatAllure(Allure.MARCHE, 600, 850, 5.1),
                        ),
                    ),
                ),
            )
        }

        compose.setContent { ThemeFractio { EcranJournal() } }
        attendreTexte("Allures")
        compose.onNodeWithText("Allures", useUnmergedTree = true).performClick()
        attendreTexte("Profil calibré actuel (2 mesures)", sousChaine = true)
        compose.onNodeWithContentDescription("Évolution de l'allure Footing sur 2 sorties.").assertIsDisplayed()

        compose.onNodeWithText("Marche", useUnmergedTree = true).performClick()
        compose.onNodeWithContentDescription("Évolution de l'allure Marche sur 2 sorties.").assertIsDisplayed()
    }

    @Test
    fun `filtre sans resultat affiche etat vide et bouton voir toutes`() {
        val maintenant = System.currentTimeMillis()
        runBlocking {
            appli.depot.ajouterSortie(
                Sortie(
                    id = "j-seule-arretee",
                    debutEpochMs = maintenant - 86_400_000L,
                    nomSeance = "Essai sans GPS",
                    terminee = false,
                    etapeAtteinte = "Corps · étape 1 sur 4",
                    dureeSecondes = 420,
                ),
            )
        }

        compose.setContent { ThemeFractio { EcranJournal() } }
        attendreTexte("Avec GPS (0)")
        compose.onNodeWithText("Avec GPS (0)", useUnmergedTree = true).performClick()
        attendreTexte("Aucune sortie avec suivi GPS pour l'instant.")
        compose.onNodeWithText("Voir toutes les sorties", useUnmergedTree = true).performClick()
        attendreTexte("Essai sans GPS")
    }
}
