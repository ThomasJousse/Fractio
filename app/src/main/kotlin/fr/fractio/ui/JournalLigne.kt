package fr.fractio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.fractio.core.Duree
import fr.fractio.core.FormateurStats
import fr.fractio.core.GeometrieGps
import fr.fractio.core.Sortie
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LigneJournal(
    sortie: Sortie,
    ouverte: Boolean,
    envoiSanteEnCours: Boolean,
    retourSanteConnect: EtatRetourSanteConnect?,
    onBasculer: () -> Unit,
    onEnvoyerSanteConnect: () -> Unit,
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
                    envoiSanteEnCours = envoiSanteEnCours,
                    retourSanteConnect = retourSanteConnect,
                    onEnvoyerSanteConnect = onEnvoyerSanteConnect,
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
