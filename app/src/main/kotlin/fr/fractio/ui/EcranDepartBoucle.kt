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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import fr.fractio.appli
import fr.fractio.core.Duree
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Seance
import fr.fractio.core.miseAPlat
import fr.fractio.gps.CapteurGps
import fr.fractio.gps.CarteBoucle
import fr.fractio.gps.RouteurBoucle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Écran rapide de préparation avant le départ : localise le coureur (ou utilise le Domicile
 * enregistré), trace une boucle adaptée à la durée de la séance et permet de varier le parcours
 * ou de partir sans GPS.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EcranDepartBoucle(
    seanceId: String,
    onRetour: () -> Unit,
    onLancer: (Seance, ParcoursBoucle?) -> Unit,
) {
    val context = LocalContext.current
    val depot = context.appli.depot
    val reglages = context.appli.reglages
    val vitesses by reglages.profilVitesses.collectAsStateWithLifecycle()
    val domicile by reglages.domicile.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var seance by remember(seanceId) { mutableStateOf<Seance?>(null) }
    var chargee by remember(seanceId) { mutableStateOf(false) }
    var permissionGps by remember { mutableStateOf(CapteurGps.autorisationAccordee(context)) }
    var depart by remember { mutableStateOf<PointGps?>(null) }
    var utiliseDomicile by remember { mutableStateOf(false) }
    var parcours by remember { mutableStateOf<ParcoursBoucle?>(null) }
    var chargement by remember { mutableStateOf<String?>(null) }
    var erreur by remember { mutableStateOf<String?>(null) }
    var tirage by remember { mutableIntStateOf(0) }
    var jobCalcul by remember { mutableStateOf<Job?>(null) }
    var requeteId by remember { mutableIntStateOf(0) }

    LaunchedEffect(seanceId) {
        seance = depot.seance(seanceId)
        chargee = true
    }
    if (chargee && seance == null) {
        LaunchedEffect(seanceId) { onRetour() }
        return
    }

    val etapes = remember(seance) { seance?.miseAPlat().orEmpty() }
    val distanceCible = remember(etapes, vitesses) { vitesses.distanceEstimeeMetres(etapes) }

    val demanderGps = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionGps = CapteurGps.autorisationAccordee(context)
        tirage++
    }

    fun calculerBoucle(nouveauCap: Boolean) {
        val s = seance ?: return
        jobCalcul?.cancel()
        val id = ++requeteId
        jobCalcul = scope.launch {
            erreur = null
            if (!permissionGps && domicile == null) {
                chargement = null
                return@launch
            }
            val origine = depart ?: run {
                chargement = "Recherche de ta position GPS…"
                val gps = if (permissionGps) CapteurGps.positionActuelle(context) else null
                val dom = domicile
                when {
                    gps != null -> {
                        utiliseDomicile = false
                        gps
                    }
                    dom != null -> {
                        utiliseDomicile = true
                        dom
                    }
                    else -> {
                        if (id == requeteId) {
                            chargement = null
                            erreur = "Position GPS introuvable (essaie près d'une fenêtre ou enregistre ton domicile dans Réglages)."
                        }
                        return@launch
                    }
                }.also { depart = it }
            }
            val indexCap = if (nouveauCap) {
                (reglages.indexCapBoucle + 1).also { reglages.indexCapBoucle = it }
            } else {
                reglages.indexCapBoucle
            }
            chargement = "Tracé de ta boucle (~${GeometrieGps.formaterDistance(distanceCible.toInt())})…"
            try {
                val resultat = RouteurBoucle.genererBoucle(
                    depart = origine,
                    distanceCibleMetres = distanceCible,
                    indexCap = indexCap,
                    cleOrs = reglages.cleOrs,
                )
                if (id == requeteId) parcours = resultat
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (id == requeteId) {
                    parcours = null
                    erreur = e.message ?: "Impossible de tracer la boucle pour « ${s.nom} »."
                }
            } finally {
                if (id == requeteId) chargement = null
            }
        }
    }

    LaunchedEffect(seance, permissionGps, domicile, tirage) {
        if (seance != null && (permissionGps || domicile != null) && parcours == null && chargement == null) {
            calculerBoucle(nouveauCap = false)
        }
    }

    BackHandler(onBack = onRetour)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Column {
                        Text(seance?.nom ?: "Préparer la sortie", maxLines = 1)
                        seance?.let {
                            Text(
                                "${Duree.courte(it.dureeTotaleSecondes)} · cible ~${GeometrieGps.formaterDistance(distanceCible.toInt())}",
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
        val s = seance ?: return@Scaffold
        Column(
            Modifier
                .fillMaxSize()
                .padding(marges)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Aperçu carte de la boucle
            Surface(
                Modifier.fillMaxWidth().weight(1f),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.large)) {
                    if (!permissionGps && domicile == null) {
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
                            Button(
                                onClick = {
                                    demanderGps.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                        ),
                                    )
                                },
                            ) { Text("Autoriser le GPS") }
                        }
                    } else {
                        CarteBoucle(parcours = parcours, position = depart, modifier = Modifier.fillMaxSize())
                        if (utiliseDomicile) {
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
                        chargement?.let { msg ->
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

            // Infos sur la boucle générée ou erreur éventuelle
            val p = parcours
            if (p != null) {
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = Washi.matchaPale,
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Boucle de ${GeometrieGps.formaterDistance(p.distanceTotaleMetres)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                "${p.instructions.size} repères · guidage vocal avec noms de rues",
                                style = MaterialTheme.typography.bodySmall,
                                color = Washi.sumiDoux,
                            )
                        }
                        OutlinedButton(
                            enabled = chargement == null,
                            onClick = { calculerBoucle(nouveauCap = true) },
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Autre boucle")
                        }
                    }
                }
            } else {
                erreur?.let { msg ->
                    Surface(
                        Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = Washi.sangoPale,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = Washi.sumi,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { calculerBoucle(nouveauCap = true) }) { Text("Réessayer") }
                        }
                    }
                }
            }

            // Actions de lancement
            Button(
                onClick = { onLancer(s, parcours) },
                enabled = parcours != null && chargement == null,
                colors = ButtonDefaults.buttonColors(containerColor = Washi.sumi, contentColor = Washi.papier),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Démarrer avec boucle GPS", style = MaterialTheme.typography.titleMedium)
            }

            TextButton(
                onClick = { onLancer(s, null) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Démarrer sans GPS", color = Washi.sumiDoux)
            }
        }
    }
}
