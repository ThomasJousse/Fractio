package fr.fractio

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Sortie
import fr.fractio.core.StatsSortie
import fr.fractio.ui.EcranJournal
import fr.fractio.ui.ThemeFractio
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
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

    @Test
    fun `entete et selecteur de periode respectent 48dp et gerent un ecran etroit`() {
        val zone = ZoneId.systemDefault()
        val recenteMs = Instant.now().atZone(zone).toLocalDate()
            .atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

        runBlocking {
            appli.depot.ajouterSortie(
                Sortie(
                    id = "bilan-etroit",
                    debutEpochMs = recenteMs,
                    nomSeance = "Footing court",
                    terminee = true,
                    dureeSecondes = 1200,
                    distanceMetres = 3500,
                ),
            )
        }

        compose.setContent {
            val densiteBase = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(densiteBase.density, fontScale = 1.6f),
            ) {
                ThemeFractio {
                    Box(Modifier.width(300.dp)) {
                        EcranJournal()
                    }
                }
            }
        }

        attendreTexte("Tableau de bord global")

        compose.onNodeWithContentDescription("Afficher tous les indicateurs du bilan")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertHeightIsAtLeast(48.dp)

        for (libelle in listOf("Tout", "30 jours", "Cette année")) {
            compose.onNodeWithText(libelle)
                .assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .assertHeightIsAtLeast(48.dp)
        }

        val layouts = mutableListOf<TextLayoutResult>()
        val noeudOnglet = compose.onNodeWithText("Cette année").fetchSemanticsNode()
        val noeudTexte = compose.onNodeWithText("Cette année", useUnmergedTree = true).fetchSemanticsNode()
        noeudTexte.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        val layout = layouts.single()
        assertEquals(1, layout.lineCount)
        assertEquals(1, layout.layoutInput.maxLines)
        assertEquals(TextOverflow.Ellipsis, layout.layoutInput.overflow)
        assertTrue(noeudTexte.boundsInRoot.left >= noeudOnglet.boundsInRoot.left)
        assertTrue(noeudTexte.boundsInRoot.right <= noeudOnglet.boundsInRoot.right)

        compose.onNodeWithText("Cette année").performClick()
        compose.onNodeWithText("Cette année").assertIsSelected()
    }

    @Test
    fun `bilan global rafraichit sa periode au retour sur l ecran apres minuit`() {
        val zone = ZoneId.systemDefault()
        val jourInitial = LocalDate.of(2026, 6, 15)
        var maintenantMs = jourInitial.atTime(23, 55).atZone(zone).toInstant().toEpochMilli()
        val sortieLimiteMs = jourInitial.minusDays(29).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

        runBlocking {
            appli.depot.ajouterSortie(
                Sortie(
                    id = "bilan-minuit",
                    debutEpochMs = sortieLimiteMs,
                    nomSeance = "Sortie limite 30 jours",
                    terminee = true,
                    dureeSecondes = 1800,
                    distanceMetres = 5000,
                ),
            )
        }

        compose.setContent {
            ThemeFractio {
                EcranJournal(maintenantEpochMs = { maintenantMs })
            }
        }

        attendreTexte("Tableau de bord global")
        compose.onNodeWithText("30 jours").performClick()
        attendreTexte("5,0 km")

        // Passage de minuit pendant que l'écran est en arrière-plan, puis retour.
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        maintenantMs = jourInitial.plusDays(1).atTime(0, 5).atZone(zone).toInstant().toEpochMilli()
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        attendreTexte("Aucune sortie sur cette période.")
    }
}
