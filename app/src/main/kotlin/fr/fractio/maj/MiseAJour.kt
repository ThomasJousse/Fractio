package fr.fractio.maj

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import android.widget.Toast
import fr.fractio.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/**
 * Mise à jour en une touche : lit la dernière Release du dépôt GitHub public,
 * télécharge l'APK, vérifie son intégrité et lance l'installation Android.
 */
object MiseAJour {

    data class Version(
        val code: Int,
        val nom: String,
        val urlApk: String,
        val taille: Long,
        val sha256: String? = null,
    )

    class Erreur(message: String) : Exception(message)

    private const val TAG = "FractioMiseAJour"
    private const val TAILLE_MAX_APK_OCTETS = 200L * 1024L * 1024L
    private val REGEX_SHA256 = Regex("^[0-9a-fA-F]{64}$")
    private val SIGNATURE_ZIP = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    /** Vérifie qu'une URL de téléchargement ou redirection reste en HTTPS sur un domaine GitHub autorisé. */
    internal fun validerUrlTelechargement(urlBrute: String, base: URL? = null): URL {
        val url = try {
            if (base != null) URL(base, urlBrute.trim()) else URL(urlBrute.trim())
        } catch (e: Exception) {
            throw Erreur("Adresse de téléchargement invalide.")
        }
        if (!url.protocol.equals("https", ignoreCase = true)) {
            throw Erreur("Lien de téléchargement non sécurisé refusé (HTTPS requis).")
        }
        val hote = url.host.lowercase(Locale.ROOT)
        val hoteAutorise = hote == "github.com" ||
            hote == "api.github.com" ||
            hote.endsWith(".github.com") ||
            hote.endsWith(".githubusercontent.com")
        if (!hoteAutorise) {
            throw Erreur("Source de téléchargement non autorisée : $hote")
        }
        return url
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** Dernière version publiée. */
    suspend fun derniere(): Version = withContext(Dispatchers.IO) {
        val conn = ouvrir("https://api.github.com/repos/${BuildConfig.DEPOT_GITHUB}/releases/latest")
        try {
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            val code = conn.responseCode
            when (code) {
                200 -> Unit
                403, 429 -> throw Erreur("Limite de requêtes GitHub atteinte : réessaie plus tard.")
                404 -> throw Erreur("Aucune version publiée trouvée.")
                else -> throw Erreur("GitHub a répondu $code.")
            }
            val corps = conn.inputStream.bufferedReader().use { it.readText() }
            parserRelease(corps)
        } finally {
            conn.disconnect()
        }
    }

    internal fun parserRelease(corps: String): Version {
        val release = json.parseToJsonElement(corps).jsonObject
        val tag = release["tag_name"]?.jsonPrimitive?.content.orEmpty()
        val numero = tag.removePrefix("v").toIntOrNull() ?: throw Erreur("Version illisible : $tag")
        val apk = release["assets"]?.jsonArray
            ?.map { it.jsonObject }
            ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true }
            ?: throw Erreur("La version $tag ne contient pas d'APK.")
        val urlApk = apk["browser_download_url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: apk["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: throw Erreur("Lien de téléchargement absent dans la version $tag.")
        validerUrlTelechargement(urlApk)
        val taille = apk["size"]?.jsonPrimitive?.longOrNull ?: 0L
        val sha256 = extraireSha256(apk["digest"]?.jsonPrimitive?.contentOrNull, tag)
        return Version(
            code = numero,
            nom = release["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: tag,
            urlApk = urlApk,
            taille = taille,
            sha256 = sha256,
        )
    }

    internal fun extraireSha256(digest: String?, tag: String = ""): String? {
        val texte = digest?.trim().orEmpty()
        if (texte.isEmpty()) return null
        val prefixe = "sha256:"
        if (!texte.startsWith(prefixe, ignoreCase = true)) return null
        val empreinte = texte.substring(prefixe.length).trim()
        if (!REGEX_SHA256.matches(empreinte)) {
            val suffixe = if (tag.isNotBlank()) " dans la version $tag" else ""
            throw Erreur("Empreinte SHA-256 invalide$suffixe.")
        }
        return empreinte.lowercase(Locale.ROOT)
    }

    internal fun calculerSha256(fichier: File): String {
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

    internal fun aSignatureApk(fichier: File): Boolean {
        if (!fichier.isFile || fichier.length() < SIGNATURE_ZIP.size) return false
        val entete = ByteArray(SIGNATURE_ZIP.size)
        val lus = fichier.inputStream().use { it.read(entete) }
        return lus == SIGNATURE_ZIP.size && entete.contentEquals(SIGNATURE_ZIP)
    }

    /** Vérifie que l'APK téléchargé est complet, valide et conforme à la taille / empreinte attendue. */
    internal fun verifierIntegriteApk(apk: File, version: Version) {
        if (!apk.isFile || apk.length() <= 0L) {
            throw Erreur("Fichier de mise à jour introuvable ou vide.")
        }
        val tailleFichier = apk.length()
        if (tailleFichier > TAILLE_MAX_APK_OCTETS) {
            throw Erreur("Fichier de mise à jour trop volumineux.")
        }
        if (version.taille > 0L && tailleFichier != version.taille) {
            throw Erreur(
                "Téléchargement incomplet ou corrompu (taille attendue : ${version.taille} octets, reçue : $tailleFichier octets).",
            )
        }
        if (!aSignatureApk(apk)) {
            throw Erreur("Le fichier téléchargé n'est pas un APK valide.")
        }
        val attendu = version.sha256
        if (attendu != null) {
            val calcule = calculerSha256(apk)
            if (!calcule.equals(attendu, ignoreCase = true)) {
                throw Erreur("Fichier de mise à jour corrompu (empreinte SHA-256 invalide).")
            }
        }
    }

    fun estPlusRecente(v: Version, codeCourant: Int = BuildConfig.VERSION_CODE) = v.code > codeCourant

    /** Télécharge l'APK dans le cache de l'appli, avec notification par palier de 1 %. */
    suspend fun telecharger(context: Context, v: Version, progression: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            var urlCourante = validerUrlTelechargement(v.urlApk)
            var conn = ouvrir(urlCourante.toString())
            try {
                conn.setRequestProperty("Accept", "application/octet-stream")
                conn.instanceFollowRedirects = false
                var redirections = 0
                while (conn.responseCode in 300..399 && redirections < 5) {
                    val cible = conn.getHeaderField("Location") ?: throw Erreur("Téléchargement : redirection sans adresse.")
                    urlCourante = validerUrlTelechargement(cible, base = urlCourante)
                    conn.disconnect()
                    conn = (urlCourante.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        instanceFollowRedirects = false
                    }
                    redirections++
                }
                if (conn.responseCode != 200) throw Erreur("Téléchargement : GitHub a répondu ${conn.responseCode}.")
                val longueurHttp = conn.contentLengthLong
                val total = longueurHttp.takeIf { it > 0 } ?: v.taille
                if (total > TAILLE_MAX_APK_OCTETS) throw Erreur("Fichier de mise à jour trop volumineux.")
                val dossier = File(context.cacheDir, "maj").apply { mkdirs() }
                dossier.listFiles()?.forEach { it.delete() }
                val fichier = File(dossier, "fractio-${v.code}.apk")
                try {
                    var lu = 0L
                    conn.inputStream.use { entree ->
                        fichier.outputStream().use { sortie ->
                            val tampon = ByteArray(64 * 1024)
                            var dernierPourcent = -1
                            while (true) {
                                val n = entree.read(tampon)
                                if (n < 0) break
                                lu += n
                                if (lu > TAILLE_MAX_APK_OCTETS) {
                                    throw Erreur("Fichier de mise à jour trop volumineux.")
                                }
                                sortie.write(tampon, 0, n)
                                if (total > 0) {
                                    val p = (lu.toFloat() / total).coerceAtMost(1f)
                                    val pourcent = (p * 100).toInt()
                                    if (pourcent != dernierPourcent) {
                                        dernierPourcent = pourcent
                                        progression(p)
                                    }
                                }
                            }
                        }
                    }
                    if (longueurHttp > 0L && lu != longueurHttp) {
                        throw Erreur("Téléchargement interrompu avant la fin.")
                    }
                    verifierIntegriteApk(fichier, v)
                    fichier
                } catch (e: Exception) {
                    fichier.delete()
                    throw e
                }
            } finally {
                conn.disconnect()
            }
        }

    /** Vérifie l'intégrité puis remet l'APK à l'installateur Android, qui demande confirmation. */
    suspend fun installer(context: Context, apk: File, version: Version? = null) = withContext(Dispatchers.IO) {
        try {
            if (version != null) {
                verifierIntegriteApk(apk, version)
            } else if (!apk.isFile || apk.length() <= 0L || !aSignatureApk(apk)) {
                throw Erreur("Fichier de mise à jour invalide ou corrompu.")
            }
        } catch (e: Erreur) {
            apk.delete()
            throw e
        }
        val installateur = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installateur.createSession(params)
        try {
            installateur.openSession(id).use { session ->
                session.openWrite("fractio.apk", 0, apk.length()).use { sortie ->
                    apk.inputStream().use { it.copyTo(sortie) }
                    session.fsync(sortie)
                }
                val retour = PendingIntent.getBroadcast(
                    context,
                    id,
                    Intent(context, RecepteurInstallation::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(retour.intentSender)
            }
        } catch (e: CancellationException) {
            installateur.abandonSession(id)
            throw e
        } catch (e: Exception) {
            installateur.abandonSession(id)
            Log.w(TAG, "Échec de l'installation de la mise à jour", e)
            throw Erreur("Installation impossible : ${e.message ?: "erreur inconnue"}")
        }
    }

    private fun ouvrir(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "Fractio-Android")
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
