package fr.fractio.maj

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import fr.fractio.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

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

    class Erreur(message: String, cause: Throwable? = null) : Exception(message, cause)

    private const val TAG = "FractioMiseAJour"

    internal fun validerUrlTelechargement(urlBrute: String, base: URL? = null): URL =
        validerUrlTelechargementMaj(urlBrute, base)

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
            parserReleaseGithub(corps)
        } finally {
            conn.disconnect()
        }
    }

    internal fun parserRelease(corps: String): Version = parserReleaseGithub(corps)

    internal fun extraireSha256(digest: String?, tag: String = ""): String? = extraireSha256Maj(digest, tag)

    internal fun calculerSha256(fichier: File): String = calculerSha256Fichier(fichier)

    internal fun aSignatureApk(fichier: File): Boolean = aSignatureApkValide(fichier)

    internal fun verifierIntegriteApk(apk: File, version: Version) = verifierIntegriteApkMaj(apk, version)

    fun estPlusRecente(v: Version, codeCourant: Int = BuildConfig.VERSION_CODE) = v.code > codeCourant

    /** Télécharge l'APK dans le cache de l'appli, avec notification par palier de 1 %. */
    suspend fun telecharger(context: Context, v: Version, progression: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            var urlCourante = validerUrlTelechargementMaj(v.urlApk)
            var conn = ouvrir(urlCourante.toString())
            try {
                conn.setRequestProperty("Accept", "application/octet-stream")
                conn.instanceFollowRedirects = false
                var redirections = 0
                while (conn.responseCode in 300..399 && redirections < 5) {
                    val cible = conn.getHeaderField("Location") ?: throw Erreur("Téléchargement : redirection sans adresse.")
                    urlCourante = validerUrlTelechargementMaj(cible, base = urlCourante)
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
                                        withContext(Dispatchers.Main) { progression(p) }
                                    }
                                }
                            }
                        }
                    }
                    if (longueurHttp > 0L && lu != longueurHttp) {
                        throw Erreur("Téléchargement interrompu avant la fin.")
                    }
                    verifierIntegriteApkMaj(fichier, v)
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
                verifierIntegriteApkMaj(apk, version)
            } else if (!apk.isFile || apk.length() <= 0L || !aSignatureApkValide(apk)) {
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
            throw Erreur("Installation impossible : ${e.message ?: "erreur inconnue"}", e)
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
