package fr.fractio.ui

import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.appli
import fr.fractio.core.BouclesFavorites
import fr.fractio.core.Duree
import fr.fractio.core.FormateurStats
import fr.fractio.core.GeometrieGps
import fr.fractio.core.Sortie
import fr.fractio.gps.PartageGpx
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val formatDate = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy · HH:mm", Locale.FRANCE)
private val formatJour = DateTimeFormatter.ofPattern("d", Locale.FRANCE)
private val formatMois = DateTimeFormatter.ofPattern("MMM", Locale.FRANCE)
private val formatJourSemaine = DateTimeFormatter.ofPattern("EEEE", Locale.FRANCE)
private val formatHeureMinute = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE)

fun dateSortie(epochMs: Long): String =
    formatDate.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())).replaceFirstChar { it.uppercase() }

@Composable
fun EcranJournal(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val depot = context.appli.depot
    val journal by depot.journal.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var aSupprimer by remember { mutableStateOf<Sortie?>(null) }
    var aEnregistrerBoucle by remember { mutableStateOf<Sortie?>(null) }
    var aModifierRessenti by remember { mutableStateOf<Sortie?>(null) }
    var sortieOuverte by rememberSaveable { mutableStateOf<String?>(null) }

    val liste = journal
    val sousTitre = remember(liste) {
        when {
            liste.isNullOrEmpty() -> "Tes sorties s'y noteront toutes seules."
            else -> {
                val nb = if (liste.size == 1) "1 sortie" else "${liste.size} sorties"
                val totalS = liste.sumOf { it.dureeSecondes }
                val totalM = liste.sumOf { it.distanceMetres ?: 0 }
                buildList {
                    add(nb)
                    if (totalS >= 60) add(Duree.courte(totalS))
                    if (totalM >= 100) add(GeometrieGps.formaterDistance(totalM))
                }.joinToString(" · ")
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { margesInternes ->
        LazyColumn(
            Modifier.fillMaxSize().padding(margesInternes).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "bandeau") {
                Bandeau(
                    titre = "Journal",
                    sousTitre = sousTitre,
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
                    val ouverte = sortieOuverte == sortie.id
                    LigneJournal(
                        sortie = sortie,
                        ouverte = ouverte,
                        onBasculer = { sortieOuverte = if (ouverte) null else sortie.id },
                        onModifierRessenti = { aModifierRessenti = sortie },
                        onEnregistrerBoucle = { aEnregistrerBoucle = sortie },
                        onExporterGpx = {
                            PartageGpx.partager(context, sortie).onFailure { err ->
                                scope.launch {
                                    snackbar.showSnackbar(err.message ?: "Impossible d'exporter en GPX.")
                                }
                            }
                        },
                        onSupprimer = { aSupprimer = sortie },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }

    aEnregistrerBoucle?.let { s ->
        val parcours = BouclesFavorites.parcoursDepuisSortie(s)
        if (parcours != null) {
            DialogueEnregistrerBoucle(
                nomInitial = BouclesFavorites.nomParDefaut(parcours, s.nomSeance),
                distanceMetres = parcours.distanceTotaleMetres,
                onConfirmer = { nom ->
                    val favorite = BouclesFavorites.depuisSortie(s, nom = nom, creeLeEpochMs = System.currentTimeMillis())
                    aEnregistrerBoucle = null
                    if (favorite != null) {
                        scope.launch {
                            try {
                                depot.enregistrerBoucleFavorite(favorite)
                                snackbar.showSnackbar("Boucle enregistrée hors-ligne.")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w("FractioJournal", "Échec de l'enregistrement de la boucle favorite", e)
                                snackbar.showSnackbar("Impossible d'enregistrer cette boucle.")
                            }
                        }
                    }
                },
                onFermer = { aEnregistrerBoucle = null },
            )
        } else {
            aEnregistrerBoucle = null
        }
    }

    aModifierRessenti?.let { s ->
        DialogueRessenti(
            sortie = s,
            onConfirmer = { ressenti, note ->
                aModifierRessenti = null
                scope.launch {
                    try {
                        depot.mettreAJourRessenti(s.id, ressenti, note)
                        snackbar.showSnackbar("Ressenti enregistré.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("FractioJournal", "Échec de la mise à jour du ressenti", e)
                        snackbar.showSnackbar("Impossible d'enregistrer le ressenti.")
                    }
                }
            },
            onFermer = { aModifierRessenti = null },
        )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LigneJournal(
    sortie: Sortie,
    ouverte: Boolean,
    onBasculer: () -> Unit,
    onModifierRessenti: () -> Unit,
    onEnregistrerBoucle: () -> Unit,
    onExporterGpx: () -> Unit,
    onSupprimer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val zone = ZoneId.systemDefault()
    val debut = Instant.ofEpochMilli(sortie.debutEpochMs).atZone(zone)
    val fin = Instant.ofEpochMilli(sortie.debutEpochMs + sortie.dureeSecondes * 1000L).atZone(zone)
    val horaire = "${formatJourSemaine.format(debut).replaceFirstChar { it.uppercase() }} · " +
        "${formatHeureMinute.format(debut)} → ${formatHeureMinute.format(fin)}"

    val (pale, vif) = if (sortie.terminee) Washi.matchaPale to Washi.matchaFonce else Washi.sangoPale to Washi.sangoFonce
    val vitesseMoy = FormateurStats.vitesseMoyenneKmh(sortie.distanceMetres, sortie.dureeSecondes)
    val allureMoy = vitesseMoy?.let { FormateurStats.formaterAllure(it) }

    Surface(
        onClick = onBasculer,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, if (ouverte) Washi.mizu else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column {
            Row(
                Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Petite page de calendrier
                Surface(shape = MaterialTheme.shapes.medium, color = pale, modifier = Modifier.width(56.dp)) {
                    Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(formatJour.format(debut), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                        Text(formatMois.format(debut).trimEnd('.'), style = MaterialTheme.typography.labelMedium, color = vif)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(sortie.nomSeance, style = MaterialTheme.typography.titleMedium)
                    Text(
                        horaire,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PastilleStat(
                            texte = if (sortie.terminee) "Terminée" else "Arrêtée",
                            fond = pale,
                            encre = vif,
                        )
                        sortie.distanceMetres?.let { d ->
                            PastilleStat(
                                texte = GeometrieGps.formaterDistance(d),
                                fond = Washi.mizuPale,
                                encre = Washi.mizuFonce,
                            )
                        }
                        if (allureMoy != null) {
                            PastilleStat(
                                texte = allureMoy,
                                fond = Washi.sakuraPale,
                                encre = Washi.ume,
                            )
                        }
                        sortie.ressenti?.let { rpe ->
                            PastilleRessenti(rpe = rpe, compact = true)
                        }
                    }
                    if (!ouverte) {
                        sortie.etapeAtteinte?.let {
                            Spacer(Modifier.height(4.dp))
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        sortie.note?.takeIf { it.isNotBlank() }?.let { note ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        Duree.chrono(sortie.dureeSecondes),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                    )
                    Spacer(Modifier.height(4.dp))
                    Icon(
                        imageVector = if (ouverte) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (ouverte) "Replier les statistiques" else "Afficher toutes les statistiques",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            AnimatedVisibility(visible = ouverte) {
                DetailsSortie(
                    sortie = sortie,
                    vitesseMoy = vitesseMoy,
                    allureMoy = allureMoy,
                    onModifierRessenti = onModifierRessenti,
                    onEnregistrerBoucle = onEnregistrerBoucle,
                    onExporterGpx = onExporterGpx,
                    onSupprimer = onSupprimer,
                )
            }
        }
    }
}

@Composable
private fun PastilleStat(texte: String, fond: Color, encre: Color) {
    Surface(shape = RoundedCornerShape(50), color = fond) {
        Text(
            texte,
            style = MaterialTheme.typography.labelMedium,
            color = encre,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}
