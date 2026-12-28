package fr.fractio.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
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
import fr.fractio.maj.MiseAJour
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class ActionMaj { INACTIF, RECHERCHE, TELECHARGEMENT, INSTALLATION }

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
