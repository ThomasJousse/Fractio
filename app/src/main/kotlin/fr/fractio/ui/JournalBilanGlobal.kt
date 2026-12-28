package fr.fractio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.fractio.core.BilanGlobal
import fr.fractio.core.Duree
import fr.fractio.core.FormateurStats
import fr.fractio.core.GeometrieGps
import fr.fractio.core.PeriodeBilan
import fr.fractio.core.RecordSortie
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val formatDateRecordAvecAnnee = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.FRANCE)

private fun formaterDistanceBilan(metres: Long): String =
    GeometrieGps.formaterDistance(metres.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())

private fun formaterDureeBilan(secondes: Long): String =
    Duree.courte(secondes.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())

private fun formaterDateRecord(epochMs: Long): String {
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
    val anneeCourante = Instant.now().atZone(zone).year
    return if (date.year == anneeCourante) {
        formaterDateCourte(date)
    } else {
        formatDateRecordAvecAnnee.format(date).trimEnd('.')
    }
}

private fun formaterDetailRecord(record: RecordSortie): String =
    "${record.nomSeance} · ${formaterDateRecord(record.debutEpochMs)}"

private fun plurielSorties(nombre: Int): String =
    if (nombre <= 1) "$nombre sortie" else "$nombre sorties"

private fun plurielSortiesGps(nombre: Int): String =
    if (nombre <= 1) "$nombre sortie GPS" else "$nombre sorties GPS"

@Composable
internal fun CarteBilanGlobal(
    bilan: BilanGlobal,
    periodeActive: PeriodeBilan,
    onChoixPeriode: (PeriodeBilan) -> Unit,
    modifier: Modifier = Modifier,
) {
    var detailsOuverts by rememberSaveable { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            EnteteBilanGlobal(
                detailsOuverts = detailsOuverts,
                afficherToggle = !bilan.estVide,
                onBasculer = { detailsOuverts = !detailsOuverts },
            )
            SelecteurPeriodeBilan(periodeActive = periodeActive, onChoix = onChoixPeriode)
            when {
                bilan.estVide -> EtatBilanVide(periodeActive)
                !detailsOuverts -> ResumeCompactBilanGlobal(bilan)
                else -> Unit
            }
            AnimatedVisibility(visible = detailsOuverts && !bilan.estVide) {
                DetailsBilanGlobal(bilan)
            }
        }
    }
}

@Composable
private fun EnteteBilanGlobal(
    detailsOuverts: Boolean,
    afficherToggle: Boolean,
    onBasculer: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (afficherToggle) Modifier.clickable(onClick = onBasculer) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Tableau de bord global",
            style = MaterialTheme.typography.titleMedium,
            color = Washi.sumi,
            modifier = Modifier.weight(1f),
        )
        if (afficherToggle) {
            Text(
                if (detailsOuverts) "Réduire" else "Détails",
                style = MaterialTheme.typography.labelMedium,
                color = Washi.sumiDoux,
                modifier = Modifier.padding(end = 2.dp),
            )
            Icon(
                imageVector = if (detailsOuverts) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (detailsOuverts) "Réduire le bilan global" else "Afficher tous les indicateurs du bilan",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SelecteurPeriodeBilan(
    periodeActive: PeriodeBilan,
    onChoix: (PeriodeBilan) -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
        color = Washi.papierFonce,
    ) {
        Row(Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (periode in PeriodeBilan.entries) {
                val actif = periode == periodeActive
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (actif) Washi.sumi else Color.Transparent)
                        .clickable(role = Role.Tab, onClick = { onChoix(periode) })
                        .semantics { selected = actif }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        periode.libelle,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (actif) Washi.papier else Washi.sumiDoux,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun EtatBilanVide(periodeActive: PeriodeBilan) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = Washi.papierFonce,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                "Aucune sortie sur cette période.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Washi.sumi,
            )
            if (periodeActive != PeriodeBilan.TOUT) {
                Text(
                    "Choisis « Tout » pour consulter l'ensemble de ton historique.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sumiDoux,
                )
            }
        }
    }
}

@Composable
private fun ResumeCompactBilanGlobal(bilan: BilanGlobal) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (bilan.aDonneesGps) {
            TuileCompacteBilan(
                libelle = "Distance",
                valeur = formaterDistanceBilan(bilan.distanceTotaleMetres),
                fond = Washi.mizuPale,
                accent = Washi.mizuFonce,
                modifier = Modifier.weight(1f),
            )
            TuileCompacteBilan(
                libelle = "Temps total",
                valeur = formaterDureeBilan(bilan.tempsTotalSecondes),
                fond = Washi.matchaPale,
                accent = Washi.matchaFonce,
                modifier = Modifier.weight(1f),
            )
            TuileCompacteBilan(
                libelle = "Allure moy.",
                valeur = bilan.allureMoyenne ?: "—",
                fond = Washi.sakuraPale,
                accent = Washi.ume,
                modifier = Modifier.weight(1f),
            )
        } else {
            TuileCompacteBilan(
                libelle = "Sorties",
                valeur = bilan.nombreSorties.toString(),
                fond = Washi.papierFonce,
                accent = Washi.sumiDoux,
                modifier = Modifier.weight(1f),
            )
            TuileCompacteBilan(
                libelle = "Temps total",
                valeur = formaterDureeBilan(bilan.tempsTotalSecondes),
                fond = Washi.matchaPale,
                accent = Washi.matchaFonce,
                modifier = Modifier.weight(1f),
            )
            TuileCompacteBilan(
                libelle = "Record durée",
                valeur = bilan.recordDuree?.let { Duree.courte(it.valeur) } ?: "—",
                fond = Washi.sangoPale,
                accent = Washi.sangoFonce,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TuileCompacteBilan(
    libelle: String,
    valeur: String,
    fond: Color,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = fond,
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
            Text(
                libelle,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                valeur,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = Washi.sumi,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DetailsBilanGlobal(bilan: BilanGlobal) {
    val metriques = construireMetriquesBilanGlobal(bilan)
    Column(
        Modifier.padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (paire in metriques.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in paire) {
                    TuileMetrique(m, Modifier.weight(1f))
                }
            }
        }
        if (!bilan.aDonneesGps) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = Washi.papierFonce,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "Aucune donnée GPS sur cette période : la distance, l'allure moyenne, la vitesse moyenne et le record de distance s'afficheront dès qu'une sortie aura un suivi GPS.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sumiDoux,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun construireMetriquesBilanGlobal(bilan: BilanGlobal): List<MetriqueCarte> = buildList {
    if (bilan.aDonneesGps) {
        add(
            MetriqueCarte(
                libelle = "Distance totale",
                valeur = formaterDistanceBilan(bilan.distanceTotaleMetres),
                detail = "sur ${plurielSortiesGps(bilan.nombreSortiesGps)}",
                fond = Washi.mizuPale,
                accent = Washi.mizuFonce,
            ),
        )
    }

    add(
        MetriqueCarte(
            libelle = "Temps total",
            valeur = formaterDureeBilan(bilan.tempsTotalSecondes),
            detail = "sur ${plurielSorties(bilan.nombreSorties)}",
            fond = Washi.matchaPale,
            accent = Washi.matchaFonce,
        ),
    )

    if (bilan.aDonneesGps) {
        val vitesse = bilan.vitesseMoyenneKmh
        val allure = bilan.allureMoyenne
        add(
            MetriqueCarte(
                libelle = "Allure moyenne",
                valeur = allure ?: "—",
                detail = if (vitesse != null) {
                    "${FormateurStats.formaterVitesse(vitesse)} · GPS"
                } else {
                    "Sortie GPS trop courte"
                },
                fond = Washi.sakuraPale,
                accent = Washi.ume,
            ),
        )
    }

    val detailSorties = buildList {
        val libelleTerminees = if (bilan.nombreSortiesTerminees <= 1) "terminée" else "terminées"
        add("${bilan.nombreSortiesTerminees} $libelleTerminees")
        if (bilan.aDonneesGps) add("${bilan.nombreSortiesGps} GPS")
    }.joinToString(" · ")
    add(
        MetriqueCarte(
            libelle = "Sorties",
            valeur = bilan.nombreSorties.toString(),
            detail = detailSorties,
            fond = Washi.papierFonce,
            accent = Washi.sumiDoux,
        ),
    )

    bilan.distanceMoyenneMetres?.let { distMoy ->
        add(
            MetriqueCarte(
                libelle = "Distance moyenne",
                valeur = GeometrieGps.formaterDistance(distMoy),
                detail = "par sortie GPS",
                fond = Washi.mizuPale,
                accent = Washi.mizuFonce,
            ),
        )
    }

    bilan.denivelePositifMetres?.let { dPlus ->
        add(
            MetriqueCarte(
                libelle = "Dénivelé positif",
                valeur = "+$dPlus m",
                detail = "cumulé sur ${plurielSorties(bilan.nombreSortiesDenivele)}",
                fond = Washi.fujiPale,
                accent = Washi.fujiFonce,
            ),
        )
    }

    bilan.recordDistance?.let { record ->
        add(
            MetriqueCarte(
                libelle = "Record distance",
                valeur = GeometrieGps.formaterDistance(record.valeur),
                detail = formaterDetailRecord(record),
                fond = Washi.kuchinashiPale,
                accent = Washi.kuchinashiFonce,
            ),
        )
    }

    bilan.recordDuree?.let { record ->
        add(
            MetriqueCarte(
                libelle = "Record durée",
                valeur = Duree.courte(record.valeur),
                detail = formaterDetailRecord(record),
                fond = Washi.sangoPale,
                accent = Washi.sangoFonce,
            ),
        )
    }
}
