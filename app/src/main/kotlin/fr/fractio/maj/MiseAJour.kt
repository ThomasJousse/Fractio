package fr.fractio.maj

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import fr.fractio.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Mise à jour en une touche : lit la dernière Release du dépôt GitHub privé,
 * télécharge l'APK et lance l'installation Android.
 */
object MiseAJour {

    data class Version(val code: Int, val nom: String, val urlApk: String, val taille: Long)

    class Erreur(message: String) : Exception(message)

    private val json = Json { ignoreUnknownKeys = true }

    /** Dernière version publiée. */
    suspend fun derniere(jeton: String): Version = withContext(Dispatchers.IO) {
        val conn = ouvrir("https://api.github.com/repos/${BuildConfig.DEPOT_GITHUB}/releases/latest", jeton)
        try {
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            val code = conn.responseCode
            when (code) {
                200 -> Unit
                401 -> throw Erreur("Jeton GitHub refusé : vérifie-le dans Réglages.")
                404 -> throw Erreur(
                    if (jeton.isBlank()) "Dépôt privé : saisis un jeton GitHub en lecture seule dans Réglages."
                    else "Aucune version publiée trouvée (ou jeton sans accès au dépôt).",
                )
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
        val urlApk = apk["url"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: throw Erreur("Lien de téléchargement absent dans la version $tag.")
        return Version(
            code = numero,
            nom = release["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: tag,
            urlApk = urlApk,
            taille = apk["size"]?.jsonPrimitive?.long ?: 0L,
        )
    }

    fun estPlusRecente(v: Version, codeCourant: Int = BuildConfig.VERSION_CODE) = v.code > codeCourant

    /** Télécharge l'APK dans le cache de l'appli, avec notification par palier de 1 %. */
    suspend fun telecharger(context: Context, v: Version, jeton: String, progression: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            var conn = ouvrir(v.urlApk, jeton)
            try {
                conn.setRequestProperty("Accept", "application/octet-stream")
                conn.instanceFollowRedirects = false
                var redirections = 0
                // GitHub renvoie vers un lien signé d'un autre domaine : on le suit sans le jeton.
                while (conn.responseCode in 300..399 && redirections < 5) {
                    val cible = conn.getHeaderField("Location") ?: throw Erreur("Téléchargement : redirection sans adresse.")
                    conn.disconnect()
                    conn = (URL(cible).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        instanceFollowRedirects = false
                    }
                    redirections++
                }
                if (conn.responseCode != 200) throw Erreur("Téléchargement : GitHub a répondu ${conn.responseCode}.")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: v.taille
                val dossier = File(context.cacheDir, "maj").apply { mkdirs() }
                dossier.listFiles()?.forEach { it.delete() }
                val fichier = File(dossier, "fractio-${v.code}.apk")
                conn.inputStream.use { entree ->
                    fichier.outputStream().use { sortie ->
                        val tampon = ByteArray(64 * 1024)
                        var lu = 0L
                        var dernierPourcent = -1
                        while (true) {
                            val n = entree.read(tampon)
                            if (n < 0) break
                            sortie.write(tampon, 0, n)
                            lu += n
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
                fichier
            } finally {
                conn.disconnect()
            }
        }

    /** Remet l'APK à l'installateur Android, qui demande confirmation. */
    suspend fun installer(context: Context, apk: File) = withContext(Dispatchers.IO) {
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
        } catch (e: IOException) {
            installateur.abandonSession(id)
            throw Erreur("Installation impossible : ${e.message}")
        }
    }

    private fun ouvrir(url: String, jeton: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "Fractio-Android")
            if (jeton.isNotBlank()) setRequestProperty("Authorization", "Bearer $jeton")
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
