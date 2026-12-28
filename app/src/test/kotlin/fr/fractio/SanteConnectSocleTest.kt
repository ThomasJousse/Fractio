package fr.fractio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.edit
import androidx.health.connect.client.HealthConnectClient
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.FichierSauvegarde
import fr.fractio.core.Sauvegarde
import fr.fractio.donnees.Reglages
import fr.fractio.sante.ActiviteConfidentialiteSanteConnect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Tests du Lot 1 : socle Santé Connect (manifeste, activité de confidentialité, réglage local). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class SanteConnectSocleTest {

    @get:Rule
    val compose = createAndroidComposeRule<ActiviteConfidentialiteSanteConnect>()

    @Test
    fun `manifeste declare les permissions d ecriture et les intents d explication Android 13 et 14 plus`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val infosPaquet = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val permissions = infosPaquet.requestedPermissions?.toSet().orEmpty()
        assertTrue(
            "WRITE_EXERCISE doit être déclarée dans le manifeste",
            "android.permission.health.WRITE_EXERCISE" in permissions,
        )
        assertTrue(
            "WRITE_DISTANCE doit être déclarée dans le manifeste",
            "android.permission.health.WRITE_DISTANCE" in permissions,
        )

        // Android ≤ 13 : ACTION_SHOW_PERMISSIONS_RATIONALE -> ActiviteConfidentialiteSanteConnect
        val intent13 = Intent("androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE").apply {
            `package` = context.packageName
        }
        val resolu13 = pm.resolveActivity(intent13, 0)
        assertNotNull("L'intent Santé Connect Android ≤ 13 doit résoudre vers l'activité dédiée", resolu13)
        assertEquals(ActiviteConfidentialiteSanteConnect::class.java.name, resolu13!!.activityInfo.name)
        assertTrue(resolu13.activityInfo.exported)

        // Android 14+ : VIEW_PERMISSION_USAGE + HEALTH_PERMISSIONS -> alias protégé par START_VIEW_PERMISSION_USAGE
        val intent14 = Intent(Intent.ACTION_VIEW_PERMISSION_USAGE).apply {
            addCategory("android.intent.category.HEALTH_PERMISSIONS")
            `package` = context.packageName
        }
        val resolu14 = pm.resolveActivity(intent14, 0)
        assertNotNull("L'intent Santé Connect Android 14+ doit résoudre vers l'alias dédié", resolu14)
        assertEquals("fr.fractio.ViewPermissionUsageActivity", resolu14!!.activityInfo.name)
        assertEquals(ActiviteConfidentialiteSanteConnect::class.java.name, resolu14.activityInfo.targetActivity)
        assertEquals(Manifest.permission.START_VIEW_PERMISSION_USAGE, resolu14.activityInfo.permission)
        assertTrue(resolu14.activityInfo.exported)

        // Vérifie que le SDK Santé Connect est bien embarqué et interrogeable
        HealthConnectClient.getSdkStatus(context)
    }

    @Test
    fun `reglage syncSanteConnectActive est faux par defaut persiste localement et reste hors sauvegarde JSON`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("reglages", Context.MODE_PRIVATE).edit(commit = true) { clear() }

        val reglages = Reglages(context)
        assertFalse("La synchro Santé Connect doit être désactivée par défaut", reglages.syncSanteConnectActive.value)

        reglages.changerSyncSanteConnectActive(true)
        assertTrue(reglages.syncSanteConnectActive.value)

        // Relecture depuis une nouvelle instance (persistance locale)
        val reglagesRelus = Reglages(context)
        assertTrue("Le réglage activé doit être persisté localement", reglagesRelus.syncSanteConnectActive.value)

        reglagesRelus.changerSyncSanteConnectActive(false)
        assertFalse(Reglages(context).syncSanteConnectActive.value)

        // Exclu des sauvegardes JSON
        val jsonSauvegarde = Sauvegarde.ecrire(
            FichierSauvegarde(exporteLeEpochMs = 0L, seances = emptyList(), journal = emptyList()),
        )
        assertFalse("Le réglage Santé Connect ne doit pas figurer dans la sauvegarde JSON", jsonSauvegarde.contains("santeConnect", ignoreCase = true))
    }

    @Test
    fun `ecran de confidentialite affiche les explications et se ferme proprement`() {
        compose.onNodeWithText("Santé Connect").assertIsDisplayed()
        compose.onNodeWithText("Écriture uniquement").assertIsDisplayed()
        compose.onNodeWithText("Aucune lecture").assertIsDisplayed()
        compose.onNodeWithText("Contrôle total sur ton téléphone").assertIsDisplayed()

        compose.onNodeWithText("Fermer").performClick()
        compose.waitForIdle()
        assertTrue("Le clic sur Fermer doit terminer l'activité dédiée", compose.activity.isFinishing)
    }
}
