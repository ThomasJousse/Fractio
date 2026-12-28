package fr.fractio.maj

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

internal const val TAILLE_MAX_APK_OCTETS = 200L * 1024L * 1024L

private val REGEX_SHA256 = Regex("^[0-9a-fA-F]{64}$")
private val SIGNATURE_ZIP = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
private val jsonMaj = Json { ignoreUnknownKeys = true }

/** Vérifie qu'une URL de téléchargement ou redirection reste en HTTPS sur un domaine GitHub autorisé. */
internal fun validerUrlTelechargementMaj(urlBrute: String, base: URL? = null): URL {
    val url = try {
        if (base != null) URL(base, urlBrute.trim()) else URL(urlBrute.trim())
    } catch (_: Exception) {
        throw MiseAJour.Erreur("Adresse de téléchargement invalide.")
    }
    if (!url.protocol.equals("https", ignoreCase = true)) {
        throw MiseAJour.Erreur("Lien de téléchargement non sécurisé refusé (HTTPS requis).")
    }
    val hote = url.host.lowercase(Locale.ROOT)
    val hoteAutorise = hote == "github.com" ||
        hote == "api.github.com" ||
        hote.endsWith(".github.com") ||
        hote.endsWith(".githubusercontent.com")
    if (!hoteAutorise) {
        throw MiseAJour.Erreur("Source de téléchargement non autorisée : $hote")
    }
    return url
}

internal fun parserReleaseGithub(corps: String): MiseAJour.Version {
    val release = jsonMaj.parseToJsonElement(corps).jsonObject
    val tag = release["tag_name"]?.jsonPrimitive?.content.orEmpty()
    val numero = tag.removePrefix("v").toIntOrNull() ?: throw MiseAJour.Erreur("Version illisible : $tag")
    val apk = release["assets"]?.jsonArray
        ?.map { it.jsonObject }
        ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true }
        ?: throw MiseAJour.Erreur("La version $tag ne contient pas d'APK.")
    val urlApk = apk["browser_download_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        ?: apk["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        ?: throw MiseAJour.Erreur("Lien de téléchargement absent dans la version $tag.")
    validerUrlTelechargementMaj(urlApk)
    val taille = apk["size"]?.jsonPrimitive?.longOrNull ?: 0L
    val sha256 = extraireSha256Maj(apk["digest"]?.jsonPrimitive?.contentOrNull, tag)
    return MiseAJour.Version(
        code = numero,
        nom = release["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: tag,
        urlApk = urlApk,
        taille = taille,
        sha256 = sha256,
    )
}

internal fun extraireSha256Maj(digest: String?, tag: String = ""): String? {
    val texte = digest?.trim().orEmpty()
    if (texte.isEmpty()) return null
    val prefixe = "sha256:"
    if (!texte.startsWith(prefixe, ignoreCase = true)) return null
    val empreinte = texte.substring(prefixe.length).trim()
    if (!REGEX_SHA256.matches(empreinte)) {
        val suffixe = if (tag.isNotBlank()) " dans la version $tag" else ""
        throw MiseAJour.Erreur("Empreinte SHA-256 invalide$suffixe.")
    }
    return empreinte.lowercase(Locale.ROOT)
}

internal fun calculerSha256Fichier(fichier: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    fichier.inputStream().use { entree ->
        val tampon = ByteArray(64 * 1024)
        while (true) {
            val n = entree.read(tampon)
            if (n < 0) break
            digest.update(tampon, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
}

internal fun aSignatureApkValide(fichier: File): Boolean {
    if (!fichier.isFile || fichier.length() < SIGNATURE_ZIP.size) return false
    val entete = ByteArray(SIGNATURE_ZIP.size)
    val lus = fichier.inputStream().use { it.read(entete) }
    return lus == SIGNATURE_ZIP.size && entete.contentEquals(SIGNATURE_ZIP)
}

/** Vérifie que l'APK téléchargé est complet, valide et conforme à la taille / empreinte attendue. */
internal fun verifierIntegriteApkMaj(apk: File, version: MiseAJour.Version) {
    if (!apk.isFile || apk.length() <= 0L) {
        throw MiseAJour.Erreur("Fichier de mise à jour introuvable ou vide.")
    }
    val tailleFichier = apk.length()
    if (tailleFichier > TAILLE_MAX_APK_OCTETS) {
        throw MiseAJour.Erreur("Fichier de mise à jour trop volumineux.")
    }
    if (version.taille > 0L && tailleFichier != version.taille) {
        throw MiseAJour.Erreur(
            "Téléchargement incomplet ou corrompu (taille attendue : ${version.taille} octets, reçue : $tailleFichier octets).",
        )
    }
    if (!aSignatureApkValide(apk)) {
        throw MiseAJour.Erreur("Le fichier téléchargé n'est pas un APK valide.")
    }
    val attendu = version.sha256
    if (attendu != null) {
        val calcule = calculerSha256Fichier(apk)
        if (!calcule.equals(attendu, ignoreCase = true)) {
            throw MiseAJour.Erreur("Fichier de mise à jour corrompu (empreinte SHA-256 invalide).")
        }
    }
}

/** Reçoit la réponse de l'installateur Android. */
class RecepteurInstallation : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                confirmation?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "erreur inconnue"
                Toast.makeText(context, "Mise à jour échouée : $message", Toast.LENGTH_LONG).show()
            }
        }
    }
}
