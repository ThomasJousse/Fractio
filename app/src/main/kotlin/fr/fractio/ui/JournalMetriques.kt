package fr.fractio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.core.Duree
import fr.fractio.core.FormateurStats
import fr.fractio.core.GeometrieGps
import fr.fractio.core.Sortie
import kotlin.math.roundToInt

internal data class MetriqueCarte(
    val libelle: String,
    val valeur: String,
    val detail: String? = null,
    val fond: Color,
    val accent: Color,
)

@Composable
internal fun construireMetriquesSortie(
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
internal fun TuileMetrique(m: MetriqueCarte, modifier: Modifier = Modifier) {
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
