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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.core.Bloc
import fr.fractio.core.Circuit
import fr.fractio.core.Duree
import fr.fractio.core.Etape
import fr.fractio.core.PlanEntrainement
import fr.fractio.core.Seance
import fr.fractio.core.SeancePlan
import fr.fractio.core.TypePartie
import fr.fractio.core.dureeSecondes
import fr.fractio.core.miseAPlat

@Composable
internal fun CartePlan(
    plan: PlanEntrainement,
    faites: Int,
    prochaine: SeancePlan?,
    onOuvrir: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (pale, _, vif) = plan.niveau.couleurs()
    Card(
        onClick = onOuvrir,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = pale, contentColor = Washi.sumi),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BadgeNiveau(plan.niveau)
                Surface(shape = RoundedCornerShape(50), color = Washi.voile) {
                    Text(
                        plan.frequence,
                        style = MaterialTheme.typography.labelMedium,
                        color = Washi.sumiDoux,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(plan.nom, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(2.dp))
                    Text(plan.objectif, style = MaterialTheme.typography.titleSmall, color = vif)
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Voir le programme",
                    tint = Washi.sumiDoux,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(plan.description, style = MaterialTheme.typography.bodyMedium, color = Washi.sumiDoux)

            // Progression
            val ratio = if (plan.nombreSeances > 0) faites.toFloat() / plan.nombreSeances else 0f
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        when {
                            faites == 0 -> "${plan.nombreSeances} séances · Prêt à démarrer"
                            faites >= plan.nombreSeances -> "Programme terminé !"
                            else -> "$faites / ${plan.nombreSeances} séances terminées"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (faites > 0) vif else Washi.sumiDoux,
                    )
                    if (faites > 0) {
                        Text("${(ratio * 100).toInt()} %", style = MaterialTheme.typography.labelLarge, color = vif)
                    }
                }
                LinearProgressIndicator(
                    progress = { ratio },
                    color = vif,
                    trackColor = Washi.voile,
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                )
            }

            if (prochaine != null) {
                val etapesProchaine = remember(prochaine.seance.id) { prochaine.seance.miseAPlat() }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = Washi.voile,
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (faites == 0) "1re séance · ${prochaine.titre}" else "Prochaine · ${prochaine.seance.nom}",
                            style = MaterialTheme.typography.labelLarge,
                            color = Washi.sumi,
                        )
                        Text(
                            "${prochaine.resume} · ${Duree.courte(prochaine.seance.dureeTotaleSecondes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Washi.sumiDoux,
                        )
                        Frise(etapesProchaine, hauteur = 10.dp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CarteCircuit(
    circuit: Circuit,
    ouvert: Boolean,
    dejaFait: Boolean,
    onBasculer: () -> Unit,
    onDemarrer: () -> Unit,
    onPersonnaliser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val seance = circuit.seance
    val etapes = remember(seance.id) { seance.miseAPlat() }
    Surface(
        onClick = onBasculer,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(start = 18.dp, end = 12.dp, top = 16.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BadgeNiveau(circuit.niveau)
                Surface(shape = RoundedCornerShape(50), color = Washi.papierFonce) {
                    Text(
                        circuit.categorie.libelle,
                        style = MaterialTheme.typography.labelMedium,
                        color = Washi.sumiDoux,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                if (dejaFait) {
                    Surface(shape = RoundedCornerShape(50), color = Washi.matchaPale) {
                        Text(
                            "✓ Fait",
                            style = MaterialTheme.typography.labelMedium,
                            color = Washi.matchaFonce,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(seance.nom, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${Duree.courte(seance.dureeTotaleSecondes)} · ${seance.nombreEtapesJouees} étapes",
                        style = MaterialTheme.typography.bodySmall,
                        color = Washi.sumiDoux,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(circuit.resume, style = MaterialTheme.typography.titleSmall, color = Washi.ume)
                }
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    onClick = onDemarrer,
                    modifier = Modifier.size(54.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Washi.sumi,
                        contentColor = Washi.papier,
                    ),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Démarrer", modifier = Modifier.size(28.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                circuit.description,
                style = MaterialTheme.typography.bodyMedium,
                color = Washi.sumiDoux,
                modifier = Modifier.padding(end = 6.dp),
            )
            Spacer(Modifier.height(12.dp))
            Frise(etapes, Modifier.padding(end = 6.dp), hauteur = 14.dp)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (ouvert) "Masquer le détail" else "Voir les étapes",
                    style = MaterialTheme.typography.labelLarge,
                    color = Washi.sumiDoux,
                )
                Icon(
                    if (ouvert) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Washi.sumiDoux,
                )
            }
            if (ouvert) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = Washi.trait)
                Spacer(Modifier.height(10.dp))
                DetailSeance(seance)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onPersonnaliser,
                    modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copier dans mes séances")
                }
            }
        }
    }
}

/** Vue détaillée lisible des 3 parties d'une séance du catalogue. */
@Composable
internal fun DetailSeance(seance: Seance) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (type in TypePartie.entries) {
            val elements = seance.partie(type)
            if (elements.isEmpty()) continue
            val duree = elements.sumOf { it.dureeSecondes() }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "${type.libelle} · ${Duree.courte(duree)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = Washi.sumiDoux,
                )
                for (el in elements) {
                    when (el) {
                        is Etape -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(el.allure.couleurFoncee))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${el.allure.libelle} · ${Duree.courte(el.dureeSecondes)}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        is Bloc -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(Washi.fujiFonce))
                            Spacer(Modifier.width(8.dp))
                            val detail = el.etapes.joinToString(" / ") { "${Duree.courte(it.dureeSecondes)} ${it.allure.libelle}" }
                            Text(
                                "${el.repetitions} × ($detail)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}
