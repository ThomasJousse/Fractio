package fr.fractio.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.appli
import fr.fractio.core.Allure
import fr.fractio.core.Duree
import fr.fractio.core.Etape
import fr.fractio.core.Seance
import fr.fractio.core.miseAPlat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalTime

@Composable
fun EcranSeances(
    onOuvrir: (String) -> Unit,
    onDemarrer: (Seance) -> Unit,
    modifier: Modifier = Modifier,
    onPartirTrajetGps: (() -> Unit)? = null,
    onVoirProgrammes: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val depot = context.appli.depot
    val seances by depot.seances.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var aSupprimer by remember { mutableStateOf<Seance?>(null) }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    scope.launch {
                        // Une séance neuve part d'un échauffement et d'un retour au calme classiques.
                        val nouvelle = Seance(
                            nom = nomLibre(seances.orEmpty().map { it.nom }),
                            echauffement = listOf(Etape(dureeSecondes = 600, allure = Allure.FOOTING)),
                            retourAuCalme = listOf(Etape(dureeSecondes = 300, allure = Allure.MARCHE)),
                        )
                        try {
                            depot.enregistrer(nouvelle)
                            onOuvrir(nouvelle.id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG_SEANCES, "Échec de la création de séance", e)
                            snackbar.showSnackbar("Impossible de créer la séance.")
                        }
                    }
                },
                containerColor = Washi.sakura,
                contentColor = Washi.sumi,
                shape = CircleShape,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Nouvelle séance") },
            )
        },
    ) { marges ->
        val liste = seances
        LazyColumn(
            Modifier.fillMaxSize().padding(marges),
            contentPadding = PaddingValues(bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "bandeau") {
                Bandeau(
                    titre = salutation(),
                    sousTitre = when {
                        liste.isNullOrEmpty() -> "Prêt à monter ta première séance ?"
                        else -> "Quelle séance aujourd'hui ?"
                    },
                    fond = Washi.sakuraPale,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (onPartirTrajetGps != null) {
                item(key = "trajet-gps") {
                    CarteAccesTrajetGps(
                        onClick = onPartirTrajetGps,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            when {
                liste == null -> item(key = "chargement") {
                    IndicateurChargementDiscret("Chargement des séances…")
                }
                liste.isEmpty() -> item(key = "vide") { Vide(onVoirProgrammes) }
                else -> items(liste, key = { it.id }) { seance ->
                    CarteSeance(
                        seance = seance,
                        onOuvrir = { onOuvrir(seance.id) },
                        onDemarrer = { onDemarrer(seance) },
                        onDupliquer = {
                            scope.launch {
                                try {
                                    if (depot.dupliquer(seance.id) == null) {
                                        snackbar.showSnackbar("Séance introuvable, impossible de la dupliquer.")
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Log.w(TAG_SEANCES, "Échec de la duplication de séance", e)
                                    snackbar.showSnackbar("Impossible de dupliquer cette séance.")
                                }
                            }
                        },
                        onSupprimer = { aSupprimer = seance },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }

    aSupprimer?.let { s ->
        AlertDialog(
            onDismissRequest = { aSupprimer = null },
            title = { Text("Supprimer « ${s.nom} » ?") },
            text = { Text("La séance disparaît. Les sorties déjà notées au journal restent.") },
            confirmButton = {
                TextButton(onClick = {
                    aSupprimer = null
                    scope.launch {
                        try {
                            depot.supprimerSeance(s.id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG_SEANCES, "Échec de la suppression de séance", e)
                            snackbar.showSnackbar("Impossible de supprimer cette séance.")
                        }
                    }
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { aSupprimer = null }) { Text("Annuler") } },
        )
    }
}

private fun salutation(): String = when (LocalTime.now().hour) {
    in 5..11 -> "Bonjour"
    in 12..17 -> "Bel après-midi"
    else -> "Bonsoir"
}

@Composable
private fun Vide(onVoirProgrammes: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EstampeFuji(Modifier.width(220.dp).height(150.dp))
        Spacer(Modifier.height(20.dp))
        Text(
            "Aucune séance pour l'instant.",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Appuie sur « Nouvelle séance » pour monter la première, ou choisis un programme prêt à courir.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (onVoirProgrammes != null) {
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onVoirProgrammes) {
                Text("Découvrir les programmes")
            }
        }
    }
}

@Composable
private fun CarteSeance(
    seance: Seance,
    onOuvrir: () -> Unit,
    onDemarrer: () -> Unit,
    onDupliquer: () -> Unit,
    onSupprimer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    val etapes = remember(seance) { seance.miseAPlat() }
    Card(
        modifier.fillMaxWidth().clickable(onClick = onOuvrir),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = couleurPale(seance.id), contentColor = Washi.sumi),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(seance.nom, style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (seance.estJouable) {
                            "${Duree.courte(seance.dureeTotaleSecondes)} · ${seance.nombreEtapesJouees} étapes"
                        } else {
                            "Aucune étape"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Washi.sumiDoux,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Plus", tint = Washi.sumiDoux)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Modifier") }, onClick = { menu = false; onOuvrir() })
                        DropdownMenuItem(text = { Text("Dupliquer") }, onClick = { menu = false; onDupliquer() })
                        DropdownMenuItem(text = { Text("Supprimer") }, onClick = { menu = false; onSupprimer() })
                    }
                }
                FilledIconButton(
                    onClick = onDemarrer,
                    enabled = seance.estJouable,
                    modifier = Modifier.size(56.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Washi.sumi,
                        contentColor = Washi.papier,
                    ),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Démarrer", modifier = Modifier.size(30.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Frise(etapes, Modifier.padding(end = 8.dp), hauteur = 14.dp)
        }
    }
}

@Composable
private fun CarteAccesTrajetGps(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Washi.mizuPale, contentColor = Washi.sumi),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Washi.mizu),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Place,
                    contentDescription = null,
                    tint = Washi.mizuFonce,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Partir d'un trajet GPS",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Choisis un départ et une arrivée, avec séance calibrée sur la distance",
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sumiDoux,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Washi.sumiDoux,
            )
        }
    }
}

private const val TAG_SEANCES = "FractioSeances"

private fun nomLibre(noms: List<String>): String {
    val pris = noms.map { it.trim().lowercase() }.toSet()
    if ("nouvelle séance" !in pris) return "Nouvelle séance"
    var n = 2
    while ("nouvelle séance $n" in pris) n++
    return "Nouvelle séance $n"
}
