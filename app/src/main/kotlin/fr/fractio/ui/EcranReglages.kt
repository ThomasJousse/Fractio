package fr.fractio.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.BuildConfig
import fr.fractio.appli
import fr.fractio.donnees.ModeTheme

@Composable
fun EcranReglages(modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
    ) {
        Bandeau("Réglages", "Apparence, voix, batterie, sauvegarde", Washi.fujiPale, Modifier.fillMaxWidth())
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Contenu()
        }
    }
}

@Composable
private fun Contenu() {
    SectionApparence()
    SectionGps()
    SectionAnnonces()
    SectionBatterie()
    SectionAutorisations()
    SectionSanteConnect()
    SectionSauvegarde()
    SectionMiseAJour()
    Text(
        "Fractio ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SectionApparence() {
    val reglages = LocalContext.current.appli.reglages
    val mode by reglages.modeTheme.collectAsStateWithLifecycle()
    SectionReglages("Apparence") {
        Text(
            "Papier washi clair ou encre sumi sombre (plus doux pour courir de nuit).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(50),
            color = Washi.papierFonce,
        ) {
            Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (option in ModeTheme.entries) {
                    val actif = mode == option
                    Surface(
                        onClick = { reglages.changerModeTheme(option) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50),
                        color = if (actif) Washi.sumi else Color.Transparent,
                        contentColor = if (actif) Washi.papier else Washi.sumiDoux,
                    ) {
                        Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                            Text(option.libelle, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SectionReglages(titre: String, contenu: @Composable ColumnScope.() -> Unit) {
    val (icone, pale, vif) = when (titre) {
        "Apparence" -> Triple(Icons.Default.Edit, Washi.fujiPale, Washi.fujiFonce)
        "GPS & Boucles" -> Triple(Icons.Default.Place, Washi.mizuPale, Washi.mizuFonce)
        "Annonces" -> Triple(Icons.Default.Notifications, Washi.sakuraPale, Washi.ume)
        "Batterie" -> Triple(Icons.Default.Info, Washi.kuchinashiPale, Washi.kuchinashiFonce)
        "Autorisations" -> Triple(Icons.Default.Lock, Washi.mizuPale, Washi.mizuFonce)
        "Santé Connect" -> Triple(Icons.Default.Favorite, Washi.sangoPale, Washi.sangoFonce)
        "Sauvegarde" -> Triple(Icons.Default.Share, Washi.matchaPale, Washi.matchaFonce)
        else -> Triple(Icons.Default.Refresh, Washi.fujiPale, Washi.fujiFonce)
    }
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(pale), contentAlignment = Alignment.Center) {
                    Icon(icone, contentDescription = null, tint = vif, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(titre, style = MaterialTheme.typography.titleLarge)
            }
            contenu()
        }
    }
}

@Composable
internal fun EtatReglage(ok: Boolean, texteOk: String, texteKo: String) {
    Text(
        (if (ok) "✓ " else "✗ ") + (if (ok) texteOk else texteKo),
        color = if (ok) Washi.matchaFonce else Washi.sangoFonce,
        style = MaterialTheme.typography.bodyLarge,
    )
}

@SuppressLint("BatteryLife")
@Composable
private fun SectionBatterie() {
    val context = LocalContext.current
    val retour = compteurRetours()
    val exclue = remember(retour) { batterieExclue(context) }
    SectionReglages("Batterie") {
        EtatReglage(exclue, "Fractio n'est pas freinée par l'optimisation de batterie", "Android peut couper Fractio écran éteint")
        if (!exclue) {
            Button(onClick = { demanderExclusionBatterie(context) }) { Text("Ne pas optimiser Fractio") }
        }
        Text(
            "Sur OnePlus, vérifie aussi : Infos de l'appli › Batterie › « Autoriser l'activité en arrière-plan », " +
                "et que l'économiseur de batterie ne ferme pas Fractio.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = {
            ouvrir(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        }) { Text("Ouvrir les infos de l'appli") }
    }
}

@Composable
private fun SectionAutorisations() {
    val context = LocalContext.current
    val retour = compteurRetours()
    var demandes by remember { mutableIntStateOf(0) }
    val lanceur = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { demandes++ }
    val notifs = remember(retour, demandes) { notifsAutorisees(context) }
    val telephone = remember(retour, demandes) { autorisee(context, Manifest.permission.READ_PHONE_STATE) }
    SectionReglages("Autorisations") {
        EtatReglage(notifs, "Notifications autorisées", "Notifications refusées : la sortie peut être coupée")
        EtatReglage(telephone, "Appels détectés : annonces muettes pendant un appel", "Appels non détectés")
        if (!notifs || !telephone) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { lanceur.launch(autorisationsSortie()) }) { Text("Autoriser") }
                OutlinedButton(onClick = {
                    ouvrir(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                }) { Text("Réglages Android") }
            }
        }
    }
}

fun notifsAutorisees(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || autorisee(context, Manifest.permission.POST_NOTIFICATIONS)

fun autorisee(context: Context, permission: String): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && permission == "android.permission.POST_NOTIFICATIONS") return true
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

/** Autorisations utiles à la sortie : notification, appels, et localisation si boucle GPS. */
fun autorisationsSortie(avecGps: Boolean = false): Array<String> = buildList {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    add(Manifest.permission.READ_PHONE_STATE)
    if (avecGps) {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}.toTypedArray()

fun batterieExclue(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

@SuppressLint("BatteryLife")
fun demanderExclusionBatterie(context: Context) {
    val demande = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
    if (!ouvrir(context, demande)) ouvrir(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
}

fun ouvrir(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent)
    true
} catch (e: Exception) {
    Log.w(TAG_REGLAGES, "Impossible d'ouvrir l'écran système demandé.", e)
    false
}

internal const val TAG_REGLAGES = "FractioReglagesUi"
