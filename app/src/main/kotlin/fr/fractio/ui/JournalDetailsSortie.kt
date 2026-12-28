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
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.core.BouclesFavorites
import fr.fractio.core.Duree
import fr.fractio.core.ExportGpx
import fr.fractio.core.FormateurStats
import fr.fractio.core.GeometrieGps
import fr.fractio.core.Sortie
import kotlin.math.roundToInt

private data class MetriqueCarte(
    val libelle: String,
    val valeur: String,
    val detail: String? = null,
    val fond: Color,
    val accent: Color,
)

@Composable
internal fun DetailsSortie(
    sortie: Sortie,
    vitesseMoy: Double?,
    allureMoy: String?,
    onModifierRessenti: () -> Unit,
    onEnregistrerBoucle: () -> Unit,
    onExporterGpx: () -> Unit,
    onSupprimer: () -> Unit,
) {
    val stats = sortie.stats
    val metriques = construireMetriques(sortie, vitesseMoy, allureMoy)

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

        if (stats != null && stats.trace.size >= 2) {
            ApercuTraceGps(
                trace = stats.trace,
                distanceMetres = sortie.distanceMetres,
            )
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

@Composable
private fun construireMetriques(
    sortie: Sortie,
    vitesseMoy: Double?,
    allureMoy: String?,
): List<MetriqueCarte> {
    val stats = sortie.stats
    val calories = stats?.caloriesEstimees ?: FormateurStats.estimerCalories(
        distanceMetres = sortie.distanceMetres,
        dureeSecondes = sortie.dureeSecondes,
        parAllure = stats?.parAllure.orEmpty(),
        denivelePositifMetres = stats?.denivelePositifMetres,
    )

    return buildList {
        val pct = stats?.let { FormateurStats.pourcentageAccompli(sortie.dureeSecondes, it.dureePrevueSecondes, sortie.terminee) }
        val detailDuree = when {
            stats != null && pct != null -> "$pct % · ${Duree.chrono(stats.dureePrevueSecondes)} prévues"
            sortie.terminee -> "100 % terminée"
            else -> "Sortie écourtée"
        }
        add(
            MetriqueCarte(
                libelle = "Durée",
                valeur = Duree.chrono(sortie.dureeSecondes),
                detail = detailDuree,
                fond = Washi.matchaPale,
                accent = Washi.matchaFonce,
            ),
        )

        sortie.distanceMetres?.let { d ->
            val detailDist = when {
                stats?.avecGuidageGps == true && stats.recalculsGps > 0 ->
                    "Boucle GPS · ${stats.recalculsGps} recalcul${if (stats.recalculsGps > 1) "s" else ""}"
                stats?.avecGuidageGps == true -> "Boucle GPS guidée"
                else -> "Mesurée au GPS"
            }
            add(
                MetriqueCarte(
                    libelle = "Distance",
                    valeur = GeometrieGps.formaterDistance(d),
                    detail = detailDist,
                    fond = Washi.mizuPale,
                    accent = Washi.mizuFonce,
                ),
            )
        }

        if (vitesseMoy != null && allureMoy != null) {
            add(
                MetriqueCarte(
                    libelle = "Allure moyenne",
                    valeur = allureMoy,
                    detail = FormateurStats.formaterVitesse(vitesseMoy),
                    fond = Washi.sakuraPale,
                    accent = Washi.ume,
                ),
            )
        }

        stats?.vitesseMaxKmh?.let { vmax ->
            val allureMax = FormateurStats.formaterAllure(vmax)
            add(
                MetriqueCarte(
                    libelle = "Pointe soutenue",
                    valeur = allureMax ?: FormateurStats.formaterVitesse(vmax),
                    detail = if (allureMax != null) FormateurStats.formaterVitesse(vmax) else null,
                    fond = Washi.kuchinashiPale,
                    accent = Washi.kuchinashiFonce,
                ),
            )
        }

        if (stats != null && stats.kilometres.size >= 2) {
            stats.kilometres.minByOrNull { it.dureeSecondes }?.let { best ->
                add(
                    MetriqueCarte(
                        libelle = "Meilleur km",
                        valeur = FormateurStats.formaterAllureKm(best.dureeSecondes),
                        detail = "Km ${best.numero} · ${FormateurStats.formaterVitesse(best.vitesseKmh)}",
                        fond = Washi.matchaPale,
                        accent = Washi.matchaFonce,
                    ),
                )
            }
        }

        if (stats?.denivelePositifMetres != null) {
            val dPlus = stats.denivelePositifMetres
            val dMoins = stats.deniveleNegatifMetres ?: 0
            add(
                MetriqueCarte(
                    libelle = "Dénivelé",
                    valeur = "+$dPlus m",
                    detail = "−$dMoins m négatif",
                    fond = Washi.fujiPale,
                    accent = Washi.fujiFonce,
                ),
            )
        }

        if (stats != null && stats.etapesTotales > 0) {
            val pctEtapes = ((stats.etapesTerminees.toDouble() / stats.etapesTotales) * 100.0).roundToInt()
            add(
                MetriqueCarte(
                    libelle = "Étapes",
                    valeur = "${stats.etapesTerminees} / ${stats.etapesTotales}",
                    detail = "$pctEtapes % de la séance",
                    fond = Washi.papierFonce,
                    accent = Washi.sumiDoux,
                ),
            )
        }

        if (calories != null) {
            add(
                MetriqueCarte(
                    libelle = "Énergie (est.)",
                    valeur = "~$calories kcal",
                    detail = "base 70 kg",
                    fond = Washi.sangoPale,
                    accent = Washi.sangoFonce,
                ),
            )
        }
    }
}

@Composable
private fun TuileMetrique(m: MetriqueCarte, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = m.fond,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(m.libelle, style = MaterialTheme.typography.labelSmall, color = m.accent)
            Text(m.valeur, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = Washi.sumi)
            m.detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Washi.sumiDoux)
            }
        }
    }
}
