package fr.fractio

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.donnees.ChiffreurAesGcm
import fr.fractio.donnees.ChiffreurSecrets
import fr.fractio.donnees.Reglages
import fr.fractio.maj.MiseAJour
import fr.fractio.ui.lireTexteBorne
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Tests de sécurité du Lot 5 : chiffrement des clés locales et intégrité des APK. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SecuriteLot5Test {

    private lateinit var context: Context
    private lateinit var chiffreur: ChiffreurAesGcm

    @Before
    fun preparer() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("reglages", Context.MODE_PRIVATE).edit(commit = true) { clear() }
        val cle = genererCleAes()
        chiffreur = ChiffreurAesGcm { cle }
    }

    @Test
    fun `chiffreur AES-GCM chiffre avec IV aleatoire et rejette les donnees corrompues`() {
        val secret = "github_pat_secret_12345_éà"
        val c1 = chiffreur.chiffrer(secret)
        val c2 = chiffreur.chiffrer(secret)

        assertTrue(chiffreur.estChiffre(c1))
        assertFalse("Le texte chiffré ne doit pas contenir le secret en clair", c1.contains(secret))
        assertNotEquals("Deux chiffrements doivent utiliser un IV différent", c1, c2)
        assertEquals(secret, chiffreur.dechiffrer(c1))
        assertEquals(secret, chiffreur.dechiffrer(c2))

        // Données altérées ou clé différente : déchiffrement retourne null sans exception
        val corrompu = c1.dropLast(2) + "AA"
        assertNull(chiffreur.dechiffrer(corrompu))
        assertNull(chiffreur.dechiffrer("enc:v1:invalide"))
        assertNull(chiffreur.dechiffrer("en-clair"))

        val autreChiffreur = ChiffreurAesGcm { genererCleAes() }
        assertNull(autreChiffreur.dechiffrer(c1))
    }

    @Test
    fun `reglages chiffre et dechiffre la cle ORS puis efface proprement`() {
        val prefs = context.getSharedPreferences("reglages", Context.MODE_PRIVATE)
        val reglages = Reglages(context, chiffreur)

        reglages.cleOrs = "  ors_cle_test_123  "

        val brutOrs = prefs.getString("gps_cle_ors", null)
        assertTrue(brutOrs != null && chiffreur.estChiffre(brutOrs))
        assertFalse(brutOrs!!.contains("ors_cle_test_123"))

        assertEquals("ors_cle_test_123", reglages.cleOrsSaisie)
        assertEquals("ors_cle_test_123", reglages.cleOrs)

        // Effacement
        reglages.cleOrs = "   "
        assertNull(prefs.getString("gps_cle_ors", null))
        assertEquals("", reglages.cleOrsSaisie)
    }

    @Test
    fun `reglages migre automatiquement l ancienne cle ORS en clair et nettoie l ancien jeton github`() {
        val prefs = context.getSharedPreferences("reglages", Context.MODE_PRIVATE)
        prefs.edit(commit = true) {
            putString("jeton_github", "ancien_jeton_obsolete")
            putString("gps_cle_ors", "ancienne_cle_ors_en_clair")
        }

        val reglages = Reglages(context, chiffreur)

        assertNull("L'ancien jeton GitHub inutile doit être nettoyé", prefs.getString("jeton_github", null))
        val brutOrs = prefs.getString("gps_cle_ors", null)
        assertTrue("La clé ORS doit être chiffrée après migration", brutOrs != null && chiffreur.estChiffre(brutOrs))
        assertEquals("ancienne_cle_ors_en_clair", reglages.cleOrsSaisie)
    }

    @Test
    fun `reglages gere proprement un chiffreur en erreur sans stocker en clair ni perdre une ancienne cle`() {
        val prefs = context.getSharedPreferences("reglages", Context.MODE_PRIVATE)
        prefs.edit(commit = true) { putString("gps_cle_ors", "ancienne_cle_ors") }

        val chiffreurEnPanne = object : ChiffreurSecrets {
            override fun estChiffre(valeur: String) = valeur.startsWith(ChiffreurAesGcm.PREFIXE_V1)
            override fun chiffrer(clair: String): String = throw SecurityException("Keystore KO")
            override fun dechiffrer(chiffre: String): String? = null
        }

        val reglages = Reglages(context, chiffreurEnPanne)
        // La migration a échoué sans supprimer la valeur existante
        assertEquals("ancienne_cle_ors", reglages.cleOrsSaisie)

        // Une nouvelle écriture refuse de stocker en clair
        prefs.edit(commit = true) { remove("gps_cle_ors") }
        try {
            reglages.cleOrs = "nouvelle_cle_sensible"
            fail("L'écriture doit échouer si le chiffrement est indisponible")
        } catch (_: IllegalStateException) {
            assertNull("Aucune clé ne doit être écrite en clair en cas d'erreur", prefs.getString("gps_cle_ors", null))
        }

        // Un secret chiffré illisible ne fait pas planter la lecture
        prefs.edit(commit = true) { putString("gps_cle_ors", "${ChiffreurAesGcm.PREFIXE_V1}AAA:BBB") }
        assertEquals("", reglages.cleOrsSaisie)
    }

    @Test
    fun `parserRelease extrait le SHA-256 et rejette une empreinte malformee`() {
        val empreinte = "a".repeat(64)
        val jsonAvecDigest = """
            {
              "tag_name": "v21",
              "name": "Fractio 1.0.21",
              "assets": [
                {
                  "name": "fractio-1.0.21.apk",
                  "url": "https://api.github.com/a/21",
                  "browser_download_url": "https://github.com/thomasjousse/fractio/releases/download/v21/fractio-1.0.21.apk",
                  "size": 4096,
                  "digest": "sha256:${empreinte.uppercase()}"
                }
              ]
            }
        """.trimIndent()
        val v = MiseAJour.parserRelease(jsonAvecDigest)
        assertEquals(empreinte, v.sha256)
        assertEquals(4096L, v.taille)
        assertEquals("https://github.com/thomasjousse/fractio/releases/download/v21/fractio-1.0.21.apk", v.urlApk)

        val jsonDigestNull = """
            {
              "tag_name": "v22",
              "assets": [
                {"name": "fractio-1.0.22.apk", "url": "https://api.github.com/a/22", "size": 1024, "digest": null}
              ]
            }
        """.trimIndent()
        assertNull(MiseAJour.parserRelease(jsonDigestNull).sha256)

        val jsonDigestInvalide = """
            {
              "tag_name": "v23",
              "assets": [
                {"name": "fractio-1.0.23.apk", "url": "https://api.github.com/a/23", "size": 1024, "digest": "sha256:tropcourt"}
              ]
            }
        """.trimIndent()
        try {
            MiseAJour.parserRelease(jsonDigestInvalide)
            fail("Un digest SHA-256 malformé doit être rejeté")
        } catch (_: MiseAJour.Erreur) {
            // Attendu
        }
    }

    @Test
    fun `verifierIntegriteApk et installer valident la taille la signature et le SHA-256`() = runBlocking {
        val contenuApk = byteArrayOf(0x50, 0x4B, 0x03, 0x04) + "contenu-apk-valide".toByteArray()
        val fichier = File(context.cacheDir, "test-fractio.apk").apply { writeBytes(contenuApk) }
        val sha256Valide = MiseAJour.calculerSha256(fichier)

        val versionValide = MiseAJour.Version(
            code = 25,
            nom = "Fractio 1.0.25",
            urlApk = "https://api.github.com/a/25",
            taille = contenuApk.size.toLong(),
            sha256 = sha256Valide,
        )
        // Succès avec taille + SHA-256 exacts
        MiseAJour.verifierIntegriteApk(fichier, versionValide)
        // Succès avec taille seule (ancienne release sans digest)
        MiseAJour.verifierIntegriteApk(fichier, versionValide.copy(sha256 = null))

        // Échec si taille différente
        try {
            MiseAJour.verifierIntegriteApk(fichier, versionValide.copy(taille = contenuApk.size.toLong() + 10))
            fail("Une taille incorrecte doit être rejetée")
        } catch (_: MiseAJour.Erreur) {
            // Attendu
        }

        // Échec si SHA-256 différent et suppression du fichier par installer()
        val mauvaiseVersion = versionValide.copy(sha256 = "0".repeat(64))
        try {
            MiseAJour.installer(context, fichier, mauvaiseVersion)
            fail("Une empreinte SHA-256 invalide doit bloquer l'installation")
        } catch (_: MiseAJour.Erreur) {
            assertFalse("Un APK corrompu doit être supprimé avant l'installation", fichier.exists())
        }

        // Échec si ce n'est pas une archive ZIP/APK
        val fauxApk = File(context.cacheDir, "faux.apk").apply { writeText("<html>erreur</html>") }
        try {
            MiseAJour.verifierIntegriteApk(
                fauxApk,
                versionValide.copy(taille = fauxApk.length(), sha256 = MiseAJour.calculerSha256(fauxApk)),
            )
            fail("Un fichier sans signature ZIP/APK doit être rejeté")
        } catch (_: MiseAJour.Erreur) {
            // Attendu
        } finally {
            fauxApk.delete()
        }
    }

    @Test
    fun `validerUrlTelechargement impose HTTPS et un domaine GitHub autorise`() {
        val base = MiseAJour.validerUrlTelechargement(
            "https://github.com/thomasjousse/fractio/releases/download/v25/fractio-1.0.25.apk",
        )
        assertEquals("https", base.protocol)

        val cdn = MiseAJour.validerUrlTelechargement(
            "https://objects.githubusercontent.com/github-production-release-asset/123",
            base = base,
        )
        assertEquals("objects.githubusercontent.com", cdn.host)

        val relative = MiseAJour.validerUrlTelechargement("/thomasjousse/fractio/releases/latest", base = base)
        assertEquals("https://github.com/thomasjousse/fractio/releases/latest", relative.toString())

        val refusees = listOf(
            "http://github.com/thomasjousse/fractio/releases/download/v25/fractio.apk",
            "https://evil.example/fractio.apk",
            "https://evilgithub.com/fractio.apk",
            "https://github.com.evil.example/fractio.apk",
            "file:///data/local/tmp/fractio.apk",
        )
        for (url in refusees) {
            try {
                MiseAJour.validerUrlTelechargement(url, base = base)
                fail("URL non autorisée acceptée : $url")
            } catch (_: MiseAJour.Erreur) {
                // Attendu
            }
        }
    }

    @Test
    fun `lireTexteBorne rejette un fichier d import trop volumineux`() {
        val petit = "bonjour-fractio"
        assertEquals(petit, lireTexteBorne(ByteArrayInputStream(petit.toByteArray()), tailleMaxOctets = 64))

        val tropGrand = ByteArray(128) { 'a'.code.toByte() }
        try {
            lireTexteBorne(ByteArrayInputStream(tropGrand), tailleMaxOctets = 64)
            fail("Un fichier dépassant la taille maximale doit être rejeté")
        } catch (_: IllegalArgumentException) {
            // Attendu
        }
    }

    private fun genererCleAes(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
}
