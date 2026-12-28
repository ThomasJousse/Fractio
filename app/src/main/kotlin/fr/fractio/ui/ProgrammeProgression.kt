package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.fractio.core.Duree
import fr.fractio.core.Recommandation
import fr.fractio.core.Seance
import fr.fractio.core.TendanceCharge
import fr.fractio.core.miseAPlat
import java.util.Locale

@Composable
internal fun CarteProgression(
    recommandation: Recommandation,
    onDemarrer: (Seance) -> Unit,
    onOuvrirPlan: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val profil = recommandation.profil
    val conseil = recommandation.seanceDuJour
    val etapes = remember(conseil.seance) { conseil.seance.miseAPlat() }
    val (paleTendance, vifTendance) = when (profil.tendance) {
        TendanceCharge.MONTEE -> Washi.sakuraPale to Washi.ume
        TendanceCharge.REPRISE_DOUCE -> Washi.sangoPale to Washi.sangoFonce
        TendanceCharge.STABLE -> Washi.mizuPale to Washi.mizuFonce
        TendanceCharge.DEMARRAGE -> Washi.fujiPale to Washi.fujiFonce
    }
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BadgeNiveau(profil.niveauEstime)
                Surface(shape = RoundedCornerShape(50), color = paleTendance) {
                    Text(
                        profil.tendance.libelle,
                        style = MaterialTheme.typography.labelMedium,
                        color = vifTendance,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                val gain = profil.gainVitessePourcent
                if (gain != null && gain >= 3) {
                    Surface(shape = RoundedCornerShape(50), color = Washi.matchaPale) {
                        Text(
                            "+$gain % vitesse",
                            style = MaterialTheme.typography.labelMedium,
                            color = Washi.matchaFonce,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (profil.sorties10Jours > 0) {
                val labelSorties = if (profil.sorties10Jours > 1) "${profil.sorties10Jours} sorties" else "1 sortie"
                val stats = buildList {
                    add("$labelSorties / 10 j")
                    add("${profil.minutes10Jours} min")
                    profil.km10Jours?.let { add(String.format(Locale.FRANCE, "%.1f km", it)) }
                }.joinToString(" · ")
                Text(stats, style = MaterialTheme.typography.titleSmall, color = Washi.sumi)
            }
            Text(profil.raison, style = MaterialTheme.typography.bodySmall, color = Washi.sumiDoux)

            // Séance conseillée du jour
            Surface(
                onClick = { conseil.planIdAssocie?.let(onOuvrirPlan) ?: onDemarrer(conseil.seance) },
                shape = MaterialTheme.shapes.medium,
                color = paleTendance,
            ) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text("Conseillée aujourd'hui", style = MaterialTheme.typography.labelMedium, color = vifTendance)
                                conseil.badgeAdaptation?.let { badge ->
                                    Surface(shape = RoundedCornerShape(50), color = Washi.voile) {
                                        Text(
                                            badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Washi.sumi,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Text(conseil.titre, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${conseil.contexte} · ${Duree.courte(conseil.seance.dureeTotaleSecondes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Washi.sumiDoux,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledIconButton(
                            onClick = { onDemarrer(conseil.seance) },
                            modifier = Modifier.size(48.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Washi.sumi,
                                contentColor = Washi.papier,
                            ),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Démarrer la séance conseillée", modifier = Modifier.size(26.dp))
                        }
                    }
                    Frise(etapes, hauteur = 10.dp)
                }
            }
        }
    }
}
