package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import fr.fractio.core.Duree
import fr.fractio.core.GeometrieGps
import fr.fractio.core.Sortie
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val formatDate = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy · HH:mm", Locale.FRANCE)

fun dateSortie(epochMs: Long): String =
    formatDate.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())).replaceFirstChar { it.uppercase() }

@Composable
fun EcranJournal(modifier: Modifier = Modifier) {
    val depot = LocalContext.current.appli.depot
    val journal by depot.journal.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    var aSupprimer by remember { mutableStateOf<Sortie?>(null) }

    val liste = journal
    LazyColumn(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "bandeau") {
            Bandeau(
                titre = "Journal",
                sousTitre = when {
                    liste.isNullOrEmpty() -> "Tes sorties s'y noteront toutes seules."
                    liste.size == 1 -> "1 sortie"
                    else -> "${liste.size} sorties"
                },
                fond = Washi.mizuPale,
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            )
        }
        when {
            liste == null -> Unit
            liste.isEmpty() -> item(key = "vide") {
                Column(
                    Modifier.fillMaxWidth().padding(40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EstampeFuji(Modifier.width(200.dp).height(136.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Le journal est vide.\nChaque sortie, terminée ou arrêtée, s'y note toute seule.",
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> items(liste, key = { it.id }) { sortie ->
                LigneJournal(sortie, onSupprimer = { aSupprimer = sortie }, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }

    aSupprimer?.let { s ->
        AlertDialog(
            onDismissRequest = { aSupprimer = null },
            title = { Text("Supprimer cette sortie ?") },
            text = { Text("${s.nomSeance}, ${dateSortie(s.debutEpochMs)}") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { depot.supprimerSortie(s.id) }
                    aSupprimer = null
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { aSupprimer = null }) { Text("Annuler") } },
        )
    }
}

private val formatJour = DateTimeFormatter.ofPattern("d", Locale.FRANCE)
private val formatMois = DateTimeFormatter.ofPattern("MMM", Locale.FRANCE)
private val formatHeure = DateTimeFormatter.ofPattern("EEEE · HH:mm", Locale.FRANCE)

@Composable
private fun LigneJournal(sortie: Sortie, onSupprimer: () -> Unit, modifier: Modifier = Modifier) {
    val date = Instant.ofEpochMilli(sortie.debutEpochMs).atZone(ZoneId.systemDefault())
    val (pale, vif) = if (sortie.terminee) Washi.matchaPale to Washi.matchaFonce else Washi.sangoPale to Washi.sangoFonce
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // Petite page de calendrier
            Surface(shape = MaterialTheme.shapes.medium, color = pale, modifier = Modifier.width(58.dp)) {
                Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(formatJour.format(date), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                    Text(formatMois.format(date).trimEnd('.'), style = MaterialTheme.typography.labelMedium, color = vif)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(sortie.nomSeance, style = MaterialTheme.typography.titleMedium)
                Text(
                    formatHeure.format(date).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(50), color = pale) {
                        Text(
                            if (sortie.terminee) "Terminée" else "Arrêtée",
                            style = MaterialTheme.typography.labelMedium,
                            color = vif,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                    sortie.distanceMetres?.let { d ->
                        Surface(shape = RoundedCornerShape(50), color = Washi.mizuPale) {
                            Text(
                                GeometrieGps.formaterDistance(d),
                                style = MaterialTheme.typography.labelMedium,
                                color = Washi.mizuFonce,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                sortie.etapeAtteinte?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    Duree.chrono(sortie.dureeSecondes),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(end = 10.dp, start = 8.dp),
                )
                IconButton(onClick = onSupprimer) {
                    Icon(Icons.Default.Delete, contentDescription = "Supprimer la ligne", tint = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}
