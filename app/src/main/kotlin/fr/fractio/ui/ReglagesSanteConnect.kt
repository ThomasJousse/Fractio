package fr.fractio.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.appli
import fr.fractio.sante.EtatPermissionsSanteConnect
import fr.fractio.sante.ResultatSyncSanteConnect
import fr.fractio.sante.StatutSdkSanteConnect
import fr.fractio.sante.SyncSanteConnect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Message court et clair destiné à l'utilisateur après une tentative d'envoi vers Santé Connect. */
internal fun messageResultatSanteConnect(
    resultat: ResultatSyncSanteConnect,
    avaitDistance: Boolean,
): String = when (resultat) {
    is ResultatSyncSanteConnect.Envoye -> when {
        resultat.avecDistance -> "Sortie et distance envoyées vers Santé Connect."
        avaitDistance -> "Sortie envoyée vers Santé Connect (distance non autorisée)."
        else -> "Sortie envoyée vers Santé Connect."
    }
    ResultatSyncSanteConnect.DureeInvalide -> "Impossible d'envoyer une sortie de durée nulle."
    ResultatSyncSanteConnect.Indisponible -> "Santé Connect n'est pas disponible sur cet appareil."
    ResultatSyncSanteConnect.MiseAJourRequise -> "Installe ou mets à jour Santé Connect depuis les Réglages."
    ResultatSyncSanteConnect.PermissionManquante -> "Autorise Fractio dans Santé Connect depuis les Réglages."
    is ResultatSyncSanteConnect.Erreur -> resultat.message
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SectionSanteConnect() {
    val context = LocalContext.current
    val reglages = context.appli.reglages
    val sync = context.appli.syncSanteConnect
    val active by reglages.syncSanteConnectActive.collectAsStateWithLifecycle()
    val retour = compteurRetours()
    var rafraichissement by remember { mutableIntStateOf(0) }
    var statutSdk by remember { mutableStateOf<StatutSdkSanteConnect?>(null) }
    var permissions by remember { mutableStateOf<EtatPermissionsSanteConnect?>(null) }
    var activationEnAttente by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(sync, retour, rafraichissement) {
        try {
            val statut = withContext(Dispatchers.IO) { sync.statutSdk() }
            statutSdk = statut
            permissions = if (statut == StatutSdkSanteConnect.DISPONIBLE) {
                withContext(Dispatchers.IO) { sync.etatPermissions() }
            } else {
                EtatPermissionsSanteConnect(exerciceAutorise = false, distanceAutorisee = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG_REGLAGES, "Impossible de vérifier Santé Connect (${e::class.simpleName})")
            statutSdk = StatutSdkSanteConnect.INDISPONIBLE
            permissions = EtatPermissionsSanteConnect(exerciceAutorise = false, distanceAutorisee = false)
            message = "Impossible de vérifier l'état de Santé Connect."
        }
    }

    val lanceurPermissions = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { accordees ->
        val exerciceOk = SyncSanteConnect.PERMISSION_ECRITURE_EXERCICE in accordees
        val distanceOk = SyncSanteConnect.PERMISSION_ECRITURE_DISTANCE in accordees
        permissions = EtatPermissionsSanteConnect(exerciceAutorise = exerciceOk, distanceAutorisee = distanceOk)
        val activerApres = activationEnAttente
        activationEnAttente = false
        if (activerApres) {
            if (exerciceOk) {
                reglages.changerSyncSanteConnectActive(true)
                message = if (distanceOk) {
                    "Synchronisation Santé Connect activée."
                } else {
                    "Synchronisation activée sans distance GPS (non autorisée)."
                }
            } else {
                reglages.changerSyncSanteConnectActive(false)
                message = "Autorisation d'écriture refusée : l'envoi automatique reste désactivé."
            }
        } else {
            message = when {
                exerciceOk && distanceOk -> null
                exerciceOk -> "Autorisation partielle : la distance GPS ne sera pas envoyée."
                else -> "Autorisation d'écriture non accordée."
            }
        }
        rafraichissement++
    }

    fun demanderAutorisations(activerSiAccorde: Boolean) {
        activationEnAttente = activerSiAccorde
        message = null
        try {
            lanceurPermissions.launch(SyncSanteConnect.PERMISSIONS_ECRITURE)
        } catch (e: Exception) {
            activationEnAttente = false
            Log.w(TAG_REGLAGES, "Impossible d'ouvrir les autorisations Santé Connect (${e::class.simpleName})")
            message = "Impossible d'ouvrir la demande d'autorisations Santé Connect."
        }
    }

    val statut = statutSdk
    val perms = permissions
    val interrupteurActivable = active || (statut == StatutSdkSanteConnect.DISPONIBLE && perms != null)

    SectionReglages("Santé Connect") {
        Text(
            "Envoi automatique à la fin de chaque sortie terminée (date, durée, titre et distance GPS si autorisée). " +
                "Fractio ne lit aucune donnée de santé et ce réglage reste local à l'appareil.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Envoi automatique", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (active) "Activé pour les sorties terminées" else "Désactivé par défaut",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = active,
                enabled = interrupteurActivable,
                onCheckedChange = { souhaiteActiver ->
                    if (!souhaiteActiver) {
                        activationEnAttente = false
                        reglages.changerSyncSanteConnectActive(false)
                        message = null
                    } else if (statut == StatutSdkSanteConnect.DISPONIBLE && perms?.exerciceAutorise == true) {
                        reglages.changerSyncSanteConnectActive(true)
                        message = if (perms.partielle) {
                            "Synchronisation activée sans distance GPS (non autorisée)."
                        } else {
                            null
                        }
                    } else if (statut == StatutSdkSanteConnect.DISPONIBLE) {
                        demanderAutorisations(activerSiAccorde = true)
                    } else {
                        message = "Santé Connect doit être disponible pour activer l'envoi automatique."
                    }
                },
                modifier = Modifier.semantics {
                    contentDescription = "Synchronisation automatique Santé Connect"
                },
            )
        }

        when (statut) {
            null -> Text(
                "Vérification de Santé Connect…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StatutSdkSanteConnect.INDISPONIBLE -> {
                EtatReglage(false, "", "Santé Connect n'est pas disponible sur cet appareil")
            }
            StatutSdkSanteConnect.MISE_A_JOUR_REQUISE -> {
                EtatReglage(false, "", "Santé Connect doit être installé ou mis à jour")
            }
            StatutSdkSanteConnect.DISPONIBLE -> when {
                perms == null -> Text(
                    "Vérification des autorisations…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                perms.toutesAutorisees -> {
                    EtatReglage(true, "Sorties et distance GPS autorisées", "")
                }
                perms.partielle -> {
                    EtatReglage(true, "Sorties autorisées (date, durée, titre)", "")
                    Text(
                        "! Distance GPS non autorisée : elle ne sera pas envoyée tant que tu ne l'autorises pas.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Washi.kuchinashiFonce,
                    )
                }
                else -> {
                    EtatReglage(
                        false,
                        "",
                        if (active) {
                            "Autorisation retirée : l'envoi automatique est en pause"
                        } else {
                            "Autorisation d'écriture requise pour envoyer tes sorties"
                        },
                    )
                }
            }
        }

        if (statut == StatutSdkSanteConnect.DISPONIBLE || statut == StatutSdkSanteConnect.MISE_A_JOUR_REQUISE) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    statut == StatutSdkSanteConnect.MISE_A_JOUR_REQUISE -> {
                        Button(onClick = {
                            if (!ouvrirInstallationSanteConnect(context)) {
                                message = "Impossible d'ouvrir le Play Store sur cet appareil."
                            }
                        }) { Text("Installer / mettre à jour") }
                    }
                    perms != null && !perms.toutesAutorisees -> {
                        Button(onClick = { demanderAutorisations(activerSiAccorde = false) }) {
                            Text(if (perms.partielle) "Autoriser la distance" else "Autoriser")
                        }
                    }
                }
                OutlinedButton(onClick = {
                    if (!ouvrirSanteConnect(context)) {
                        message = if (statut == StatutSdkSanteConnect.MISE_A_JOUR_REQUISE) {
                            "Installe ou mets à jour Santé Connect pour l'ouvrir."
                        } else {
                            "Impossible d'ouvrir Santé Connect sur cet appareil."
                        }
                    }
                }) { Text("Ouvrir Santé Connect") }
            }
        }

        message?.let { texte ->
            Text(
                texte,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun ouvrirSanteConnect(context: Context): Boolean =
    ouvrir(context, Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))

private fun ouvrirInstallationSanteConnect(context: Context): Boolean {
    val market = Intent(Intent.ACTION_VIEW, Uri.parse(URI_MARKET_SANTE_CONNECT))
    if (ouvrir(context, market)) return true
    val web = Intent(Intent.ACTION_VIEW, Uri.parse(URI_WEB_SANTE_CONNECT))
    return ouvrir(context, web)
}

private const val PAQUET_SANTE_CONNECT = "com.google.android.apps.healthdata"
private const val URI_MARKET_SANTE_CONNECT =
    "market://details?id=$PAQUET_SANTE_CONNECT&url=healthconnect%3A%2F%2Fonboarding"
private const val URI_WEB_SANTE_CONNECT =
    "https://play.google.com/store/apps/details?id=$PAQUET_SANTE_CONNECT"
