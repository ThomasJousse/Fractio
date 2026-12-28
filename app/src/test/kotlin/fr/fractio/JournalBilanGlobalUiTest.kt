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
import fr.fractio.core.Sortie
import fr.fractio.core.StatsSortie
import fr.fractio.ui.EcranJournal
import fr.fractio.ui.ThemeFractio
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

/** Tests d'interface du tableau de bord global et de ses filtres de période dans le Journal. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class JournalBilanGlobalUiTest {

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
    fun `tableau de bord affiche les indicateurs complets et filtre par periode`() {
        val zone = ZoneId.systemDefault()
        val aujourdhui = Instant.now().atZone(zone).toLocalDate()
        val recienteMs = aujourdhui.minusDays(2).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val ancienneMs = aujourdhui.minusYears(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

        runBlocking {
            appli.depot.ajouterSortie(
                Sortie(
                    id = "bilan-recente",
                    debutEpochMs = recienteMs,
                    nomSeance = "Sortie récente",
                    terminee = true,
                    dureeSecondes = 1800,
                    distanceMetres = 5000,
                    stats = StatsSortie(
                        dureePrevueSecondes = 1800,
                        etapesTerminees = 3,
                        etapesTotales = 3,
                        denivelePositifMetres = 45,
                    ),
                ),
            )
            appli.depot.ajouterSortie(
                Sortie(
                    id = "bilan-ancienne",
                    debutEpochMs = ancienneMs,
                    nomSeance = "Sortie an dernier",
                    terminee = true,
                    dureeSecondes = 3600,
                    distanceMetres = 10_000,
                    stats = StatsSortie(
                        dureePrevueSecondes = 3600,
                        etapesTerminees = 4,
                        etapesTotales = 4,
                        denivelePositifMetres = 110,
                    ),
                ),
            )
        }

        compose.setContent { ThemeFractio { EcranJournal() } }
        attendreTexte("Tableau de bord global")
        attendreTexte("15,0 km")
        attendreTexte("1 h 30")
        attendreTexte("6:00 /km")

        // Déplier les détails complets
        compose.onNodeWithContentDescription("Afficher tous les indicateurs du bilan").performClick()
        attendreTexte("Distance totale")
        attendreTexte("10,0 km/h · GPS")
        attendreTexte("Distance moyenne")
        attendreTexte("7,5 km")
        attendreTexte("+155 m")
        attendreTexte("Record distance")
        attendreTexte("Record durée")
        attendreTexte("Sortie an dernier", sousChaine = true)

        // Filtrer sur « 30 jours »
        compose.onNodeWithText("30 jours", useUnmergedTree = true).performClick()
        attendreTexte("5,0 km")
        attendreTexte("30 min")
        attendreTexte("+45 m")
        attendreTexte("Sortie récente", sousChaine = true)

        // Filtrer sur « Cette année »
        compose.onNodeWithText("Cette année", useUnmergedTree = true).performClick()
        attendreTexte("5,0 km")
        attendreTexte("+45 m")

        // Retour sur « Tout » puis repli
        compose.onNodeWithText("Tout", useUnmergedTree = true).performClick()
        attendreTexte("15,0 km")
        compose.onNodeWithContentDescription("Réduire le bilan global").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Record distance", useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Tableau de bord global", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `etat sans gps et periode vide affichent des messages clairs`() {
        val zone = ZoneId.systemDefault()
        val aujourdhui = Instant.now().atZone(zone).toLocalDate()
        val ancienneSansGpsMs = aujourdhui.minusYears(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

        runBlocking {
            appli.depot.ajouterSortie(
                Sortie(
                    id = "bilan-sans-gps",
                    debutEpochMs = ancienneSansGpsMs,
                    nomSeance = "Tapis intérieur",
                    terminee = true,
                    dureeSecondes = 1500,
                    distanceMetres = null,
                ),
            )
        }

        compose.setContent { ThemeFractio { EcranJournal() } }
        attendreTexte("Tableau de bord global")
        attendreTexte("25 min")

        compose.onNodeWithContentDescription("Afficher tous les indicateurs du bilan").performClick()
        attendreTexte("Aucune donnée GPS sur cette période", sousChaine = true)
        compose.onNodeWithText("Record durée", useUnmergedTree = true).assertIsDisplayed()

        compose.onNodeWithText("30 jours", useUnmergedTree = true).performClick()
        attendreTexte("Aucune sortie sur cette période.")
        attendreTexte("Choisis « Tout »", sousChaine = true)
    }
}
