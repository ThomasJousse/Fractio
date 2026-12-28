package fr.fractio.ui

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.fractio.appli
import fr.fractio.core.Duree
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ProfilVitesses
import fr.fractio.core.Seance
import fr.fractio.core.TypePartie
import fr.fractio.core.miseAPlat
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EcranEditeur(
    seanceId: String,
    ouverture: Int,
    onRetour: () -> Unit,
    onDemarrer: (Seance) -> Unit,
) {
    val appli = LocalContext.current.appli
    // Une clé par ouverture : rouvrir l'éditeur relit toujours la séance enregistrée.
    val vm: EditeurViewModel = viewModel(key = "editeur-$seanceId-$ouverture") { EditeurViewModel(appli, seanceId) }
    val seance by vm.seance.collectAsStateWithLifecycle()
    val chargee by vm.chargee.collectAsStateWithLifecycle()
    val erreur by vm.erreur.collectAsStateWithLifecycle()
    val profilVitesses by appli.reglages.profilVitesses.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val retour = {
        vm.quitter()
        onRetour()
    }

    if (chargee && seance == null && erreur == null) {
        LaunchedEffect(seanceId) { onRetour() }
        return
    }

    LaunchedEffect(erreur, seance != null) {
        val message = erreur ?: return@LaunchedEffect
        if (seance != null) {
            snackbar.showSnackbar(message)
            vm.effacerErreur()
        }
    }

    BackHandler(onBack = retour)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Séance") },
                navigationIcon = {
                    IconButton(onClick = retour) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    val s = seance
                    if (s != null) {
                        Button(
                            onClick = { vm.enregistrerPuis(onDemarrer) },
                            enabled = s.estJouable,
                            modifier = Modifier.padding(end = 8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Washi.sumi, contentColor = Washi.papier),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Text("Démarrer", Modifier.padding(start = 4.dp))
                        }
                    }
                },
            )
        },
    ) { marges ->
        val s = seance
        if (s == null) {
            if (!chargee) {
                IndicateurChargementDiscret(
                    texte = "Chargement de la séance…",
                    modifier = Modifier.fillMaxSize().padding(marges),
                )
            } else if (erreur != null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(marges)
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        erreur ?: "Impossible de charger cette séance.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(marges)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextField(
                value = s.nom,
                onValueChange = vm::renommer,
                label = { Text("Nom de la séance") },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge,
                shape = MaterialTheme.shapes.medium,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedLabelColor = Washi.ume,
                    cursorColor = Washi.ume,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Resume(s, profilVitesses)
            for (type in TypePartie.entries) {
                PartieEditeur(s, type, vm)
            }
            Spacer(Modifier.height(48.dp))
        }
    }
}

@Composable
private fun Resume(s: Seance, profilVitesses: ProfilVitesses) {
    val etapes = remember(s) { s.miseAPlat() }
    val distanceEstimeeMetres = remember(etapes, profilVitesses) {
        profilVitesses.distanceEstimeeMetres(etapes).roundToInt()
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = Washi.sakuraPale) {
        Box {
            Seigaiha(
                Modifier.matchParentSize(),
                fond = Washi.sakuraPale,
                trait = Washi.traitSeigaiha,
                rayon = 20.dp,
            )
            Column(
                Modifier
                    .background(
                        Brush.horizontalGradient(0f to Washi.sakuraPale, 0.6f to Washi.sakuraPale.copy(alpha = 0.9f), 1f to Washi.sakuraPale.copy(alpha = 0.4f)),
                    )
                    .padding(20.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Durée totale", style = MaterialTheme.typography.labelLarge, color = Washi.sumiDoux)
                    if (s.estJouable && distanceEstimeeMetres > 0) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Washi.papierClair.copy(alpha = 0.9f),
                        ) {
                            Text(
                                "~${GeometrieGps.formaterDistance(distanceEstimeeMetres)}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Washi.sumi,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(Duree.chrono(s.dureeTotaleSecondes), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (s.estJouable) "${s.nombreEtapesJouees} étapes" else "Ajoute au moins une étape",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (s.estJouable) Washi.sumiDoux else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Frise(etapes, hauteur = 22.dp)
            }
        }
    }
}
