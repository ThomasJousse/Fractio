package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.core.Duree
import fr.fractio.core.Seance
import fr.fractio.core.SeancePlan
import fr.fractio.core.SemainePlan
import fr.fractio.core.miseAPlat

@Composable
internal fun EnTeteSemaine(
    semaine: SemainePlan,
    faites: Int,
    depliee: Boolean,
    pale: Color,
    vif: Color,
    onBasculer: () -> Unit,
) {
    Surface(
        onClick = onBasculer,
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    ) {
        Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(pale), contentAlignment = Alignment.Center) {
                    Text("S${semaine.numero}", color = vif, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "Semaine ${semaine.numero} · ${semaine.titre}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Surface(shape = RoundedCornerShape(50), color = if (faites == semaine.seances.size) Washi.matchaPale else Washi.papierFonce) {
                    Text(
                        "$faites / ${semaine.seances.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (faites == semaine.seances.size) Washi.matchaFonce else Washi.sumiDoux,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (depliee) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (depliee) "Replier la semaine" else "Déplier la semaine",
                    tint = Washi.sumiDoux,
                )
            }
            if (depliee) {
                Text(
                    semaine.conseil,
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sumiDoux,
                    modifier = Modifier.padding(start = 46.dp),
                )
            }
        }
    }
}

@Composable
internal fun CarteSeancePlan(
    seancePlan: SeancePlan,
    seanceEffective: Seance,
    badgeAdaptation: String?,
    faite: Boolean,
    estProchaine: Boolean,
    ouverte: Boolean,
    onBasculerDetail: () -> Unit,
    onBasculerFaite: () -> Unit,
    onDemarrer: () -> Unit,
    onPersonnaliser: () -> Unit,
) {
    val seance = seanceEffective
    val etapes = remember(seance) { seance.miseAPlat() }
    val bordure = when {
        estProchaine -> BorderStroke(2.dp, Washi.ume)
        faite -> BorderStroke(1.dp, Washi.matcha)
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        onClick = onBasculerDetail,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = if (faite) Washi.matchaPale.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = bordure,
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Pastille à cocher / décocher (visuel 30 dp, zone tactile 48 dp)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .toggleable(
                            value = faite,
                            role = Role.Checkbox,
                            onValueChange = { onBasculerFaite() },
                        )
                        .semantics {
                            contentDescription = if (faite) {
                                "Marquer la séance ${seancePlan.numero} comme non faite"
                            } else {
                                "Marquer la séance ${seancePlan.numero} comme faite"
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (faite) Washi.matchaFonce else Color.Transparent,
                        border = if (faite) null else BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.size(30.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (faite) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Séance ${seancePlan.numero} · ${seancePlan.titre}", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(seancePlan.resume, style = MaterialTheme.typography.bodyMedium, color = Washi.ume)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "${Duree.courte(seance.dureeTotaleSecondes)} · ${seance.nombreEtapesJouees} étapes",
                            style = MaterialTheme.typography.bodySmall,
                            color = Washi.sumiDoux,
                        )
                        if (badgeAdaptation != null) {
                            Surface(shape = RoundedCornerShape(50), color = Washi.sakuraPale) {
                                Text(
                                    badgeAdaptation,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Washi.ume,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    onClick = onDemarrer,
                    modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Washi.sumi,
                        contentColor = Washi.papier,
                    ),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Démarrer", modifier = Modifier.size(26.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            Frise(etapes, hauteur = 12.dp)
            if (ouverte) {
                Spacer(Modifier.height(10.dp))
                Text(
                    seancePlan.conseil,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Washi.sumiDoux,
                )
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = Washi.trait)
                Spacer(Modifier.height(8.dp))
                DetailSeance(seance)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onPersonnaliser, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copier dans mes séances")
                }
            }
        }
    }
}
