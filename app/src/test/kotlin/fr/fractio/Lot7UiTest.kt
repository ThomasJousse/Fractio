package fr.fractio

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.Bloc
import fr.fractio.core.Catalogue
import fr.fractio.core.Etape
import fr.fractio.core.Seance
import fr.fractio.core.TypePartie
import fr.fractio.ui.CarteSeancePlan
import fr.fractio.ui.EditeurViewModel
import fr.fractio.ui.IndicateurChargementDiscret
import fr.fractio.ui.PartieEditeur
import fr.fractio.ui.SectionGps
import fr.fractio.ui.SectionSauvegarde
import fr.fractio.ui.ThemeFractio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Tests d'accessibilité, de chargement et d'anti-double-clic pour le Lot 7. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class Lot7UiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()

    @Test
    fun `controles vitesses GPS font au moins 48 dp avec descriptions vocales`() {
        val vitesseInitiale = appli.reglages.profilVitesses.value.vitesseKmh(Allure.FOOTING)
        compose.setContent {
            ThemeFractio {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SectionGps()
                }
            }
        }

        val plus = compose.onNodeWithContentDescription("Augmenter la vitesse de footing")
        val moins = compose.onNodeWithContentDescription("Diminuer la vitesse de footing")

        plus.performScrollTo().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        moins.performScrollTo().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)

        plus.performClick()
        assertEquals(vitesseInitiale + 0.5, appli.reglages.profilVitesses.value.vitesseKmh(Allure.FOOTING), 0.01)

        moins.performClick()
        assertEquals(vitesseInitiale, appli.reglages.profilVitesses.value.vitesseKmh(Allure.FOOTING), 0.01)
    }

    @Test
    fun `controles repetitions de bloc font au moins 48 dp avec descriptions vocales`() {
        val seance = Seance(
            id = "lot7-bloc",
            nom = "Test bloc",
            corps = listOf(
                Bloc(
                    id = "b1",
                    repetitions = 6,
                    etapes = listOf(Etape(dureeSecondes = 60, allure = Allure.VITE)),
                ),
            ),
        )
        val vm = EditeurViewModel(appli, seance.id)

        compose.setContent {
            ThemeFractio {
                PartieEditeur(seance, TypePartie.CORPS, vm)
            }
        }

        compose.onNodeWithContentDescription("Retirer une répétition au bloc")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        compose.onNodeWithContentDescription("6 répétitions")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        compose.onNodeWithContentDescription("Ajouter une répétition au bloc")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `pastille de seance plan fait au moins 48 dp avec description coherente`() {
        val seancePlan = Catalogue.plans.first().toutesLesSeances.first()
        var faite by mutableStateOf(false)

        compose.setContent {
            ThemeFractio {
                CarteSeancePlan(
                    seancePlan = seancePlan,
                    seanceEffective = seancePlan.seance,
                    badgeAdaptation = null,
                    faite = faite,
                    estProchaine = true,
                    ouverte = false,
                    onBasculerDetail = {},
                    onBasculerFaite = { faite = !faite },
                    onDemarrer = {},
                    onPersonnaliser = {},
                )
            }
        }

        val nomNonFaite = "Marquer la séance ${seancePlan.numero} comme faite"
        val nomFaite = "Marquer la séance ${seancePlan.numero} comme non faite"

        val pastille = compose.onNodeWithContentDescription(nomNonFaite)
        pastille.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        pastille.performClick()
        assertTrue(faite)

        val pastilleCochee = compose.onNodeWithContentDescription(nomFaite)
        pastilleCochee.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        pastilleCochee.performClick()
        assertFalse(faite)
    }

    @Test
    fun `indicateur de chargement discret affiche son message`() {
        compose.setContent {
            ThemeFractio {
                IndicateurChargementDiscret("Chargement des séances…")
            }
        }
        compose.onNodeWithText("Chargement des séances…").assertIsDisplayed()
    }

    @Test
    fun `sauvegarde bloque le double appui pendant le selecteur et libere sur annulation`() {
        var lancements = 0
        var dernierCode = -1
        val registre = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                lancements++
                dernierCode = requestCode
            }
        }
        val proprietaire = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registre
        }

        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides proprietaire) {
                ThemeFractio { SectionSauvegarde() }
            }
        }

        compose.onNodeWithText("Exporter").assertIsEnabled().performClick()
        assertEquals(1, lancements)

        compose.onNodeWithText("Export…").assertIsNotEnabled()
        compose.onNodeWithText("Importer").assertIsNotEnabled()

        // Simulation d'une annulation du sélecteur de fichier (uri == null)
        compose.runOnUiThread { registre.dispatchResult(dernierCode, null) }
        compose.waitForIdle()

        compose.onNodeWithText("Exporter").assertIsEnabled()
        compose.onNodeWithText("Importer").assertIsEnabled()
    }
}
