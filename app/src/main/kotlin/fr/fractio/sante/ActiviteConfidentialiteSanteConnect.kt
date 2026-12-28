package fr.fractio.sante

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.appli
import fr.fractio.donnees.ModeTheme
import fr.fractio.ui.Bandeau
import fr.fractio.ui.ThemeFractio
import fr.fractio.ui.Washi

/**
 * Écran dédié affiché à la demande de Santé Connect (Android ≤ 13 et Android 14+)
 * pour expliquer les autorisations d'écriture demandées par Fractio, sans perturber [fr.fractio.MainActivity].
 */
class ActiviteConfidentialiteSanteConnect : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val mode by appli.reglages.modeTheme.collectAsStateWithLifecycle()
            val sombre = when (mode) {
                ModeTheme.SYSTEME -> isSystemInDarkTheme()
                ModeTheme.CLAIR -> false
                ModeTheme.SOMBRE -> true
            }
            LaunchedEffect(sombre) {
                val style = if (sombre) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            ThemeFractio(sombre = sombre) {
                EcranConfidentialiteSanteConnect(onFermer = { finish() })
            }
        }
    }
}

@Composable
internal fun EcranConfidentialiteSanteConnect(onFermer: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { marges ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = marges.calculateBottomPadding()),
        ) {
            Bandeau(
                titre = "Santé Connect",
                sousTitre = "Comment Fractio utilise tes données",
                fond = Washi.mizuPale,
                modifier = Modifier.fillMaxWidth(),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CarteExplicationSante(
                    titre = "Écriture uniquement",
                    texte = "Fractio enregistre uniquement tes sorties de course à pied (date, durée et titre de la séance) et, si tu l'autorises, la distance mesurée par GPS.",
                )
                CarteExplicationSante(
                    titre = "Aucune lecture",
                    texte = "Fractio ne lit jamais tes autres données de santé ni les activités enregistrées par tes autres applications dans Santé Connect.",
                )
                CarteExplicationSante(
                    titre = "Contrôle total sur ton téléphone",
                    texte = "L'envoi est désactivé par défaut. Tu peux l'activer ou le couper à tout moment dans les Réglages de Fractio, ou révoquer l'accès directement dans Santé Connect. Aucune donnée n'est envoyée sur un serveur externe.",
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Button(
                    onClick = onFermer,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Text("Fermer", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun CarteExplicationSante(titre: String, texte: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                titre,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                texte,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
