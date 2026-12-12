package fr.fractio.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.fractio.core.Duree
import fr.fractio.core.EtapePlanifiee
import fr.fractio.core.Programme
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.sortie.SortieService

/**
 * Ce qu'on voit en allumant l'écran pendant la sortie. Visible par-dessus l'écran
 * de verrouillage ; l'écran s'éteint normalement.
 */
@Composable
fun EcranSortie(vue: SortieEnDirect.Vue, onFermer: () -> Unit) {
    val context = LocalContext.current
    val activite = context as? Activity

    DisposableEffect(activite) {
        activite?.setShowWhenLocked(true)
        onDispose { activite?.setShowWhenLocked(false) }
    }
    // Pendant la sortie, « retour » range l'appli sans rien arrêter.
    BackHandler {
        if (vue is SortieEnDirect.Vue.Finie) onFermer() else activite?.moveTaskToBack(true)
    }

    when (vue) {
        is SortieEnDirect.Vue.Aucune -> Unit
        is SortieEnDirect.Vue.Preparation -> Preparation(vue.nomSeance) { SortieService.arreter(context) }
        is SortieEnDirect.Vue.EnCours -> EnCours(vue) { SortieService.arreter(context) }
        is SortieEnDirect.Vue.Finie -> Finie(vue, onFermer)
    }
}

@Composable
private fun Preparation(nom: String, onArreter: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(nom, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text("Préparation de la voix…")
            Spacer(Modifier.weight(1f))
            BoutonMaintenir("Maintenir pour annuler", onArreter, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun EnCours(vue: SortieEnDirect.Vue.EnCours, onArreter: () -> Unit) {
    val etat = vue.etat
    val (fond, texte) = when (etat) {
        is Programme.Etat.EnCours -> etat.etape.allure.couleur to etat.etape.allure.couleurTexte
        else -> MaterialTheme.colorScheme.surface to MaterialTheme.colorScheme.onSurface
    }
    Box(Modifier.fillMaxSize().background(fond)) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(vue.nomSeance, color = texte.copy(alpha = 0.8f), style = MaterialTheme.typography.titleMedium)
            when (etat) {
                is Programme.Etat.CompteARebours -> CompteARebours(etat, vue.suivante, texte)
                is Programme.Etat.EnCours -> EtapeEnCours(etat, vue, texte)
                is Programme.Etat.Terminee -> Spacer(Modifier.weight(1f))
            }
            if (vue.enAppel) {
                Text(
                    "Appel en cours : sons coupés, le chrono continue",
                    color = texte,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            BoutonMaintenir(
                "Maintenir pour arrêter",
                onArreter,
                Modifier.fillMaxWidth(),
                fond = Color.Black.copy(alpha = 0.25f),
                remplissage = Color.Black,
                couleurTexte = texte,
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.CompteARebours(
    etat: Programme.Etat.CompteARebours,
    premiere: EtapePlanifiee?,
    texte: Color,
) {
    Spacer(Modifier.weight(1f))
    Text("Départ dans", color = texte, style = MaterialTheme.typography.headlineMedium)
    Text(
        "${(etat.restantMs + 999) / 1000}",
        color = texte,
        fontSize = 140.sp,
        fontWeight = FontWeight.Black,
    )
    premiere?.let {
        Text(
            "Puis ${it.partie.libelle.lowercase()} : ${it.allure.libelle} ${Duree.chrono(it.dureeSecondes)}",
            color = texte,
            style = MaterialTheme.typography.titleMedium,
        )
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.EtapeEnCours(
    etat: Programme.Etat.EnCours,
    vue: SortieEnDirect.Vue.EnCours,
    texte: Color,
) {
    val e = etat.etape
    Text(e.partie.libelle, color = texte, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Spacer(Modifier.weight(1f))
    Text(
        e.allure.libelle.uppercase(),
        color = texte,
        fontSize = 76.sp,
        lineHeight = 80.sp,
        fontWeight = FontWeight.Black,
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
    Text(
        Duree.chronoRestant(etat.restantEtapeMs),
        color = texte,
        fontSize = 96.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
    )
    e.position?.let {
        Text("${it.numero} / ${it.total}", color = texte, fontSize = 48.sp, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.weight(1f))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column {
            Text("Reste au total", color = texte.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
            Text(Duree.chronoRestant(etat.totalRestantMs), color = texte, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("Étape", color = texte.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
            Text("${e.index + 1} / ${vue.nombreEtapes}", color = texte, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
    }
    vue.suivante?.let {
        Text(
            "Ensuite : ${it.allure.libelle} ${Duree.chrono(it.dureeSecondes)}",
            color = texte,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun Finie(vue: SortieEnDirect.Vue.Finie, onFermer: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(vue.nomSeance, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                if (vue.terminee) "Séance terminée" else "Sortie arrêtée",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(16.dp))
            Text(Duree.chrono(vue.dureeSecondes), fontSize = 64.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            vue.etapeAtteinte?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(16.dp))
            Text("Notée au journal.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(32.dp))
            Button(onClick = onFermer) { Text("Fermer") }
        }
    }
}
