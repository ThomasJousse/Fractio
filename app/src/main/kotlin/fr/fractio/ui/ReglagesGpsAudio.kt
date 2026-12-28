package fr.fractio.ui

import android.Manifest
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.BuildConfig
import fr.fractio.appli
import fr.fractio.core.Allure
import fr.fractio.donnees.Reglages
import fr.fractio.gps.CapteurGps
import fr.fractio.sortie.LecteurAudio
import fr.fractio.sortie.SortieEnDirect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
internal fun SectionGps() {
    val context = LocalContext.current
    val reglages = context.appli.reglages
    val vitesses by reglages.profilVitesses.collectAsStateWithLifecycle()
    val calibrationAuto by reglages.calibrationAuto.collectAsStateWithLifecycle()
    val domicile by reglages.domicile.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var messageDomicile by remember { mutableStateOf<String?>(null) }
    var rechercheDomicileEnCours by remember { mutableStateOf(false) }
    var enAttenteAutorisationGps by remember { mutableStateOf(false) }
    val domicileOccupe = rechercheDomicileEnCours || enAttenteAutorisationGps
    var cleOrs by remember { mutableStateOf(reglages.cleOrsSaisie) }
    var etatOrs by remember { mutableStateOf<String?>(null) }

    fun enregistrerPosition() {
        if (rechercheDomicileEnCours) return
        rechercheDomicileEnCours = true
        messageDomicile = "Recherche GPS…"
        scope.launch {
            try {
                val pt = CapteurGps.positionActuelle(context)
                if (pt != null) {
                    reglages.enregistrerDomicile(pt)
                    messageDomicile = "Domicile enregistré."
                } else {
                    messageDomicile = "Position introuvable pour l'instant."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG_REGLAGES, "Échec de la récupération de la position domicile", e)
                messageDomicile = "Impossible de récupérer ta position GPS."
            } finally {
                rechercheDomicileEnCours = false
            }
        }
    }

    val demanderGps = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        enAttenteAutorisationGps = false
        if (CapteurGps.autorisationAccordee(context)) {
            enregistrerPosition()
        } else {
            messageDomicile = "Autorisation de localisation refusée. Active-la pour enregistrer ton domicile."
        }
    }

    SectionReglages("GPS & Boucles") {
        Text(
            "Vitesses estimées par allure pour tracer une boucle à la bonne distance :",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (a in Allure.entries) {
            val v = vitesses.vitesseKmh(a)
            val libelleMin = a.libelle.lowercase(Locale.FRANCE)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(a.couleurFoncee))
                Spacer(Modifier.width(10.dp))
                Text(a.libelle, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Surface(shape = RoundedCornerShape(50), color = Washi.papierFonce) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { reglages.changerVitesse(a, v - 0.5) },
                            modifier = Modifier
                                .size(48.dp)
                                .semantics { contentDescription = "Diminuer la vitesse de $libelleMin" },
                        ) {
                            Text(
                                "−",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        }
                        Text(
                            String.format(Locale.FRANCE, "%.1f km/h", v),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        IconButton(
                            onClick = { reglages.changerVitesse(a, v + 0.5) },
                            modifier = Modifier
                                .size(48.dp)
                                .semantics { contentDescription = "Augmenter la vitesse de $libelleMin" },
                        ) {
                            Text(
                                "+",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        }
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
            OutlinedButton(
                enabled = !domicileOccupe,
                onClick = {
                    if (domicileOccupe) return@OutlinedButton
                    if (CapteurGps.autorisationAccordee(context)) {
                        enregistrerPosition()
                    } else {
                        enAttenteAutorisationGps = true
                        try {
                            demanderGps.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ),
                            )
                        } catch (e: Exception) {
                            enAttenteAutorisationGps = false
                            Log.w(TAG_REGLAGES, "Échec de la demande de localisation", e)
                            messageDomicile = "Impossible de demander l'autorisation de localisation."
                        }
                    }
                },
            ) {
                if (domicileOccupe) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Recherche GPS…")
                } else {
                    Text("Enregistrer ma position")
                }
            }
            if (domicile != null) {
                TextButton(
                    enabled = !domicileOccupe,
                    onClick = {
                        reglages.enregistrerDomicile(null)
                        messageDomicile = "Domicile effacé."
                    },
                ) { Text("Effacer") }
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
internal fun SectionAnnonces() {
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

    SectionReglages("Annonces") {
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
                                delay(1000)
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
            true -> EtatReglage(true, "Voix française disponible", "")
            false -> {
                EtatReglage(false, "", "Voix française absente ou incomplète")
                TextButton(onClick = {
                    ouvrir(context, Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                }) { Text("Installer la voix française") }
            }
            null -> Unit
        }
    }
}
