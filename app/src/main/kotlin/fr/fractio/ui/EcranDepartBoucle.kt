package fr.fractio.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import fr.fractio.gps.CarteBoucle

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
) {
    val context = LocalContext.current
    val appli = context.appli
    val vm: DepartBoucleViewModel = viewModel(key = "depart-boucle-$seanceId-$ouverture") {
        DepartBoucleViewModel(appli, seanceId)
    }
    val etat by vm.etat.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var afficherFavoris by remember { mutableStateOf(false) }
    var afficherEnregistrer by remember { mutableStateOf(false) }

    LaunchedEffect(etat.messageInfo) {
        val msg = etat.messageInfo ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        vm.effacerMessageInfo()
    }

    if (etat.chargee && etat.seance == null) {
        LaunchedEffect(seanceId) { onRetour() }
        return
    }

    val demanderGps = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.mettreAJourPermissionGps(CapteurGps.autorisationAccordee(context))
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
                modifier = Modifier.fillMaxWidth().weight(1f),
            )

            if (etat.bouclesFavorites.isNotEmpty()) {
                BarreBouclesFavorites(
                    nombre = etat.bouclesFavorites.size,
                    boucleActive = etat.boucleFavoriteActive,
                    onOuvrirListe = { afficherFavoris = true },
                )
            }

            if (etat.permissionGps || etat.domicile != null) {
                PanneauPilotageBoucle(
                    etat = etat,
                    onChoisirCap = vm::choisirCap,
                    onInverserSens = vm::inverserSens,
                    onAjusterDistance = vm::ajusterDistance,
                )
            }

            BandeauResultatBoucle(
                etat = etat,
                onAutreBoucle = { vm.calculerBoucle(nouveauCap = true) },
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
                    vm.enregistrerBoucleCourante(nom)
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
            onSelectionner = vm::selectionnerBoucleFavorite,
            onSupprimer = { vm.supprimerBoucleFavorite(it.id) },
            onFermer = { afficherFavoris = false },
        )
    }
}

@Composable
private fun ZoneCarteDepart(
    etat: EtatDepartBoucle,
    onDemanderGps: () -> Unit,
    onOuvrirFavoris: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.large)) {
            if (!etat.permissionGps && etat.domicile == null && etat.parcours == null) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        Icons.Default.Place,
                        contentDescription = null,
                        tint = Washi.mizuFonce,
                        modifier = Modifier.size(44.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Autorise la localisation pour tracer une boucle depuis ta porte",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "La position reste uniquement sur ton téléphone. Tu peux aussi lancer sans GPS.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Washi.sumiDoux,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onDemanderGps) { Text("Autoriser le GPS") }
                    if (etat.bouclesFavorites.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onOuvrirFavoris) {
                            Text("Utiliser une boucle hors-ligne")
                        }
                    }
                }
            } else {
                CarteBoucle(parcours = etat.parcours, position = etat.depart, modifier = Modifier.fillMaxSize())
                if (etat.boucleFavoriteActive != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Washi.sakuraPale.copy(alpha = 0.94f),
                        modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                    ) {
                        Text(
                            "Hors-ligne : ${etat.boucleFavoriteActive!!.nom}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Washi.ume,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                } else if (etat.utiliseDomicile) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Washi.papierClair.copy(alpha = 0.92f),
                        modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                    ) {
                        Text(
                            "Départ : Domicile",
                            style = MaterialTheme.typography.labelMedium,
                            color = Washi.sumi,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                etat.chargement?.let { msg ->
                    Box(
                        Modifier.fillMaxSize().background(Washi.papier.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = Washi.ume,
                                trackColor = Washi.sakuraPale,
                                strokeCap = StrokeCap.Round,
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(msg, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BandeauResultatBoucle(
    etat: EtatDepartBoucle,
    onAutreBoucle: () -> Unit,
    onEnregistrerBoucle: () -> Unit,
    onOuvrirFavoris: () -> Unit,
) {
    val parcours = etat.parcours
    if (parcours != null) {
        val estFavorite = etat.boucleFavoriteActive != null
        Surface(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = Washi.matchaPale,
        ) {
            Row(
                Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Boucle de ${GeometrieGps.formaterDistance(parcours.distanceTotaleMetres)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        if (estFavorite) {
                            "Enregistrée hors-ligne · ${parcours.instructions.size} repères"
                        } else {
                            "${parcours.instructions.size} repères · guidage vocal avec noms de rues"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Washi.sumiDoux,
                    )
                }
                IconButton(
                    enabled = etat.chargement == null && !estFavorite,
                    onClick = onEnregistrerBoucle,
                ) {
                    Icon(
                        imageVector = if (estFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (estFavorite) "Boucle déjà enregistrée" else "Enregistrer cette boucle",
                        tint = if (estFavorite) Washi.ume else Washi.sumi,
                    )
                }
                OutlinedButton(
                    enabled = etat.chargement == null,
                    onClick = onAutreBoucle,
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Autre")
                }
            }
        }
    } else {
        etat.erreur?.let { msg ->
            Surface(
                Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = Washi.sangoPale,
            ) {
                Column(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = Washi.sumi,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        if (etat.bouclesFavorites.isNotEmpty()) {
                            TextButton(onClick = onOuvrirFavoris) { Text("Boucles hors-ligne") }
                        }
                        TextButton(onClick = onAutreBoucle) { Text("Réessayer") }
                    }
                }
            }
        }
    }
}
