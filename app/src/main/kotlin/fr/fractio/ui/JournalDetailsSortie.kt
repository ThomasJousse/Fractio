package fr.fractio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.core.BouclesFavorites
import fr.fractio.core.ExportGpx
import fr.fractio.core.Sortie
import fr.fractio.core.TraceAllureUtil

internal data class EtatRetourSanteConnect(
    val ok: Boolean,
    val message: String,
)

@Composable
internal fun DetailsSortie(
    sortie: Sortie,
    vitesseMoy: Double?,
    allureMoy: String?,
    envoiSanteEnCours: Boolean,
    retourSanteConnect: EtatRetourSanteConnect?,
    onEnvoyerSanteConnect: () -> Unit,
    onModifierRessenti: () -> Unit,
    onEnregistrerBoucle: () -> Unit,
    onExporterGpx: () -> Unit,
    onSupprimer: () -> Unit,
) {
    val stats = sortie.stats
    val metriques = construireMetriquesSortie(sortie, vitesseMoy, allureMoy)

    Column(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        sortie.etapeAtteinte?.let { etape ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = Washi.sangoPale,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "Arrêtée à : $etape",
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sangoFonce,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        // Grille 2 colonnes de métriques clés (une tuile seule en fin de grille occupe toute la largeur)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (paire in metriques.chunked(2)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in paire) {
                        TuileMetrique(m, Modifier.weight(1f))
                    }
                }
            }
        }

        CarteRessentiJournal(
            sortie = sortie,
            onModifier = onModifierRessenti,
        )

        if (TraceAllureUtil.segmentsPourJournal(stats).isNotEmpty()) {
            BlocCarteSortieJournal(sortie = sortie)
        }

        if (stats != null && stats.parAllure.isNotEmpty()) {
            BlocAllures(stats.parAllure)
        }

        if (stats != null && stats.kilometres.isNotEmpty()) {
            BlocKilometres(stats.kilometres)
        }

        val peutSauverBoucle = BouclesFavorites.parcoursDepuisSortie(sortie) != null
        val peutExporterGpx = ExportGpx.peutExporter(sortie)
        if (peutSauverBoucle || peutExporterGpx) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (peutSauverBoucle) {
                    OutlinedButton(
                        onClick = onEnregistrerBoucle,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Default.FavoriteBorder,
                            contentDescription = null,
                            tint = Washi.ume,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Enregistrer boucle", maxLines = 1)
                    }
                }
                if (peutExporterGpx) {
                    OutlinedButton(
                        onClick = onExporterGpx,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Default.Share,
                            contentDescription = null,
                            tint = Washi.mizuFonce,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Exporter en GPX", maxLines = 1)
                    }
                }
            }
        }

        if (sortie.dureeSecondes > 0) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    onClick = onEnvoyerSanteConnect,
                    enabled = !envoiSanteEnCours,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (envoiSanteEnCours) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Envoi vers Santé Connect…", maxLines = 1)
                    } else {
                        Icon(
                            Icons.Default.Favorite,
                            contentDescription = null,
                            tint = Washi.sangoFonce,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Envoyer vers Santé Connect", maxLines = 1)
                    }
                }
                retourSanteConnect?.let { retour ->
                    Text(
                        retour.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (retour.ok) Washi.matchaFonce else Washi.sangoFonce,
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onSupprimer) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Supprimer la ligne",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Supprimer", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
