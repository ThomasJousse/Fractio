package fr.fractio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import fr.fractio.core.FiltreJournal
import fr.fractio.core.TendancesJournal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class OngletTendance { VOLUME, ALLURES }

private val formatDateCourte = DateTimeFormatter.ofPattern("d MMM", Locale.FRANCE)

internal fun formaterDateCourte(date: LocalDate): String =
    formatDateCourte.format(date).trimEnd('.')

@Composable
internal fun BarreFiltresJournal(
    filtreActif: FiltreJournal,
    comptages: Map<FiltreJournal, Int>,
    onChoix: (FiltreJournal) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (filtre in FiltreJournal.entries) {
            val actif = filtre == filtreActif
            val nb = comptages[filtre] ?: 0
            Surface(
                onClick = { onChoix(filtre) },
                shape = RoundedCornerShape(50),
                color = if (actif) Washi.sumi else MaterialTheme.colorScheme.surfaceContainerLowest,
                contentColor = if (actif) Washi.papier else Washi.sumiDoux,
                border = if (actif) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(
                    "${filtre.libelle} ($nb)",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
internal fun CarteTendancesJournal(
    tendances: TendancesJournal,
    modifier: Modifier = Modifier,
) {
    var ouverte by rememberSaveable { mutableStateOf(true) }
    var onglet by rememberSaveable { mutableStateOf(OngletTendance.VOLUME) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EnteteTendances(
                tendances = tendances,
                ouverte = ouverte,
                onBasculer = { ouverte = !ouverte },
            )
            AnimatedVisibility(visible = ouverte) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelecteurOngletTendance(onglet = onglet, onChoix = { onglet = it })
                    if (onglet == OngletTendance.VOLUME) {
                        VueVolume10Jours(tendances.plagesVolume)
                    } else {
                        VueEvolutionAllures(tendances.evolutionsAllures)
                    }
                }
            }
        }
    }
}

@Composable
private fun EnteteTendances(
    tendances: TendancesJournal,
    ouverte: Boolean,
    onBasculer: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onBasculer),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Tendances", style = MaterialTheme.typography.titleMedium, color = Washi.sumi)
            val sousTitre = if (tendances.ancreHistorique) {
                val fin = tendances.plagesVolume.lastOrNull()?.fin?.let(::formaterDateCourte).orEmpty()
                "Plages de 10 j jusqu'au $fin"
            } else {
                "Volume 10 j et allures calibrées"
            }
            Text(sousTitre, style = MaterialTheme.typography.bodySmall, color = Washi.sumiDoux)
        }
        Icon(
            imageVector = if (ouverte) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = if (ouverte) "Replier les tendances" else "Afficher les tendances",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun SelecteurOngletTendance(onglet: OngletTendance, onChoix: (OngletTendance) -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(50), color = Washi.papierFonce) {
        Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PiluleTendance("Volume 10 j", onglet == OngletTendance.VOLUME, { onChoix(OngletTendance.VOLUME) }, Modifier.weight(1f))
            PiluleTendance("Allures", onglet == OngletTendance.ALLURES, { onChoix(OngletTendance.ALLURES) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PiluleTendance(texte: String, actif: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (actif) Washi.sumi else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = actif }
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            texte,
            style = MaterialTheme.typography.labelLarge,
            color = if (actif) Washi.papier else Washi.sumiDoux,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}
