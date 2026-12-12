package fr.fractio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import kotlinx.coroutines.launch

@Composable
fun EcranSeances(
    onOuvrir: (String) -> Unit,
    onDemarrer: (Seance) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val depot = context.appli.depot
    val seances by depot.seances.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    var aSupprimer by remember { mutableStateOf<Seance?>(null) }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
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
                        depot.enregistrer(nouvelle)
                        onOuvrir(nouvelle.id)
                    }
                },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Nouvelle séance") },
            )
        },
    ) { marges ->
        val liste = seances
        when {
            liste == null -> Unit
            liste.isEmpty() -> Box(Modifier.fillMaxSize().padding(marges).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Aucune séance pour l'instant.\nAppuie sur « Nouvelle séance » pour monter la première.",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(marges),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(liste, key = { it.id }) { seance ->
                    CarteSeance(
                        seance = seance,
                        onOuvrir = { onOuvrir(seance.id) },
                        onDemarrer = { onDemarrer(seance) },
                        onDupliquer = { scope.launch { depot.dupliquer(seance.id) } },
                        onSupprimer = { aSupprimer = seance },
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
                    scope.launch { depot.supprimerSeance(s.id) }
                    aSupprimer = null
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { aSupprimer = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun CarteSeance(
    seance: Seance,
    onOuvrir: () -> Unit,
    onDemarrer: () -> Unit,
    onDupliquer: () -> Unit,
    onSupprimer: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable(onClick = onOuvrir)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(seance.nom, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        if (seance.estJouable) {
                            "${Duree.courte(seance.dureeTotaleSecondes)} · ${seance.nombreEtapesJouees} étapes"
                        } else {
                            "Aucune étape"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Plus") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Modifier") }, onClick = { menu = false; onOuvrir() })
                        DropdownMenuItem(text = { Text("Dupliquer") }, onClick = { menu = false; onDupliquer() })
                        DropdownMenuItem(text = { Text("Supprimer") }, onClick = { menu = false; onSupprimer() })
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Frise(seance.miseAPlat())
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(onClick = onDemarrer, enabled = seance.estJouable, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Text("Démarrer", Modifier.padding(start = 8.dp))
            }
        }
    }
}

private fun nomLibre(noms: List<String>): String {
    val pris = noms.map { it.trim().lowercase() }.toSet()
    if ("nouvelle séance" !in pris) return "Nouvelle séance"
    var n = 2
    while ("nouvelle séance $n" in pris) n++
    return "Nouvelle séance $n"
}
