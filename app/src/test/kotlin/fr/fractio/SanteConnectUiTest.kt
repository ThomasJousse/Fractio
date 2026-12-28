package fr.fractio

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.health.connect.client.records.Record
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Sortie
import fr.fractio.sante.PasserelleSanteConnect
import fr.fractio.sante.ResultatSyncSanteConnect
import fr.fractio.sante.StatutSdkSanteConnect
import fr.fractio.sante.SyncSanteConnect
import fr.fractio.ui.EcranJournal
import fr.fractio.ui.EcranReglages
import fr.fractio.ui.ThemeFractio
import fr.fractio.ui.messageResultatSanteConnect
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Tests du Lot 3 : section Santé Connect dans les Réglages et envoi manuel dans le Journal. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class SanteConnectUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()
    private lateinit var syncOrigine: SyncSanteConnect

    private class FaussePasserelle(
        @Volatile var statut: StatutSdkSanteConnect = StatutSdkSanteConnect.DISPONIBLE,
        @Volatile var permissions: Set<String> = emptySet(),
        @Volatile var blocageInsertion: CompletableDeferred<Unit>? = null,
        @Volatile var erreurInsertion: Throwable? = null,
    ) : PasserelleSanteConnect {
        @Volatile
        var appelsInsertion = 0

        override fun statutSdk(): StatutSdkSanteConnect = statut

        override suspend fun permissionsAccordees(): Set<String> = permissions

        override suspend fun inserer(enregistrements: List<Record>) {
            appelsInsertion++
            blocageInsertion?.await()
            erreurInsertion?.let { throw it }
        }
    }

    @Before
    fun preparer() {
        syncOrigine = appli.syncSanteConnect
        appli.reglages.changerSyncSanteConnectActive(false)
    }

    @After
    fun nettoyer() {
        appli.syncSanteConnect = syncOrigine
        appli.reglages.changerSyncSanteConnectActive(false)
    }

    private fun attendreTexte(texte: String, sousChaine: Boolean = false) {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(texte, substring = sousChaine, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `messages utilisateur couvrent tous les resultats Sante Connect`() {
        assertEquals(
            "Sortie et distance envoyées vers Santé Connect.",
            messageResultatSanteConnect(ResultatSyncSanteConnect.Envoye(avecDistance = true), avaitDistance = true),
        )
        assertEquals(
            "Sortie envoyée vers Santé Connect (distance non autorisée).",
            messageResultatSanteConnect(ResultatSyncSanteConnect.Envoye(avecDistance = false), avaitDistance = true),
        )
        assertEquals(
            "Sortie envoyée vers Santé Connect.",
            messageResultatSanteConnect(ResultatSyncSanteConnect.Envoye(avecDistance = false), avaitDistance = false),
        )
        assertTrue(messageResultatSanteConnect(ResultatSyncSanteConnect.DureeInvalide, false).contains("durée nulle"))
        assertTrue(messageResultatSanteConnect(ResultatSyncSanteConnect.Indisponible, false).contains("disponible"))
        assertTrue(messageResultatSanteConnect(ResultatSyncSanteConnect.MiseAJourRequise, false).contains("mets à jour"))
        assertTrue(messageResultatSanteConnect(ResultatSyncSanteConnect.PermissionManquante, false).contains("Autorise"))
        assertEquals(
            "Erreur claire",
            messageResultatSanteConnect(ResultatSyncSanteConnect.Erreur("Erreur claire"), false),
        )
    }

    @Test
    fun `reglages affiche indisponible et desactive l interrupteur`() {
        appli.syncSanteConnect = SyncSanteConnect(FaussePasserelle(statut = StatutSdkSanteConnect.INDISPONIBLE))
        compose.setContent { ThemeFractio { EcranReglages() } }

        attendreTexte("Santé Connect n'est pas disponible sur cet appareil", sousChaine = true)
        compose.onNodeWithText("Santé Connect", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Synchronisation automatique Santé Connect").assertIsNotEnabled()
    }

    @Test
    fun `reglages affiche mise a jour requise avec boutons installer et ouvrir`() {
        appli.syncSanteConnect = SyncSanteConnect(FaussePasserelle(statut = StatutSdkSanteConnect.MISE_A_JOUR_REQUISE))
        compose.setContent { ThemeFractio { EcranReglages() } }

        attendreTexte("Santé Connect doit être installé ou mis à jour", sousChaine = true)
        compose.onNodeWithText("Installer / mettre à jour", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Ouvrir Santé Connect", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Synchronisation automatique Santé Connect").assertIsNotEnabled()
    }

    @Test
    fun `reglages affiche permission partielle et rafraichit au retour`() {
        val passerelle = FaussePasserelle(
            statut = StatutSdkSanteConnect.DISPONIBLE,
            permissions = setOf(SyncSanteConnect.PERMISSION_ECRITURE_EXERCICE),
        )
        appli.syncSanteConnect = SyncSanteConnect(passerelle)
        compose.setContent { ThemeFractio { EcranReglages() } }

        attendreTexte("Distance GPS non autorisée", sousChaine = true)
        compose.onNodeWithText("Autoriser la distance", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Ouvrir Santé Connect", useUnmergedTree = true).performScrollTo().assertIsDisplayed()

        // L'interrupteur reste utilisable même en permission partielle (envoi sans distance).
        val interrupteur = compose.onNodeWithContentDescription("Synchronisation automatique Santé Connect")
        interrupteur.assertIsEnabled()
        interrupteur.performClick()
        assertTrue(appli.reglages.syncSanteConnectActive.value)

        // Simulation d'un aller-retour vers Santé Connect qui accorde la distance.
        passerelle.permissions = SyncSanteConnect.PERMISSIONS_ECRITURE
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        attendreTexte("Sorties et distance GPS autorisées", sousChaine = true)
    }

    @Test
    fun `journal affiche bouton envoi anti double clic et retour clair pour duree positive uniquement`() {
        val blocage = CompletableDeferred<Unit>()
        val passerelle = FaussePasserelle(
            statut = StatutSdkSanteConnect.DISPONIBLE,
            permissions = SyncSanteConnect.PERMISSIONS_ECRITURE,
            blocageInsertion = blocage,
        )
        appli.syncSanteConnect = SyncSanteConnect(passerelle)

        val maintenant = System.currentTimeMillis()
        runBlocking {
            appli.depot.ajouterSortie(
                Sortie(
                    id = "sc-normale",
                    debutEpochMs = maintenant - 3_600_000L,
                    nomSeance = "Footing Santé",
                    terminee = true,
                    dureeSecondes = 1800,
                    distanceMetres = 5000,
                ),
            )
            appli.depot.ajouterSortie(
                Sortie(
                    id = "sc-nulle",
                    debutEpochMs = maintenant - 7_200_000L,
                    nomSeance = "Sortie zéro",
                    terminee = false,
                    dureeSecondes = 0,
                ),
            )
        }

        compose.setContent { ThemeFractio { EcranJournal() } }
        attendreTexte("Footing Santé")

        // Déplier la sortie de durée nulle : aucun bouton Santé Connect.
        compose.onNodeWithText("Sortie zéro", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals(
            0,
            compose.onAllNodesWithText("Envoyer vers Santé Connect", useUnmergedTree = true).fetchSemanticsNodes().size,
        )

        // Déplier la sortie valide et lancer l'envoi.
        compose.onNodeWithText("Footing Santé", useUnmergedTree = true).performClick()
        attendreTexte("Envoyer vers Santé Connect")
        val bouton = compose.onNodeWithText("Envoyer vers Santé Connect", useUnmergedTree = true)
        bouton.performScrollTo()
        bouton.performClick()

        // État de chargement actif : anti-double-clic empêche un second appel.
        attendreTexte("Envoi vers Santé Connect…")
        compose.onNodeWithText("Envoi vers Santé Connect…").assertIsNotEnabled()
        compose.waitUntil(5_000) { passerelle.appelsInsertion == 1 }

        // Fin de l'envoi : retour visuel de confirmation.
        blocage.complete(Unit)
        attendreTexte("Sortie et distance envoyées vers Santé Connect.")
        compose.onNodeWithText("Envoyer vers Santé Connect").assertIsEnabled()

        // Deuxième tentative avec erreur : message clair sans crash.
        passerelle.blocageInsertion = null
        passerelle.erreurInsertion = RuntimeException("secret-interne")
        compose.onNodeWithText("Envoyer vers Santé Connect", useUnmergedTree = true).performClick()
        attendreTexte("Impossible d'enregistrer la sortie dans Santé Connect.")
        assertEquals(2, passerelle.appelsInsertion)
        assertFalse(
            compose.onAllNodesWithText("secret-interne", substring = true, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
    }
}
