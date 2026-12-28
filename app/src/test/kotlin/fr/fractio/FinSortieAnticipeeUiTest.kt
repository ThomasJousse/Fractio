package fr.fractio

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.Etape
import fr.fractio.core.EtatGuidage
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Programme
import fr.fractio.core.Seance
import fr.fractio.core.miseAPlat
import fr.fractio.sante.ResultatSyncSanteConnect
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.ui.EcranSortie
import fr.fractio.ui.ThemeFractio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Tests d'interface pour la fin de sortie anticipée validée et le retour discret Santé Connect. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class FinSortieAnticipeeUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val programme = Programme(
        Seance(
            nom = "Sortie quartier",
            corps = listOf(Etape(dureeSecondes = 600, allure = Allure.FOOTING)),
        ).miseAPlat(),
    )

    private fun maintenirArret() {
        val bouton = compose.onNodeWithText("Maintenir pour arrêter")
        bouton.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_700)
        compose.waitForIdle()
        bouton.performTouchInput { up() }
        compose.waitForIdle()
    }

    @Test
    fun `maintien pendant le compte a rebours arrete sans ouvrir le dialogue`() {
        var arrets = 0
        var validations = 0
        val vue = SortieEnDirect.Vue.EnCours(
            nomSeance = "Sortie quartier",
            etat = programme.etatA(3_000L),
            suivante = programme.etapes.firstOrNull(),
            nombreEtapes = programme.etapes.size,
            enAppel = false,
        )

        compose.setContent {
            ThemeFractio {
                EcranSortie(
                    vue = vue,
                    onFermer = {},
                    onTerminerEtValider = { validations++ },
                    onArreterSansValider = { arrets++ },
                )
            }
        }

        maintenirArret()
        assertEquals(1, arrets)
        assertEquals(0, validations)
        assertTrue(
            compose.onAllNodesWithText("Terminer la sortie ?").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun `maintien une fois le depart passe propose les trois choix clairs`() {
        var arrets = 0
        var validations = 0
        val parcours = ParcoursBoucle(
            depart = PointGps(48.8566, 2.3522),
            points = listOf(PointGps(48.8566, 2.3522), PointGps(48.8600, 2.3560)),
            distanceTotaleMetres = 2000,
            instructions = emptyList(),
        )
        val guidage = EtatGuidage(
            parcours = parcours,
            position = PointGps(48.8580, 2.3540),
            prochaineInstruction = null,
            distanceProchaineMetres = null,
            distanceParcourueMetres = 1_500,
            distanceRestanteParcoursMetres = 500,
            horsParcours = false,
            recalculEnCours = false,
        )
        val vue = SortieEnDirect.Vue.EnCours(
            nomSeance = "Sortie quartier",
            etat = programme.etatA(10_000L + 125_000L),
            suivante = null,
            nombreEtapes = programme.etapes.size,
            enAppel = false,
            guidage = guidage,
        )

        compose.setContent {
            ThemeFractio {
                EcranSortie(
                    vue = vue,
                    onFermer = {},
                    onTerminerEtValider = { validations++ },
                    onArreterSansValider = { arrets++ },
                )
            }
        }

        maintenirArret()
        compose.onNodeWithText("Terminer la sortie ?").assertIsDisplayed()
        compose.onNodeWithText("Temps couru : 2:05 · 1,5 km").assertIsDisplayed()
        compose.onNodeWithText("Terminer et valider la sortie").assertIsDisplayed()
        compose.onNodeWithText("Arrêter sans valider").assertIsDisplayed()
        compose.onNodeWithText("Continuer").assertIsDisplayed()

        // Choix Continuer : ferme sans rien arrêter.
        compose.onNodeWithText("Continuer").performClick()
        compose.waitForIdle()
        assertEquals(0, arrets)
        assertEquals(0, validations)
        assertTrue(compose.onAllNodesWithText("Terminer la sortie ?").fetchSemanticsNodes().isEmpty())

        // Choix Terminer et valider.
        maintenirArret()
        compose.onNodeWithText("Terminer et valider la sortie").performClick()
        compose.waitForIdle()
        assertEquals(1, validations)
        assertEquals(0, arrets)

        // Choix Arrêter sans valider.
        maintenirArret()
        compose.onNodeWithText("Arrêter sans valider").performClick()
        compose.waitForIdle()
        assertEquals(1, validations)
        assertEquals(1, arrets)
    }

    @Test
    fun `ecran de fin affiche un retour discret Sante Connect selon l etat`() {
        val base = SortieEnDirect.Vue.Finie(
            nomSeance = "Sortie quartier",
            terminee = true,
            dureeSecondes = 420,
            etapeAtteinte = null,
            distanceMetres = 1_500,
            sortieId = "s-fin-1",
            etatSanteConnect = SortieEnDirect.EtatSyncFinSortie.NonApplicable,
        )

        compose.setContent { ThemeFractio { EcranSortie(vue = base, onFermer = {}) } }
        compose.waitForIdle()
        assertTrue(
            compose.onAllNodesWithText("Santé Connect", substring = true).fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun `ecran de fin affiche en cours envoyee et echec Sante Connect`() {
        val vueEnCours = SortieEnDirect.Vue.Finie(
            nomSeance = "Sortie quartier",
            terminee = true,
            dureeSecondes = 420,
            etapeAtteinte = null,
            distanceMetres = 1_500,
            sortieId = "s-fin-2",
            etatSanteConnect = SortieEnDirect.EtatSyncFinSortie.EnCours,
        )
        compose.setContent { ThemeFractio { EcranSortie(vue = vueEnCours, onFermer = {}) } }
        compose.onNodeWithText("Envoi vers Santé Connect…").assertIsDisplayed()
    }

    @Test
    fun `ecran de fin affiche confirmation d envoi avec et sans distance`() {
        val vueEnvoyee = SortieEnDirect.Vue.Finie(
            nomSeance = "Sortie quartier",
            terminee = true,
            dureeSecondes = 420,
            etapeAtteinte = null,
            distanceMetres = 1_500,
            sortieId = "s-fin-3",
            etatSanteConnect = SortieEnDirect.EtatSyncFinSortie.Envoyee(avecDistance = true),
        )
        compose.setContent { ThemeFractio { EcranSortie(vue = vueEnvoyee, onFermer = {}) } }
        compose.onNodeWithText("Sortie et distance envoyées vers Santé Connect.").assertIsDisplayed()
    }

    @Test
    fun `ecran de fin affiche confirmation sans distance si permission partielle`() {
        val vueEnvoyee = SortieEnDirect.Vue.Finie(
            nomSeance = "Sortie quartier",
            terminee = true,
            dureeSecondes = 420,
            etapeAtteinte = null,
            distanceMetres = 1_500,
            sortieId = "s-fin-3b",
            etatSanteConnect = SortieEnDirect.EtatSyncFinSortie.Envoyee(avecDistance = false),
        )
        compose.setContent { ThemeFractio { EcranSortie(vue = vueEnvoyee, onFermer = {}) } }
        compose.onNodeWithText("Sortie envoyée vers Santé Connect (distance non autorisée).").assertIsDisplayed()
    }

    @Test
    fun `ecran de fin affiche message discret en cas d echec ou delai depasse`() {
        val vueEchec = SortieEnDirect.Vue.Finie(
            nomSeance = "Sortie quartier",
            terminee = true,
            dureeSecondes = 420,
            etapeAtteinte = null,
            distanceMetres = null,
            sortieId = "s-fin-4",
            etatSanteConnect = SortieEnDirect.EtatSyncFinSortie.Echec(ResultatSyncSanteConnect.PermissionManquante),
        )
        compose.setContent { ThemeFractio { EcranSortie(vue = vueEchec, onFermer = {}) } }
        compose.onNodeWithText("Autorise Fractio dans Santé Connect depuis les Réglages.").assertIsDisplayed()
    }

    @Test
    fun `ecran de fin affiche message discret si resultat sync est null`() {
        val vueInterrompue = SortieEnDirect.Vue.Finie(
            nomSeance = "Sortie quartier",
            terminee = true,
            dureeSecondes = 420,
            etapeAtteinte = null,
            distanceMetres = null,
            sortieId = "s-fin-5",
            etatSanteConnect = SortieEnDirect.EtatSyncFinSortie.Echec(null),
        )
        compose.setContent { ThemeFractio { EcranSortie(vue = vueInterrompue, onFermer = {}) } }
        compose.onNodeWithText("Envoi vers Santé Connect non confirmé. Tu peux réessayer depuis le Journal.").assertIsDisplayed()
    }

    @Test
    fun `maintien dans la premiere seconde apres le depart desactive la validation avec explication`() {
        var arrets = 0
        var validations = 0
        val vue = SortieEnDirect.Vue.EnCours(
            nomSeance = "Sortie quartier",
            etat = programme.etatA(10_000L + 400L),
            suivante = null,
            nombreEtapes = programme.etapes.size,
            enAppel = false,
        )

        compose.setContent {
            ThemeFractio {
                EcranSortie(
                    vue = vue,
                    onFermer = {},
                    onTerminerEtValider = { validations++ },
                    onArreterSansValider = { arrets++ },
                )
            }
        }

        maintenirArret()
        compose.onNodeWithText("Terminer la sortie ?").assertIsDisplayed()
        compose.onNodeWithText("Temps couru : 0:00").assertIsDisplayed()
        compose.onNodeWithText(
            "La sortie vient tout juste de démarrer : la validation est possible dès 1 seconde courue.",
        ).assertIsDisplayed()
        compose.onNodeWithText("Terminer et valider la sortie").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText("Arrêter sans valider").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(0, validations)
        assertEquals(1, arrets)
    }

    @Test
    fun `ecran de fin rappelle la duree prevue lors d une validation anticipee`() {
        val vueAnticipee = SortieEnDirect.Vue.Finie(
            nomSeance = "Sortie quartier",
            terminee = true,
            dureeSecondes = 420,
            etapeAtteinte = null,
            distanceMetres = 1_500,
            sortieId = "s-fin-6",
            dureePrevueSecondes = 600,
        )
        compose.setContent { ThemeFractio { EcranSortie(vue = vueAnticipee, onFermer = {}) } }
        compose.onNodeWithText("7:00").assertIsDisplayed()
        compose.onNodeWithText("sur 10:00 prévues").assertIsDisplayed()
    }

    @Test
    fun `ecran de fin n affiche pas de duree prevue pour une seance complete`() {
        val vueComplete = SortieEnDirect.Vue.Finie(
            nomSeance = "Sortie quartier",
            terminee = true,
            dureeSecondes = 600,
            etapeAtteinte = null,
            distanceMetres = 2_000,
            sortieId = "s-fin-7",
            dureePrevueSecondes = null,
        )
        compose.setContent { ThemeFractio { EcranSortie(vue = vueComplete, onFermer = {}) } }
        compose.onNodeWithText("10:00").assertIsDisplayed()
        assertTrue(
            compose.onAllNodesWithText("prévues", substring = true).fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun `bouton maintenir expose le role bouton et l action TalkBack sans casser le maintien tactile`() {
        var arrets = 0
        var validations = 0
        val vue = SortieEnDirect.Vue.EnCours(
            nomSeance = "Sortie quartier",
            etat = programme.etatA(10_000L + 125_000L),
            suivante = null,
            nombreEtapes = programme.etapes.size,
            enAppel = false,
        )

        compose.setContent {
            ThemeFractio {
                EcranSortie(
                    vue = vue,
                    onFermer = {},
                    onTerminerEtValider = { validations++ },
                    onArreterSansValider = { arrets++ },
                )
            }
        }

        val bouton = compose.onNodeWithText("Maintenir pour arrêter")
        bouton.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        bouton.assert(hasClickAction())
        bouton.assert(isFocusable())

        // Un appui tactile bref ne doit toujours pas déclencher l'arrêt.
        bouton.performClick()
        compose.waitForIdle()
        assertEquals(0, arrets)
        assertEquals(0, validations)
        assertTrue(compose.onAllNodesWithText("Terminer la sortie ?").fetchSemanticsNodes().isEmpty())

        // L'action d'accessibilité TalkBack ouvre le même dialogue de confirmation.
        bouton.performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onNodeWithText("Terminer la sortie ?").assertIsDisplayed()
        compose.onNodeWithText("Continuer").performClick()
        compose.waitForIdle()
        assertEquals(0, arrets)
        assertEquals(0, validations)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `bouton maintenir repond au clavier avec la meme logique de securite`() {
        var arrets = 0
        var validations = 0
        val vue = SortieEnDirect.Vue.EnCours(
            nomSeance = "Sortie quartier",
            etat = programme.etatA(10_000L + 125_000L),
            suivante = null,
            nombreEtapes = programme.etapes.size,
            enAppel = false,
        )

        compose.setContent {
            ThemeFractio {
                EcranSortie(
                    vue = vue,
                    onFermer = {},
                    onTerminerEtValider = { validations++ },
                    onArreterSansValider = { arrets++ },
                )
            }
        }

        val bouton = compose.onNodeWithText("Maintenir pour arrêter")
        bouton.requestFocus()
        bouton.performKeyInput { pressKey(Key.Enter) }
        compose.waitForIdle()

        compose.onNodeWithText("Terminer la sortie ?").assertIsDisplayed()
        compose.onNodeWithText("Terminer et valider la sortie").performClick()
        compose.waitForIdle()
        assertEquals(1, validations)
        assertEquals(0, arrets)
    }
}
