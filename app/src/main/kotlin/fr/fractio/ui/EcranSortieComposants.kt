package fr.fractio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.fractio.core.AnnoncesGps
import fr.fractio.core.EtatGuidage

@Composable
internal fun BandeauDirection(
    guidage: EtatGuidage,
    carteOuverte: Boolean,
    onBasculerCarte: () -> Unit,
) {
    val instr = guidage.prochaineInstruction
    val texte = when {
        guidage.recalculEnCours -> "Recalcul de l'itinéraire…"
        guidage.horsParcours -> "Hors parcours"
        instr != null -> AnnoncesGps.annonceDirection(instr)
        else -> "Retour à l'arrivée"
    }
    val fleche = when {
        guidage.horsParcours || guidage.recalculEnCours -> "↺"
        instr != null -> AnnoncesGps.fleche(instr.direction)
        else -> "⚑"
    }
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (guidage.horsParcours) Washi.sangoPale else Washi.voileSortie,
        contentColor = Washi.sumi,
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(fleche, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            Spacer(Modifier.width(10.dp))
            Text(
                texte,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Surface(
                onClick = onBasculerCarte,
                shape = RoundedCornerShape(50),
                color = Washi.sumi,
                contentColor = Washi.papier,
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (carteOuverte) Icons.Default.Close else Icons.Default.Place,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (carteOuverte) "Chrono" else "Carte", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** Petite étiquette arrondie. */
@Composable
internal fun EtiquetteSortie(texte: String, fond: Color) {
    Surface(shape = RoundedCornerShape(50), color = fond, contentColor = Washi.sumi) {
        Text(
            texte,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** Anneau qui se vide au fil de l'étape, le contenu au centre. */
@Composable
internal fun AnneauSortie(
    progression: Float,
    couleur: Color,
    piste: Color,
    modifier: Modifier = Modifier,
    epaisseur: Dp = 14.dp,
    contenu: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val e = epaisseur.toPx()
            val trait = Stroke(width = e, cap = StrokeCap.Round)
            val decalage = androidx.compose.ui.geometry.Offset(e / 2, e / 2)
            val taille = androidx.compose.ui.geometry.Size(size.width - e, size.height - e)
            drawArc(piste, 0f, 360f, useCenter = false, topLeft = decalage, size = taille, style = Stroke(width = e))
            if (progression > 0f) {
                drawArc(couleur, -90f, 360f * progression.coerceIn(0f, 1f), useCenter = false, topLeft = decalage, size = taille, style = trait)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = contenu)
    }
}

@Composable
internal fun PaveSortie(titre: String, valeur: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = Washi.voileSortie, contentColor = Washi.sumi) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(titre, style = MaterialTheme.typography.labelMedium, color = Washi.sumiDoux)
            Text(valeur, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
        }
    }
}
