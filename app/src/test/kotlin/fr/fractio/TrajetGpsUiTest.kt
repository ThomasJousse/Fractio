package fr.fractio

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.gps.LieuOsm
import fr.fractio.ui.EcranSeances
import fr.fractio.ui.EcranTrajetGps
import fr.fractio.ui.ThemeFractio
import fr.fractio.ui.TrajetGpsViewModel
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException

/** Tests UI Compose/Robolectric pour la carte d'accès et l'étape 1 de l'écran « Partir d'un trajet GPS ». */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class TrajetGpsUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()
    private val paris = PointGps(48.8566, 2.3522)
    private val buttesChaumont = PointGps(48.8809, 2.3827)

    @Before
    fun reinitialiser() {
        appli.reglages.enregistrerDomicile(null)
    }

    private fun attendreTexte(texte: String, sousChaine: Boolean = false) {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(texte, substring = sousChaine, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun `ecran seances affiche la carte Partir d un trajet GPS en haut et declenche la navigation`() {
        var ouvert = false
        compose.setContent {
            ThemeFractio {
                EcranSeances(
                    onOuvrir = {},
                    onDemarrer = {},
                    onPartirTrajetGps = { ouvert = true },
                )
            }
        }

        attendreTexte("Partir d'un trajet GPS")
        compose.onNodeWithText("Partir d'un trajet GPS", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Partir d'un trajet GPS", useUnmergedTree = true).performClick()
        assertTrue(ouvert)
    }

    @Test
    fun `etape 1 affiche etat vide, recherche adresse, trajet calcule, rallonge et Autre detour`() {
        val lieu = LieuOsm("Parc des Buttes-Chaumont", "75019 Paris", buttesChaumont)
        val vm = TrajetGpsViewModel(
            appli = appli,
            permissionInitiale = true,
            debounceRechercheMs = 0L,
            debounceRallongeMs = 0L,
            lirePositionGps = { paris },
            rechercherAdresse = { q, _ ->
                if ("Vide" in q) emptyList() else listOf(lieu)
            },
            calculerTrajetRouteur = { req ->
                val base = req.distanceDirecteMetres ?: 3_200
                ParcoursBoucle(
                    depart = req.depart,
                    points = listOf(req.depart, req.arrivee),
                    instructions = emptyList(),
                    distanceTotaleMetres = base + req.rallongeMetres,
                    source = "Test",
                )
            },
        )

        compose.setContent {
            ThemeFractio {
                EcranTrajetGps(onRetour = {}, vm = vm)
            }
        }

        // Départ pré-rempli et état vide de trajet
        attendreTexte("Ma position")
        attendreTexte("Choisis une destination", sousChaine = true)

        // Vérification accessibilité (tailles >= 48 dp et descriptions vocales)
        compose.onNodeWithContentDescription("Inverser départ et destination")
            .assertHeightIsAtLeast(48.dp)
            .assertIsEnabled()

        // Recherche vide -> message dédié
        compose.onNodeWithText("Destination").performClick()
        compose.onNodeWithText("Destination").performTextInput("Vide")
        attendreTexte("Aucune adresse trouvée", sousChaine = true)

        // Efface puis recherche réussie -> liste de résultats -> sélection
        compose.onNodeWithContentDescription("Effacer la destination").performClick()
        compose.onNodeWithText("Destination").performTextInput("Buttes")
        attendreTexte("Parc des Buttes-Chaumont")
        compose.onNodeWithText("Parc des Buttes-Chaumont").performClick()

        // Trajet calculé : distance actuelle + distance directe + contrôles rallonge
        attendreTexte("Trajet de 3,2 km")
        compose.onNodeWithText("Direct : 3,2 km", useUnmergedTree = true).assertIsDisplayed()

        val moins = compose.onNodeWithContentDescription("Retirer 500 mètres au trajet")
        val plus = compose.onNodeWithContentDescription("Ajouter 500 mètres au trajet")
        moins.assertHeightIsAtLeast(48.dp).assertIsNotEnabled()
        plus.assertHeightIsAtLeast(48.dp).assertIsEnabled()

        // « Autre détour » absent avant rallonge, visible et actif dès +500 m
        assertTrue(
            compose.onAllNodesWithText("Autre détour", useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
        )

        plus.performClick()
        attendreTexte("Trajet de 3,7 km")
        compose.onNodeWithText("Direct : 3,2 km · +500 m demandés", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Retirer 500 mètres au trajet").assertIsEnabled()
        compose.onNodeWithContentDescription("Calculer un autre détour")
            .assertHeightIsAtLeast(48.dp)
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        // Retour au trajet direct via −500 m
        compose.onNodeWithContentDescription("Retirer 500 mètres au trajet").performClick()
        attendreTexte("Trajet de 3,2 km")
        compose.onNodeWithContentDescription("Retirer 500 mètres au trajet").assertIsNotEnabled()
    }

    @Test
    fun `etape 1 affiche invitation GPS sans permission et etat erreur avec reessayer`() {
        var echecRoute = true
        val vm = TrajetGpsViewModel(
            appli = appli,
            permissionInitiale = false,
            debounceRechercheMs = 0L,
            debounceRallongeMs = 0L,
            lirePositionGps = { null },
            rechercherAdresse = { _, _ -> throw IOException("Serveur OSM injoignable") },
            calculerTrajetRouteur = { req ->
                if (echecRoute) throw IOException("Connexion coupée")
                ParcoursBoucle(req.depart, listOf(req.depart, req.arrivee), emptyList(), 2_100, "Test")
            },
        )

        compose.setContent {
            ThemeFractio {
                EcranTrajetGps(onRetour = {}, vm = vm)
            }
        }

        // Sans GPS ni Domicile : invitation claire mais non bloquante (bouton « Placer sur la carte »)
        attendreTexte("Autoriser le GPS")
        compose.onNodeWithText("Placer sur la carte").assertIsDisplayed().performClick()
        attendreTexte("Touche la carte pour placer le départ")

        // Erreur de recherche d'adresse affichée avec bouton Réessayer
        compose.onNodeWithText("Départ").performClick()
        compose.onNodeWithText("Départ").performTextInput("Rivoli")
        attendreTexte("Serveur OSM injoignable")
        compose.onNodeWithText("Réessayer").assertIsDisplayed()

        // Pose directe de deux points -> erreur de routage -> Réessayer réussit
        vm.poserPointSurCarte(paris)
        vm.poserPointSurCarte(buttesChaumont)
        attendreTexte("Connexion coupée")

        echecRoute = false
        compose.onNodeWithText("Réessayer").performClick()
        attendreTexte("Trajet de 2,1 km")
    }
}
