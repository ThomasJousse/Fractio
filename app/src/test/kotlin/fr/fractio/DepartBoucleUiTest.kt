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
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.BouclesFavorites
import fr.fractio.core.Catalogue
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.ProfilVitesses
import fr.fractio.ui.DepartBoucleViewModel
import fr.fractio.ui.EcranDepartBoucle
import fr.fractio.ui.EtatDepartBoucle
import fr.fractio.ui.RequeteBoucle
import fr.fractio.ui.ThemeFractio
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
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

/** Tests UI Compose/Robolectric de [EcranDepartBoucle] : points de passage, anti-répétition et cohérence des contrôles. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class DepartBoucleUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()
    private val seanceId = Catalogue.circuits.first().seance.id
    private val paris = PointGps(48.8566, 2.3522)
    private val domicile = PointGps(48.8620, 2.3380)
    private val p1 = PointGps(48.8640, 2.3580)
    private val p2 = PointGps(48.8700, 2.3640)

    @Before
    fun reinitialiser() {
        appli.reglages.enregistrerDomicile(null)
        appli.reglages.appliquerProfilVitesses(ProfilVitesses())
        appli.reglages.indexCapBoucle = 0
        runBlocking {
            val favoris = appli.depot.bouclesFavorites.first()
            favoris.forEach { appli.depot.supprimerBoucleFavorite(it.id) }
        }
    }

    private fun attendreTexte(texte: String, sousChaine: Boolean = false) {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(texte, substring = sousChaine, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun `ecran depart boucle gere points de passage, boutons accessibles, cap desactive, sens, distance et Autre`() {
        val requetes = mutableListOf<RequeteBoucle>()
        val vm = DepartBoucleViewModel(
            appli = appli,
            seanceId = seanceId,
            permissionInitiale = true,
            debounceAjustementMs = 0L,
            lirePositionGps = { paris },
            chargerTracesJournal = { emptyList() },
            genererBoucle = { req ->
                requetes += req
                val pts = if (req.pointsPassage.isNotEmpty()) {
                    listOf(req.depart) + req.pointsPassage + req.depart
                } else {
                    listOf(req.depart, GeometrieGps.deplacer(req.depart, 500.0, req.indexCap * 45.0), req.depart)
                }
                ParcoursBoucle(
                    depart = req.depart,
                    points = pts,
                    instructions = emptyList(),
                    distanceTotaleMetres = req.distanceCibleMetres.toInt(),
                    source = "Test",
                )
            },
        )

        var parcoursLance: ParcoursBoucle? = null
        compose.setContent {
            ThemeFractio {
                EcranDepartBoucle(
                    seanceId = seanceId,
                    onRetour = {},
                    onLancer = { _, p -> parcoursLance = p },
                    vm = vm,
                )
            }
        }

        // État initial : boucle calculée, invite sur la carte, boutons Cap actifs
        attendreTexte("Boucle de ", sousChaine = true)
        attendreTexte("Touche la carte pour ajouter un passage")
        compose.onNodeWithContentDescription("Cap Nord").assertIsEnabled()

        // Clic sur « Autre » : transmet la 1re boucle dans tracesDejaVues
        compose.onNodeWithText("Autre").performClick()
        compose.waitUntil(5_000) { requetes.size >= 2 }
        assertTrue(requetes.last().tracesDejaVues.isNotEmpty())

        // Pose de 2 points de passage -> compteur, boutons accessibles >= 48 dp, Cap désactivé
        vm.ajouterPointPassage(p1)
        attendreTexte("1 passage · touche pour ajouter")
        attendreTexte("Points de passage : 1 / 20")

        compose.onNodeWithContentDescription("Retirer le dernier point de passage")
            .assertHeightIsAtLeast(48.dp)
            .assertIsDisplayed()
            .assertIsEnabled()
        compose.onNodeWithContentDescription("Effacer tous les points de passage")
            .assertHeightIsAtLeast(48.dp)
            .assertIsDisplayed()
            .assertIsEnabled()
        compose.onNodeWithContentDescription("Cap Nord, désactivé avec des points de passage")
            .assertIsNotEnabled()

        vm.ajouterPointPassage(p2)
        attendreTexte("2 passages · touche pour ajouter")
        attendreTexte("Points de passage : 2 / 20")
        attendreTexte("2 passages · 0 repères · guidage vocal")

        // Distance +500 m conserve les 2 points de passage
        val nbAvantDistance = requetes.size
        compose.onNodeWithContentDescription("Augmenter la distance cible de 500 mètres").performClick()
        compose.waitUntil(5_000) { requetes.size > nbAvantDistance }
        assertEquals(listOf(p1, p2), requetes.last().pointsPassage)

        // Inverser le sens inverse l'ordre des points de passage
        compose.onNodeWithContentDescription("Sens horaire, toucher pour inverser").performClick()
        compose.waitUntil(5_000) { vm.etat.value.pointsPassage == listOf(p2, p1) }
        assertEquals(listOf(p2, p1), vm.etat.value.pointsPassage)

        // Retirer le dernier point ramène à 1 passage
        compose.onNodeWithContentDescription("Retirer le dernier point de passage").performClick()
        attendreTexte("Points de passage : 1 / 20")
        assertEquals(listOf(p2), vm.etat.value.pointsPassage)

        // Effacer tous les points masque la barre de passages et réactive les boutons Cap
        compose.onNodeWithContentDescription("Effacer tous les points de passage").performClick()
        attendreTexte("Touche la carte pour ajouter un passage")
        compose.onNodeWithContentDescription("Cap Nord").assertIsEnabled()

        // Lancement de la sortie transmet le parcours calculé
        compose.onNodeWithText("Démarrer avec boucle GPS").assertIsEnabled().performClick()
        assertNotNull(parcoursLance)
    }

    @Test
    fun `ecran depart boucle affiche limite 20 passages, erreur avec reprise et badge domicile sans GPS`() {
        appli.reglages.enregistrerDomicile(domicile)
        val blocage = CompletableDeferred<Unit>()
        var doitEchouer = false

        val vm = DepartBoucleViewModel(
            appli = appli,
            seanceId = seanceId,
            permissionInitiale = false,
            debounceAjustementMs = 0L,
            lirePositionGps = { null },
            chargerTracesJournal = { emptyList() },
            genererBoucle = { req ->
                if (req.pointsPassage.size == 1) blocage.await()
                if (doitEchouer) throw IOException("Serveur indisponible")
                ParcoursBoucle(
                    depart = req.depart,
                    points = listOf(req.depart) + req.pointsPassage + req.depart,
                    instructions = emptyList(),
                    distanceTotaleMetres = req.distanceCibleMetres.toInt(),
                    source = "Test",
                )
            },
        )

        compose.setContent {
            ThemeFractio {
                EcranDepartBoucle(
                    seanceId = seanceId,
                    onRetour = {},
                    onLancer = { _, _ -> },
                    vm = vm,
                )
            }
        }

        // Badge domicile visible sans GPS
        attendreTexte("Départ : Domicile")
        attendreTexte("Boucle de ", sousChaine = true)

        // État chargement puis erreur avec reprise tout en gardant le point posé
        doitEchouer = true
        vm.ajouterPointPassage(p1)
        attendreTexte("Tracé via 1 passage", sousChaine = true)
        blocage.complete(Unit)
        attendreTexte("Serveur indisponible")
        assertEquals(listOf(p1), vm.etat.value.pointsPassage)

        doitEchouer = false
        compose.onNodeWithText("Réessayer").performClick()
        attendreTexte("Boucle de ", sousChaine = true)

        // Remplit jusqu'au plafond de 20 points
        for (i in 2..EtatDepartBoucle.MAX_POINTS_PASSAGE) {
            vm.ajouterPointPassage(GeometrieGps.deplacer(domicile, 120.0 * i, (i * 19.0) % 360.0))
        }
        attendreTexte("Limite de 20 passages atteinte")
        attendreTexte("Points de passage : 20 / 20 (limite atteinte)")
    }

    @Test
    fun `ecran depart boucle sans GPS ni domicile affiche invitation et favori hors-ligne`() {
        val parcoursFavori = ParcoursBoucle(
            depart = paris,
            points = listOf(paris, p1, p2, paris),
            instructions = emptyList(),
            distanceTotaleMetres = 2_400,
            source = "Favori",
        )
        val favori = BouclesFavorites.depuisParcours(parcoursFavori, "Tour du lac", 1_766_000_000_000L)
        runBlocking { appli.depot.enregistrerBoucleFavorite(favori) }

        val vm = DepartBoucleViewModel(
            appli = appli,
            seanceId = seanceId,
            permissionInitiale = false,
            debounceAjustementMs = 0L,
            lirePositionGps = { null },
            chargerTracesJournal = { emptyList() },
            genererBoucle = { parcoursFavori },
        )

        compose.setContent {
            ThemeFractio {
                EcranDepartBoucle(
                    seanceId = seanceId,
                    onRetour = {},
                    onLancer = { _, _ -> },
                    vm = vm,
                )
            }
        }

        attendreTexte("Autoriser le GPS")
        attendreTexte("Utiliser une boucle hors-ligne")
        compose.onNodeWithText("Utiliser une boucle hors-ligne").performClick()
        attendreTexte("Tour du lac")
        compose.onNodeWithText("Tour du lac").performClick()

        attendreTexte("Hors-ligne : Tour du lac")
        attendreTexte("Boucle de 2,4 km")
    }
}
