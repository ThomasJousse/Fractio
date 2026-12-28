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
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.BuildConfig
import fr.fractio.appli
import fr.fractio.core.Allure
import fr.fractio.core.Sauvegarde
import fr.fractio.donnees.ModeTheme
import fr.fractio.donnees.Reglages
import fr.fractio.gps.CapteurGps
import fr.fractio.maj.MiseAJour
import fr.fractio.sortie.LecteurAudio
import fr.fractio.sortie.SortieEnDirect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale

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
    SectionSauvegarde()
    SectionMiseAJour()
    Text(
        "Fractio ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SectionGps() {
    val context = LocalContext.current
    val reglages = context.appli.reglages
    val vitesses by reglages.profilVitesses.collectAsStateWithLifecycle()
    val calibrationAuto by reglages.calibrationAuto.collectAsStateWithLifecycle()
    val domicile by reglages.domicile.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var messageDomicile by remember { mutableStateOf<String?>(null) }
    var cleOrs by remember { mutableStateOf(reglages.cleOrsSaisie) }
    var etatOrs by remember { mutableStateOf<String?>(null) }

    val demanderGps = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (CapteurGps.autorisationAccordee(context)) {
            scope.launch {
                messageDomicile = "Recherche GPS…"
                val pt = CapteurGps.positionActuelle(context)
                if (pt != null) {
                    reglages.enregistrerDomicile(pt)
                    messageDomicile = "Domicile enregistré."
                } else {
                    messageDomicile = "Position introuvable pour l'instant."
                }
            }
        }
    }

    Section("GPS & Boucles") {
        Text(
            "Vitesses estimées par allure pour tracer une boucle à la bonne distance :",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (a in Allure.entries) {
            val v = vitesses.vitesseKmh(a)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(a.couleurFoncee))
                Spacer(Modifier.width(10.dp))
                Text(a.libelle, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Surface(shape = RoundedCornerShape(50), color = Washi.papierFonce) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { reglages.changerVitesse(a, v - 0.5) },
                            modifier = Modifier.size(36.dp),
                        ) { Text("−", style = MaterialTheme.typography.titleMedium) }
                        Text(
                            String.format(Locale.FRANCE, "%.1f km/h", v),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        IconButton(
                            onClick = { reglages.changerVitesse(a, v + 0.5) },
                            modifier = Modifier.size(36.dp),
                        ) { Text("+", style = MaterialTheme.typography.titleMedium) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Calibration automatique", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Affine tes vitesses d'après tes vraies sorties GPS.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = calibrationAuto, onCheckedChange = reglages::changerCalibrationAuto)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Domicile (secours)", style = MaterialTheme.typography.titleSmall)
                Text(
                    domicile?.let { String.format(Locale.FRANCE, "%.4f, %.4f", it.lat, it.lon) }
                        ?: "Non défini (utilisé si le GPS capte mal en intérieur)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                if (CapteurGps.autorisationAccordee(context)) {
                    scope.launch {
                        messageDomicile = "Recherche GPS…"
                        val pt = CapteurGps.positionActuelle(context)
                        if (pt != null) {
                            reglages.enregistrerDomicile(pt)
                            messageDomicile = "Domicile enregistré."
                        } else {
                            messageDomicile = "Position introuvable pour l'instant."
                        }
                    }
                } else {
                    demanderGps.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                }
            }) { Text("Enregistrer ma position") }
            if (domicile != null) {
                TextButton(onClick = {
                    reglages.enregistrerDomicile(null)
                    messageDomicile = "Domicile effacé."
                }) { Text("Effacer") }
            }
        }
        messageDomicile?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Washi.sumiDoux) }
        OutlinedTextField(
            value = cleOrs,
            onValueChange = { cleOrs = it.trim() },
            label = { Text("Clé OpenRouteService (facultatif)") },
            placeholder = { Text(if (BuildConfig.CLE_ORS.isNotBlank()) "Clé intégrée utilisée" else "Routage OSM gratuit actif sans clé") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Sans clé, Fractio utilise déjà le routage piéton OpenStreetMap gratuit (Valhalla / OSRM).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = {
                etatOrs = try {
                    reglages.cleOrs = cleOrs
                    if (cleOrs.isBlank()) "Clé effacée." else "Clé enregistrée."
                } catch (_: IllegalStateException) {
                    "Impossible d'enregistrer la clé de façon sécurisée."
                }
            }) { Text("Enregistrer") }
        }
        etatOrs?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Washi.sumiDoux) }
    }
}

@Composable
private fun SectionApparence() {
    val reglages = LocalContext.current.appli.reglages
    val mode by reglages.modeTheme.collectAsStateWithLifecycle()
    Section("Apparence") {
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
private fun Section(titre: String, contenu: @Composable ColumnScope.() -> Unit) {
    val (icone, pale, vif) = when (titre) {
        "Apparence" -> Triple(Icons.Default.Edit, Washi.fujiPale, Washi.fujiFonce)
        "GPS & Boucles" -> Triple(Icons.Default.Place, Washi.mizuPale, Washi.mizuFonce)
        "Annonces" -> Triple(Icons.Default.Notifications, Washi.sakuraPale, Washi.ume)
        "Batterie" -> Triple(Icons.Default.Info, Washi.kuchinashiPale, Washi.kuchinashiFonce)
        "Autorisations" -> Triple(Icons.Default.Lock, Washi.mizuPale, Washi.mizuFonce)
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
private fun Etat(ok: Boolean, texteOk: String, texteKo: String) {
    Text(
        (if (ok) "✓ " else "✗ ") + (if (ok) texteOk else texteKo),
        color = if (ok) Washi.matchaFonce else Washi.sangoFonce,
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun SectionAnnonces() {
    val context = LocalContext.current
    val reglages = context.appli.reglages
    val volume by reglages.volume.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var lecteur by remember { mutableStateOf<LecteurAudio?>(null) }
    var voix by remember { mutableStateOf<Boolean?>(null) }
    var testEnCours by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { lecteur?.liberer() } }

    suspend fun obtenirLecteur(): LecteurAudio {
        lecteur?.let { return it }
        val l = LecteurAudio(context) { reglages.volume.value }
        lecteur = l
        l.preparer()
        voix = l.voixFrancaise
        return l
    }

    Section("Annonces") {
        Text("Volume des annonces et des sons : ${(volume * 100).toInt()} %")
        Slider(
            value = volume,
            onValueChange = reglages::changerVolume,
            valueRange = Reglages.VOLUME_MIN..1f,
            colors = SliderDefaults.colors(
                thumbColor = Washi.ume,
                activeTrackColor = if (Washi.estSombre) Washi.ume.copy(alpha = 0.65f) else Washi.sakura,
                inactiveTrackColor = Washi.sakuraPale,
            ),
        )
        Text(
            "Le volume général se règle avec les boutons du téléphone pendant la sortie.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = !SortieEnDirect.active && !testEnCours,
                onClick = {
                    testEnCours = true
                    scope.launch {
                        try {
                            val l = obtenirLecteur()
                            l.sequence(
                                listOf(
                                    LecteurAudio.Morceau.Parole("Corps de séance"),
                                    LecteurAudio.Morceau.Son(Allure.VITE),
                                    LecteurAudio.Morceau.Parole("Vite, 1 minute, 3 sur 6"),
                                ),
                            )
                            l.attendreSilence(10_000)
                            repeat(3) {
                                kotlinx.coroutines.delay(1000)
                                l.bip()
                            }
                        } finally {
                            testEnCours = false
                        }
                    }
                },
            ) { Text("Tester la voix") }
            OutlinedButton(
                enabled = !SortieEnDirect.active && !testEnCours,
                onClick = {
                    testEnCours = true
                    scope.launch {
                        try {
                            val l = obtenirLecteur()
                            for (a in Allure.entries) {
                                l.sequence(listOf(LecteurAudio.Morceau.Son(a), LecteurAudio.Morceau.Parole(a.libelle)))
                            }
                            l.attendreSilence(15_000)
                        } finally {
                            testEnCours = false
                        }
                    }
                },
            ) { Text("Écouter les 5 sons") }
        }
        when (voix) {
            true -> Etat(true, "Voix française disponible", "")
            false -> {
                Etat(false, "", "Voix française absente ou incomplète")
                TextButton(onClick = {
                    ouvrir(context, Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                }) { Text("Installer la voix française") }
            }
            null -> Unit
        }
    }
}

@SuppressLint("BatteryLife")
@Composable
private fun SectionBatterie() {
    val context = LocalContext.current
    val retour = compteurRetours()
    val exclue = remember(retour) { batterieExclue(context) }
    Section("Batterie") {
        Etat(exclue, "Fractio n'est pas freinée par l'optimisation de batterie", "Android peut couper Fractio écran éteint")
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
    Section("Autorisations") {
        Etat(notifs, "Notifications autorisées", "Notifications refusées : la sortie peut être coupée")
        Etat(telephone, "Appels détectés : annonces muettes pendant un appel", "Appels non détectés")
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

@Composable
private fun SectionSauvegarde() {
    val context = LocalContext.current
    val depot = context.appli.depot
    val reglages = context.appli.reglages
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = try {
                val texte = depot.exporter(reglages)
                withContext(Dispatchers.IO) {
                    val flux = context.contentResolver.openOutputStream(uri, "wt")
                        ?: throw IllegalStateException("Impossible d'ouvrir le fichier en écriture.")
                    flux.use { it.write(texte.toByteArray()) }
                }
                "Sauvegarde enregistrée."
            } catch (e: Exception) {
                "Échec de l'export : ${e.message}"
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = try {
                val texte = withContext(Dispatchers.IO) {
                    val flux = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Impossible d'ouvrir le fichier en lecture.")
                    flux.use { it.readBytes().decodeToString() }
                }
                val r = depot.importer(texte, reglages)
                "Import réussi : ${r.seancesAjoutees} séance(s) ajoutée(s), ${r.seancesRemplacees} remplacée(s), " +
                    "${r.sortiesAjoutees.size} sortie(s) ajoutée(s) au journal."
            } catch (e: IllegalArgumentException) {
                e.message
            } catch (e: Exception) {
                "Échec de l'import : ${e.message}"
            }
        }
    }

    Section("Sauvegarde") {
        Text(
            "Séances et journal dans un fichier JSON. Choisis Drive dans le sélecteur pour l'y enregistrer directement.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val d = LocalDate.now()
                exporter.launch(Sauvegarde.nomFichier(d.year, d.monthValue, d.dayOfMonth))
            }) { Text("Exporter") }
            OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }) {
                Text("Importer")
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
private fun SectionMiseAJour() {
    val context = LocalContext.current
    val reglages = context.appli.reglages
    val scope = rememberCoroutineScope()
    var jeton by remember { mutableStateOf(reglages.jetonSaisi) }
    var etat by remember { mutableStateOf<String?>(null) }
    var disponible by remember { mutableStateOf<MiseAJour.Version?>(null) }
    var progression by remember { mutableStateOf<Float?>(null) }

    Section("Mise à jour") {
        Text("Version installée : ${BuildConfig.VERSION_NAME}")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                enabled = progression == null,
                onClick = {
                    try {
                        reglages.jetonGithub = jeton
                    } catch (_: IllegalStateException) {
                        etat = "Impossible d'enregistrer le jeton de façon sécurisée."
                        return@Button
                    }
                    val v = disponible
                    scope.launch {
                        try {
                            if (v == null) {
                                etat = "Recherche…"
                                val derniere = MiseAJour.derniere(reglages.jetonGithub)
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
                                val apk = MiseAJour.telecharger(context, v, reglages.jetonGithub) { p -> progression = p }
                                etat = "Installation…"
                                MiseAJour.installer(context, apk, v)
                            }
                        } catch (e: MiseAJour.Erreur) {
                            etat = e.message
                        } catch (e: Exception) {
                            etat = "Pas de connexion à GitHub (${e.javaClass.simpleName})."
                        } finally {
                            progression = null
                        }
                    }
                },
            ) { Text(if (disponible == null) "Rechercher une mise à jour" else "Mettre à jour") }
        }
        progression?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
        etat?.let { Text(it) }
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = jeton,
            onValueChange = { jeton = it.trim() },
            label = { Text("Jeton GitHub (lecture seule)") },
            placeholder = { Text(if (BuildConfig.JETON_GITHUB.isNotBlank()) "Jeton intégré utilisé" else "github_pat_…") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Le dépôt étant privé, il faut un jeton « fine-grained » limité au dépôt fractio, droit Contents en lecture.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = {
                etat = try {
                    reglages.jetonGithub = jeton
                    if (jeton.isBlank()) "Jeton effacé." else "Jeton enregistré."
                } catch (_: IllegalStateException) {
                    "Impossible d'enregistrer le jeton de façon sécurisée."
                }
            }) { Text("Enregistrer") }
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
    false
}
