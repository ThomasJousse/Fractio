package fr.fractio.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import fr.fractio.BuildConfig
import fr.fractio.appli
import fr.fractio.core.Sauvegarde
import fr.fractio.maj.MiseAJour
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.LocalDate

private enum class ActionSauvegarde { EXPORT, IMPORT }

private enum class ActionMaj { INACTIF, RECHERCHE, TELECHARGEMENT, INSTALLATION }

@Composable
internal fun SectionSauvegarde() {
    val context = LocalContext.current
    val depot = context.appli.depot
    val reglages = context.appli.reglages
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var actionEnCours by remember { mutableStateOf<ActionSauvegarde?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) {
            actionEnCours = null
            return@rememberLauncherForActivityResult
        }
        actionEnCours = ActionSauvegarde.EXPORT
        message = null
        scope.launch {
            try {
                message = try {
                    val texte = depot.exporter(reglages)
                    withContext(Dispatchers.IO) {
                        val flux = context.contentResolver.openOutputStream(uri, "wt")
                            ?: throw IllegalStateException("Impossible d'ouvrir le fichier en écriture.")
                        flux.use { it.write(texte.toByteArray()) }
                    }
                    "Sauvegarde enregistrée."
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG_REGLAGES, "Échec de l'export de sauvegarde", e)
                    "Échec de l'export : impossible d'écrire le fichier."
                }
            } finally {
                actionEnCours = null
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            actionEnCours = null
            return@rememberLauncherForActivityResult
        }
        actionEnCours = ActionSauvegarde.IMPORT
        message = null
        scope.launch {
            try {
                message = try {
                    val texte = withContext(Dispatchers.IO) {
                        val flux = context.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("Impossible d'ouvrir le fichier en lecture.")
                        flux.use { lireTexteBorne(it, TAILLE_MAX_IMPORT_OCTETS) }
                    }
                    val r = depot.importer(texte, reglages)
                    val infoBoucles = if (r.bouclesFavoritesAjoutees.isNotEmpty()) {
                        ", ${r.bouclesFavoritesAjoutees.size} boucle(s) favorite(s) ajoutée(s)"
                    } else {
                        ""
                    }
                    "Import réussi : ${r.seancesAjoutees} séance(s) ajoutée(s), ${r.seancesRemplacees} remplacée(s), " +
                        "${r.sortiesAjoutees.size} sortie(s) ajoutée(s) au journal$infoBoucles."
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IllegalArgumentException) {
                    e.message
                } catch (e: Exception) {
                    Log.w(TAG_REGLAGES, "Échec de l'import de sauvegarde", e)
                    "Échec de l'import : impossible de lire le fichier."
                }
            } finally {
                actionEnCours = null
            }
        }
    }

    SectionReglages("Sauvegarde") {
        Text(
            "Séances et journal dans un fichier JSON. Choisis Drive dans le sélecteur pour l'y enregistrer directement.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = actionEnCours == null,
                onClick = {
                    if (actionEnCours != null) return@Button
                    actionEnCours = ActionSauvegarde.EXPORT
                    val d = LocalDate.now()
                    try {
                        exporter.launch(Sauvegarde.nomFichier(d.year, d.monthValue, d.dayOfMonth))
                    } catch (e: Exception) {
                        actionEnCours = null
                        Log.w(TAG_REGLAGES, "Impossible d'ouvrir le sélecteur d'export", e)
                        message = "Impossible d'ouvrir le sélecteur de fichier."
                    }
                },
            ) {
                if (actionEnCours == ActionSauvegarde.EXPORT) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Export…")
                } else {
                    Text("Exporter")
                }
            }
            OutlinedButton(
                enabled = actionEnCours == null,
                onClick = {
                    if (actionEnCours != null) return@OutlinedButton
                    actionEnCours = ActionSauvegarde.IMPORT
                    try {
                        importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                    } catch (e: Exception) {
                        actionEnCours = null
                        Log.w(TAG_REGLAGES, "Impossible d'ouvrir le sélecteur d'import", e)
                        message = "Impossible d'ouvrir le sélecteur de fichier."
                    }
                },
            ) {
                if (actionEnCours == ActionSauvegarde.IMPORT) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Import…")
                } else {
                    Text("Importer")
                }
            }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Text(
            "À l'import, une séance du même nom est remplacée ; le journal est fusionné sans doublons.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun SectionMiseAJour() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var etat by remember { mutableStateOf<String?>(null) }
    var disponible by remember { mutableStateOf<MiseAJour.Version?>(null) }
    var progression by remember { mutableStateOf<Float?>(null) }
    var actionMaj by remember { mutableStateOf(ActionMaj.INACTIF) }

    SectionReglages("Mise à jour") {
        Text("Version installée : ${BuildConfig.VERSION_NAME}")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                enabled = actionMaj == ActionMaj.INACTIF,
                onClick = {
                    if (actionMaj != ActionMaj.INACTIF) return@Button
                    val v = disponible
                    actionMaj = if (v == null) ActionMaj.RECHERCHE else ActionMaj.TELECHARGEMENT
                    scope.launch {
                        try {
                            if (v == null) {
                                etat = "Recherche…"
                                val derniere = MiseAJour.derniere()
                                if (MiseAJour.estPlusRecente(derniere)) {
                                    disponible = derniere
                                    etat = "Nouvelle version : ${derniere.nom}"
                                } else {
                                    etat = "Fractio est à jour."
                                }
                            } else {
                                if (!context.packageManager.canRequestPackageInstalls()) {
                                    etat = "Autorise Fractio à installer des applis, puis appuie à nouveau."
                                    ouvrir(
                                        context,
                                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
                                    )
                                    return@launch
                                }
                                progression = 0f
                                etat = "Téléchargement…"
                                val apk = MiseAJour.telecharger(context, v) { p -> progression = p }
                                actionMaj = ActionMaj.INSTALLATION
                                etat = "Installation…"
                                MiseAJour.installer(context, apk, v)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: MiseAJour.Erreur) {
                            etat = e.message
                        } catch (e: Exception) {
                            Log.w(TAG_REGLAGES, "Erreur réseau lors de la mise à jour", e)
                            etat = "Pas de connexion à GitHub : vérifie ta connexion internet."
                        } finally {
                            progression = null
                            actionMaj = ActionMaj.INACTIF
                        }
                    }
                },
            ) {
                when (actionMaj) {
                    ActionMaj.INACTIF -> Text(if (disponible == null) "Rechercher une mise à jour" else "Mettre à jour")
                    ActionMaj.RECHERCHE -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = LocalContentColor.current,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Recherche…")
                    }
                    ActionMaj.TELECHARGEMENT -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = LocalContentColor.current,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Téléchargement…")
                    }
                    ActionMaj.INSTALLATION -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = LocalContentColor.current,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Installation…")
                    }
                }
            }
        }
        progression?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
        etat?.let { Text(it) }
    }
}

private const val TAILLE_MAX_IMPORT_OCTETS = 10 * 1024 * 1024

internal fun lireTexteBorne(flux: InputStream, tailleMaxOctets: Int): String {
    val tampon = ByteArray(16 * 1024)
    val sortie = ByteArrayOutputStream()
    var total = 0
    while (true) {
        val n = flux.read(tampon)
        if (n < 0) break
        total += n
        if (total > tailleMaxOctets) {
            throw IllegalArgumentException("Ce fichier est trop volumineux pour être une sauvegarde Fractio.")
        }
        sortie.write(tampon, 0, n)
    }
    return sortie.toString(Charsets.UTF_8.name())
}
