package fr.fractio.gps

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import fr.fractio.core.ExportGpx
import fr.fractio.core.Sortie
import java.io.File

/** Génère un fichier `.gpx` dans le cache applicatif et ouvre le partage Android standard. */
object PartageGpx {

    private const val TAG = "FractioPartageGpx"
    private const val DOSSIER_CACHE = "gpx"
    private const val MIME_GPX = "application/gpx+xml"
    private const val MAX_FICHIERS_CACHE = 20

    /** Écrit le fichier GPX de la sortie dans `cacheDir/gpx/` et nettoie les anciens exports. */
    fun ecrireFichierCache(context: Context, sortie: Sortie): File {
        val contenu = ExportGpx.generer(sortie)
        val dossier = File(context.cacheDir, DOSSIER_CACHE).apply { mkdirs() }
        nettoyerAnciensFichiers(dossier)
        val fichier = File(dossier, ExportGpx.nomFichier(sortie))
        fichier.writeText(contenu, Charsets.UTF_8)
        return fichier
    }

    /** Prépare l'Intent de partage Android (sélection d'application) avec accès en lecture sécurisé. */
    fun preparerIntentPartage(
        context: Context,
        sortie: Sortie,
        resoudreUri: (Context, String, File) -> Uri = FileProvider::getUriForFile,
    ): Pair<File, Intent> {
        val fichier = ecrireFichierCache(context, sortie)
        val uri = resoudreUri(context, "${context.packageName}.fichiers", fichier)
        val envoi = Intent(Intent.ACTION_SEND).apply {
            type = MIME_GPX
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, sortie.nomSeance)
            clipData = ClipData.newRawUri(fichier.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val selecteur = Intent.createChooser(envoi, "Exporter en GPX").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return fichier to selecteur
    }

    /** Partage la sortie en GPX via la feuille de partage Android standard. */
    fun partager(context: Context, sortie: Sortie): Result<File> = try {
        val (fichier, intent) = preparerIntentPartage(context, sortie)
        if (context !is android.app.Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        Result.success(fichier)
    } catch (e: Exception) {
        Log.w(TAG, "Échec du partage GPX pour la sortie ${sortie.id}", e)
        Result.failure(
            IllegalStateException("Impossible d'exporter le fichier GPX pour cette sortie.", e),
        )
    }

    private fun nettoyerAnciensFichiers(dossier: File) {
        val fichiers = dossier.listFiles()?.filter { it.isFile } ?: return
        if (fichiers.size < MAX_FICHIERS_CACHE) return
        fichiers.sortedByDescending { it.lastModified() }
            .drop(MAX_FICHIERS_CACHE - 1)
            .forEach { it.delete() }
    }
}
