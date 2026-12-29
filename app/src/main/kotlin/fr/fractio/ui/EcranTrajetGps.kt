package fr.fractio.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.fractio.appli
import fr.fractio.gps.CapteurGps

/**
 * Écran « Partir d'un trajet GPS » (étape 1 : choix du Départ, de la Destination,
 * prévisualisation sur la carte et rallonge optionnelle ±500 m).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EcranTrajetGps(
    ouverture: Int = 0,
    onRetour: () -> Unit,
    vm: TrajetGpsViewModel? = null,
) {
    val context = LocalContext.current
    val appli = context.appli
    val viewModel = vm ?: viewModel(key = "trajet-gps-$ouverture") {
        TrajetGpsViewModel(appli)
    }
    val etat by viewModel.etat.collectAsStateWithLifecycle()
    var afficherCarteSansGps by rememberSaveable { mutableStateOf(false) }
    var cibleApresAutorisationGps by remember { mutableStateOf<ChampTrajet?>(null) }

    val demanderGps = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val accordee = CapteurGps.autorisationAccordee(context)
        val cible = cibleApresAutorisationGps
        cibleApresAutorisationGps = null
        viewModel.mettreAJourPermissionGps(accordee, cibleSiAccordee = cible)
    }

    val lancerDemandeGps: (ChampTrajet?) -> Unit = { cible ->
        cibleApresAutorisationGps = cible
        demanderGps.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
        )
    }

    BackHandler(onBack = onRetour)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Column {
                        Text("Partir d'un trajet GPS", maxLines = 1)
                        Text(
                            "Choisis ton parcours de départ à destination",
                            style = MaterialTheme.typography.bodySmall,
                            color = Washi.sumiDoux,
                            maxLines = 1,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onRetour) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
            )
        },
    ) { marges ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(marges)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PanneauSaisieTrajet(
                etat = etat,
                onSelectionnerChamp = viewModel::selectionnerChampActif,
                onModifierTexte = viewModel::modifierTexte,
                onEffacerChamp = viewModel::effacerChamp,
                onInverser = viewModel::inverserDepartDestination,
                onMaPosition = {
                    if (etat.permissionGps) {
                        viewModel.utiliserMaPosition(etat.champActif)
                    } else {
                        lancerDemandeGps(etat.champActif)
                    }
                },
                onDomicile = { viewModel.utiliserDomicile(etat.champActif) },
                onSelectionnerLieu = viewModel::selectionnerLieu,
                onRelancerRecherche = viewModel::relancerRecherche,
            )

            ZoneCarteTrajet(
                etat = etat,
                afficherCarteSansGps = afficherCarteSansGps,
                onAfficherCarteSansGps = { afficherCarteSansGps = true },
                onDemanderGps = { lancerDemandeGps(null) },
                onAppuiCarte = viewModel::poserPointSurCarte,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )

            PanneauResultatEtRallonge(
                etat = etat,
                onAjusterRallonge = viewModel::ajusterRallonge,
                onAutreDetour = viewModel::autreDetour,
                onReessayer = viewModel::reessayerCalculTrajet,
            )
        }
    }
}
