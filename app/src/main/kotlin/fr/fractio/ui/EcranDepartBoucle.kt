package fr.fractio.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.fractio.appli
import fr.fractio.core.BouclesFavorites
import fr.fractio.core.Duree
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.Seance
import fr.fractio.gps.CapteurGps

/**
 * Écran rapide de préparation avant le départ : localise le coureur (ou utilise le Domicile
 * enregistré), trace une boucle adaptée à la durée de la séance et permet de varier le parcours
 * ou de partir sans GPS.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EcranDepartBoucle(
    seanceId: String,
    ouverture: Int = 0,
    onRetour: () -> Unit,
    onLancer: (Seance, ParcoursBoucle?) -> Unit,
    vm: DepartBoucleViewModel? = null,
) {
    val context = LocalContext.current
    val appli = context.appli
    val viewModel = vm ?: viewModel(key = "depart-boucle-$seanceId-$ouverture") {
        DepartBoucleViewModel(appli, seanceId)
    }
    val etat by viewModel.etat.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var afficherFavoris by remember { mutableStateOf(false) }
    var afficherEnregistrer by remember { mutableStateOf(false) }

    LaunchedEffect(etat.messageInfo) {
        val msg = etat.messageInfo ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        viewModel.effacerMessageInfo()
    }

    if (etat.chargee && etat.seance == null) {
        LaunchedEffect(seanceId) { onRetour() }
        return
    }

    val demanderGps = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.mettreAJourPermissionGps(CapteurGps.autorisationAccordee(context))
    }

    BackHandler(onBack = onRetour)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Column {
                        Text(etat.seance?.nom ?: "Préparer la sortie", maxLines = 1)
                        etat.seance?.let {
                            Text(
                                "${Duree.courte(it.dureeTotaleSecondes)} · cible ~${GeometrieGps.formaterDistance(etat.distanceCibleMetres.toInt())}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Washi.sumiDoux,
                            )
                        }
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
        val seance = etat.seance ?: return@Scaffold
        Column(
            Modifier
                .fillMaxSize()
                .padding(marges)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ZoneCarteDepart(
                etat = etat,
                onDemanderGps = {
                    demanderGps.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                },
                onOuvrirFavoris = { afficherFavoris = true },
                onAppuiCarte = viewModel::ajouterPointPassage,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )

            if (etat.bouclesFavorites.isNotEmpty()) {
                BarreBouclesFavorites(
                    nombre = etat.bouclesFavorites.size,
                    boucleActive = etat.boucleFavoriteActive,
                    onOuvrirListe = { afficherFavoris = true },
                )
            }

            if (etat.permissionGps || etat.domicile != null || etat.depart != null || etat.pointsPassage.isNotEmpty()) {
                PanneauPilotageBoucle(
                    etat = etat,
                    onChoisirCap = viewModel::choisirCap,
                    onInverserSens = viewModel::inverserSens,
                    onAjusterDistance = viewModel::ajusterDistance,
                    onRetirerDernierPoint = viewModel::retirerDernierPointPassage,
                    onEffacerPoints = viewModel::effacerPointsPassage,
                )
            }

            BandeauResultatBoucle(
                etat = etat,
                onAutreBoucle = { viewModel.calculerBoucle(nouveauCap = true) },
                onEnregistrerBoucle = { afficherEnregistrer = true },
                onOuvrirFavoris = { afficherFavoris = true },
            )

            Button(
                onClick = { onLancer(seance, etat.parcours) },
                enabled = etat.parcours != null && etat.chargement == null,
                colors = ButtonDefaults.buttonColors(containerColor = Washi.sumi, contentColor = Washi.papier),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Démarrer avec boucle GPS", style = MaterialTheme.typography.titleMedium)
            }

            TextButton(
                onClick = { onLancer(seance, null) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Démarrer sans GPS", color = Washi.sumiDoux)
            }
        }
    }

    if (afficherEnregistrer) {
        etat.parcours?.let { parcours ->
            DialogueEnregistrerBoucle(
                nomInitial = BouclesFavorites.nomParDefaut(parcours, etat.seance?.nom),
                distanceMetres = parcours.distanceTotaleMetres,
                onConfirmer = { nom ->
                    viewModel.enregistrerBoucleCourante(nom)
                    afficherEnregistrer = false
                },
                onFermer = { afficherEnregistrer = false },
            )
        }
    }

    if (afficherFavoris) {
        DialogueChoisirBoucleFavorite(
            boucles = etat.bouclesFavorites,
            activeId = etat.boucleFavoriteActiveId,
            onSelectionner = viewModel::selectionnerBoucleFavorite,
            onSupprimer = { viewModel.supprimerBoucleFavorite(it.id) },
            onFermer = { afficherFavoris = false },
        )
    }
}
