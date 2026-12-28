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
import androidx.compose.foundation.layout.heightIn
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
import fr.fractio.core.PeriodeBilan

@Composable
internal fun CarteBilanGlobal(
    bilan: BilanGlobal,
    periodeActive: PeriodeBilan,
    onChoixPeriode: (PeriodeBilan) -> Unit,
    modifier: Modifier = Modifier,
    maintenantEpochMs: Long = System.currentTimeMillis(),
) {
    var detailsOuverts by rememberSaveable { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.padding(start = 14.dp, end = 14.dp, top = 0.dp, bottom = 8.dp),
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
                DetailsBilanGlobal(bilan, maintenantEpochMs)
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
    val actionLibelle = if (detailsOuverts) "Réduire le bilan global" else "Afficher tous les indicateurs du bilan"
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .then(
                if (afficherToggle) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = actionLibelle,
                        onClick = onBasculer,
                    )
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Tableau de bord global",
            style = MaterialTheme.typography.titleMedium,
            color = Washi.sumi,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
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
                contentDescription = actionLibelle,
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
    Box(
        Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            Modifier
                .matchParentSize()
                .padding(vertical = 5.dp),
            shape = RoundedCornerShape(50),
            color = Washi.papierFonce,
        ) {}
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (periode in PeriodeBilan.entries) {
                val actif = periode == periodeActive
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(role = Role.Tab, onClick = { onChoix(periode) })
                        .semantics { selected = actif },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (actif) Washi.sumi else Color.Transparent)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            periode.libelle,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (actif) Washi.papier else Washi.sumiDoux,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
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
