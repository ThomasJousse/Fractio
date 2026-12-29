package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.core.CapCardinal
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.GeometrieGps
import kotlin.math.abs

/**
 * Contrôles compacts de pilotage fin de la boucle avant le départ :
 * choix du cap cardinal (N / E / S / O), inversion du sens (horaire / antihoraire),
 * ajustement rapide de la distance cible (± 500 m) et gestion des points de passage posés.
 */
@Composable
internal fun PanneauPilotageBoucle(
    etat: EtatDepartBoucle,
    onChoisirCap: (CapCardinal) -> Unit,
    onInverserSens: () -> Unit,
    onAjusterDistance: (Int) -> Unit,
    onRetirerDernierPoint: () -> Unit = {},
    onEffacerPoints: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val pas = GenerateurWaypoints.PAS_DISTANCE_BOUCLE_METRES
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LigneCapEtSens(
                capChoisi = etat.capChoisi,
                sensHoraire = etat.sensHoraire,
                capActif = etat.pointsPassage.isEmpty(),
                onChoisirCap = onChoisirCap,
                onInverserSens = onInverserSens,
            )
            LigneDistanceCible(
                distanceCibleMetres = etat.distanceCibleMetres.toInt(),
                ajustementMetres = etat.ajustementDistanceMetres,
                peutReduire = etat.peutReduireDistance,
                peutAugmenter = etat.peutAugmenterDistance,
                onReduire = { onAjusterDistance(-pas) },
                onAugmenter = { onAjusterDistance(pas) },
            )
            if (etat.pointsPassage.isNotEmpty()) {
                LignePointsPassage(
                    nombrePoints = etat.pointsPassage.size,
                    limiteAtteinte = etat.limitePointsPassageAtteinte,
                    onRetirerDernier = onRetirerDernierPoint,
                    onEffacerTous = onEffacerPoints,
                )
            }
        }
    }
}

@Composable
private fun LigneCapEtSens(
    capChoisi: CapCardinal?,
    sensHoraire: Boolean,
    capActif: Boolean,
    onChoisirCap: (CapCardinal) -> Unit,
    onInverserSens: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "Cap",
            style = MaterialTheme.typography.labelMedium,
            color = if (capActif) Washi.sumiDoux else MaterialTheme.colorScheme.outline,
        )
        for (cap in CapCardinal.entries) {
            val actif = capActif && capChoisi == cap
            Surface(
                onClick = { onChoisirCap(cap) },
                enabled = capActif,
                shape = RoundedCornerShape(50),
                color = when {
                    actif -> Washi.sumi
                    capActif -> MaterialTheme.colorScheme.surfaceContainerHigh
                    else -> MaterialTheme.colorScheme.surfaceContainer
                },
                modifier = Modifier
                    .widthIn(min = 38.dp)
                    .heightIn(min = 36.dp)
                    .semantics {
                        contentDescription = if (capActif) {
                            "Cap ${cap.libelle}"
                        } else {
                            "Cap ${cap.libelle}, désactivé avec des points de passage"
                        }
                    },
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        cap.libelleCourt,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            actif -> Washi.papier
                            capActif -> Washi.sumi
                            else -> MaterialTheme.colorScheme.outline
                        },
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        val libelleSens = if (sensHoraire) "↻ Horaire" else "↺ Antihoraire"
        Surface(
            onClick = onInverserSens,
            shape = RoundedCornerShape(50),
            color = Washi.mizuPale,
            modifier = Modifier
                .heightIn(min = 36.dp)
                .semantics {
                    contentDescription = if (sensHoraire) {
                        "Sens horaire, toucher pour inverser"
                    } else {
                        "Sens antihoraire, toucher pour inverser"
                    }
                },
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    libelleSens,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Washi.mizuFonce,
                )
            }
        }
    }
}

@Composable
private fun LigneDistanceCible(
    distanceCibleMetres: Int,
    ajustementMetres: Int,
    peutReduire: Boolean,
    peutAugmenter: Boolean,
    onReduire: () -> Unit,
    onAugmenter: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "Cible ~${GeometrieGps.formaterDistance(distanceCibleMetres)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Washi.sumi,
                )
                if (ajustementMetres != 0) {
                    val signe = if (ajustementMetres > 0) "+" else "−"
                    Text(
                        "($signe${GeometrieGps.formaterDistance(abs(ajustementMetres))})",
                        style = MaterialTheme.typography.labelMedium,
                        color = Washi.ume,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        BoutonPasDistance(
            libelle = "−500 m",
            description = "Réduire la distance cible de 500 mètres",
            actif = peutReduire,
            onClick = onReduire,
        )
        BoutonPasDistance(
            libelle = "+500 m",
            description = "Augmenter la distance cible de 500 mètres",
            actif = peutAugmenter,
            onClick = onAugmenter,
        )
    }
}

@Composable
private fun BoutonPasDistance(
    libelle: String,
    description: String,
    actif: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = actif,
        shape = RoundedCornerShape(50),
        color = if (actif) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .heightIn(min = 36.dp)
            .semantics { contentDescription = description },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                libelle,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (actif) Washi.sumi else MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun LignePointsPassage(
    nombrePoints: Int,
    limiteAtteinte: Boolean,
    onRetirerDernier: () -> Unit,
    onEffacerTous: () -> Unit,
) {
    val max = EtatDepartBoucle.MAX_POINTS_PASSAGE
    val libelleCompteur = if (limiteAtteinte) {
        "Points de passage : $nombrePoints / $max (limite atteinte)"
    } else {
        "Points de passage : $nombrePoints / $max"
    }
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            libelleCompteur,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (limiteAtteinte) Washi.sangoFonce else Washi.sumiDoux,
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BoutonActionPassage(
                libelle = "Retirer le dernier",
                description = "Retirer le dernier point de passage",
                icone = Icons.AutoMirrored.Filled.ArrowBack,
                onClick = onRetirerDernier,
            )
            BoutonActionPassage(
                libelle = "Effacer",
                description = "Effacer tous les points de passage",
                icone = Icons.Default.Delete,
                onClick = onEffacerTous,
            )
        }
    }
}

@Composable
private fun BoutonActionPassage(
    libelle: String,
    description: String,
    icone: ImageVector,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = Washi.papierClair,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = description },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                icone,
                contentDescription = null,
                tint = Washi.sumi,
                modifier = Modifier.size(16.dp),
            )
            Text(
                libelle,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Washi.sumi,
            )
        }
    }
}
