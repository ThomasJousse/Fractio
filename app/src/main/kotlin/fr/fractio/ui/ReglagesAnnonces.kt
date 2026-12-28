package fr.fractio.ui

import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.appli
import fr.fractio.core.Allure
import fr.fractio.donnees.Reglages
import fr.fractio.sortie.LecteurAudio
import fr.fractio.sortie.SortieEnDirect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
