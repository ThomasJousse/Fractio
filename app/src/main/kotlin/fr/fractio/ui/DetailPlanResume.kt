package fr.fractio.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import fr.fractio.core.Duree
import fr.fractio.core.PlanEntrainement
import fr.fractio.core.ProfilProgression
import fr.fractio.core.Seance
import fr.fractio.core.SeancePlan

@Composable
internal fun ResumePlan(
    plan: PlanEntrainement,
    profil: ProfilProgression,
    faites: Int,
    pale: Color,
    vif: Color,
    adapterActive: Boolean,
    onBasculerAdaptation: (Boolean) -> Unit,
    prochaine: SeancePlan?,
    prochaineEffective: Seance?,
    onDemarrer: (Seance) -> Unit,
) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = pale) {
        Box {
            Seigaiha(
                Modifier.matchParentSize(),
                fond = pale,
                trait = Washi.traitSeigaiha,
                rayon = 22.dp,
            )
            Column(
                Modifier
                    .background(
                        Brush.horizontalGradient(
                            0f to pale,
                            0.65f to pale.copy(alpha = 0.88f),
                            1f to pale.copy(alpha = 0.35f),
                        ),
                    )
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BadgeNiveau(plan.niveau)
                    Text(plan.frequence, style = MaterialTheme.typography.labelLarge, color = Washi.sumiDoux)
                }
                Text(plan.objectif, style = MaterialTheme.typography.titleLarge)
                Text(plan.description, style = MaterialTheme.typography.bodyMedium, color = Washi.sumiDoux)

                val ratio = if (plan.nombreSeances > 0) faites.toFloat() / plan.nombreSeances else 0f
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "$faites / ${plan.nombreSeances} séances terminées",
                        style = MaterialTheme.typography.labelLarge,
                        color = vif,
                    )
                    Text("${(ratio * 100).toInt()} %", style = MaterialTheme.typography.labelLarge, color = vif)
                }
                LinearProgressIndicator(
                    progress = { ratio },
                    color = vif,
                    trackColor = Washi.voile,
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                )

                if (profil.etiquetteCharge != null) {
                    Surface(shape = MaterialTheme.shapes.medium, color = Washi.voile) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Adaptation automatique (${profil.etiquetteCharge})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Washi.sumi,
                                )
                                Text(
                                    "Ajuste les blocs et durées à ton volume récent.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Washi.sumiDoux,
                                )
                            }
                            Switch(checked = adapterActive, onCheckedChange = onBasculerAdaptation)
                        }
                    }
                }

                if (prochaine != null && prochaineEffective != null) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = Washi.voile,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "À faire ensuite",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = vif,
                                )
                                Text(prochaine.seance.nom, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${prochaine.resume} · ${Duree.courte(prochaineEffective.dureeTotaleSecondes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Washi.sumiDoux,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = { onDemarrer(prochaineEffective) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Washi.sumi,
                                    contentColor = Washi.papier,
                                ),
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Démarrer")
                            }
                        }
                    }
                }
            }
        }
    }
}
