package fr.fractio

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.ProfilVitesses
import fr.fractio.core.Seance
import fr.fractio.gps.LieuOsm
import fr.fractio.ui.EcranEditeur
import fr.fractio.ui.EcranSeances
import fr.fractio.ui.EcranTrajetGps
import fr.fractio.ui.ThemeFractio
import fr.fractio.ui.TrajetGpsViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
        appli.reglages.appliquerProfilVitesses(ProfilVitesses())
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

    @Test
    fun `parcours complet choix de trace, 4 propositions, dosage, detail, lancement et edition`() {
        val lieu = LieuOsm("Parc des Buttes-Chaumont", "75019 Paris", buttesChaumont)
        val vm = TrajetGpsViewModel(
            appli = appli,
            permissionInitiale = true,
            debounceRechercheMs = 0L,
            debounceRallongeMs = 0L,
            lirePositionGps = { paris },
            rechercherAdresse = { _, _ -> listOf(lieu) },
            calculerTrajetRouteur = { req ->
                val base = req.distanceDirecteMetres ?: 4_000
                ParcoursBoucle(
                    depart = req.depart,
                    points = listOf(req.depart, req.arrivee),
                    instructions = emptyList(),
                    distanceTotaleMetres = base + req.rallongeMetres,
                    source = "Test",
                )
            },
        )

        var seanceLancee: Seance? = null
        var parcoursLance: ParcoursBoucle? = null
        var seanceEditeeId by mutableStateOf<String?>(null)

        compose.setContent {
            ThemeFractio {
                val idEditeur = seanceEditeeId
                if (idEditeur != null) {
                    EcranEditeur(
                        seanceId = idEditeur,
                        ouverture = 1,
                        onRetour = { seanceEditeeId = null },
                        onDemarrer = {},
                    )
                } else {
                    EcranTrajetGps(
                        onRetour = {},
                        onLancer = { s, p ->
                            appli.depot.enregistrerTemporaire(s)
                            seanceLancee = s
                            parcoursLance = p
                        },
                        onPersonnaliser = { s ->
                            val copie = runBlocking { appli.depot.copierDepuisCatalogue(s) }
                            seanceEditeeId = copie.id
                        },
                        vm = vm,
                    )
                }
            }
        }

        // 1. Étape 1 : choix de la trace GPS
        attendreTexte("Ma position")
        compose.onNodeWithText("Destination").performClick()
        compose.onNodeWithText("Destination").performTextInput("Buttes")
        attendreTexte("Parc des Buttes-Chaumont")
        compose.onNodeWithText("Parc des Buttes-Chaumont").performClick()
        attendreTexte("Trajet de 4,0 km")

        // Passage à l'étape 2
        compose.onNodeWithText("Voir les 4 séances").assertIsDisplayed().assertIsEnabled().performClick()
        attendreTexte("Séances pour ton trajet")
        compose.onNodeWithText("Trace choisie : 4,0 km", useUnmergedTree = true).assertIsDisplayed()

        // 2. Les 4 styles sont proposés dans la liste
        val liste = compose.onNode(hasScrollToNodeAction())
        for (titre in listOf("Alternance douce", "Endurance continue", "Fractionné rythmé", "Fartlek & variations")) {
            liste.performScrollToNode(hasText(titre))
            compose.onNodeWithText(titre, useUnmergedTree = true).assertIsDisplayed()
        }

        // Retour en haut pour tester le dosage interactif
        liste.performScrollToNode(hasText("Dosage de séance"))
        assertTrue(
            compose.onAllNodesWithText("Réinitialiser", useUnmergedTree = true).fetchSemanticsNodes().isEmpty(),
        )

        compose.onNodeWithText("+ de marche").assertHeightIsAtLeast(48.dp).performClick()
        attendreTexte("Réinitialiser")
        attendreTexte("Dosage ajusté : + de marche", sousChaine = true)

        compose.onNodeWithText("+ de blocs").assertHeightIsAtLeast(48.dp).performClick()
        attendreTexte("+ de marche, + de blocs", sousChaine = true)

        compose.onNodeWithText("Réinitialiser").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Réinitialiser", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        }

        // 3. Déplier le détail Échauffement / Corps / Retour au calme d'une proposition
        liste.performScrollToNode(hasText("Alternance douce"))
        compose.onAllNodesWithText("Voir les étapes", substring = true, useUnmergedTree = true).onFirst().performClick()
        attendreTexte("Masquer le détail")
        attendreTexte("Échauffement ·", sousChaine = true)
        attendreTexte("Corps ·", sousChaine = true)
        attendreTexte("Retour au calme ·", sousChaine = true)

        // 4. Lancement direct de la sortie guidée + enregistrement temporaire retrouvable par Depot
        liste.performScrollToNode(hasContentDescription("Démarrer Alternance douce"))
        compose.onNodeWithContentDescription("Démarrer Alternance douce")
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        val lancee = seanceLancee
        assertNotNull(lancee)
        assertEquals(4_000, parcoursLance?.distanceTotaleMetres)
        val depuisDepot = runBlocking { appli.depot.seance(lancee!!.id) }
        assertEquals(lancee, depuisDepot)

        // 5. Retour vers l'étape 1 via « Modifier » puis retour vers l'étape 2
        liste.performScrollToNode(hasText("Modifier"))
        compose.onNodeWithText("Modifier").performClick()
        attendreTexte("Trajet de 4,0 km")
        compose.onNodeWithText("Voir les 4 séances").performClick()
        attendreTexte("Séances pour ton trajet")

        // 6. Personnaliser ouvre la séance copiée dans EcranEditeur
        val liste2 = compose.onNode(hasScrollToNodeAction())
        liste2.performScrollToNode(hasContentDescription("Personnaliser Endurance continue"))
        compose.onNodeWithContentDescription("Personnaliser Endurance continue")
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        attendreTexte("Endurance continue · 4,0 km")
        attendreTexte("Échauffement")
        attendreTexte("Retour au calme")
    }

    @Test
    fun `dialogue erreur personnalisation affiche le message clair et se ferme sur OK`() {
        var message by mutableStateOf<String?>(
            "Impossible de copier cette séance dans « Mes séances ». Réessaie dans un instant.",
        )

        compose.setContent {
            ThemeFractio {
                message?.let { texte ->
                    DialogueErreurPersonnalisation(
                        message = texte,
                        onFermer = { message = null },
                    )
                }
            }
        }

        attendreTexte("Copie impossible")
        compose.onNodeWithText("Impossible de copier cette séance dans « Mes séances ». Réessaie dans un instant.")
            .assertIsDisplayed()
        compose.onNodeWithText("OK").performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Copie impossible", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        }
        assertEquals(null, message)
    }
}
