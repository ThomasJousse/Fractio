package fr.fractio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Card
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
    when {
        liste == null -> Unit
        liste.isEmpty() -> Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "Le journal est vide.\nChaque sortie, terminée ou arrêtée, s'y note toute seule.",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        else -> LazyColumn(
            modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(liste, key = { it.id }) { sortie ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(dateSortie(sortie.debutEpochMs), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(sortie.nomSeance, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                if (sortie.terminee) "Terminée" else "Arrêtée" + (sortie.etapeAtteinte?.let { " — $it" } ?: ""),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (sortie.terminee) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            )
                        }
                        Text(Duree.chrono(sortie.dureeSecondes), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { aSupprimer = sortie }) {
                            Icon(Icons.Default.Delete, contentDescription = "Supprimer la ligne")
                        }
                    }
                }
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
