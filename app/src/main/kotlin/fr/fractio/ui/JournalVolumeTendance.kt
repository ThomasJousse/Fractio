package fr.fractio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.core.PlageVolume10Jours
import java.util.Locale

private fun formaterPlage(plage: PlageVolume10Jours): String =
    "${formaterDateCourte(plage.debut)} – ${formaterDateCourte(plage.fin)}"

private fun formaterKm(km: Double): String =
    String.format(Locale.FRANCE, "%.1f km", km)

@Composable
internal fun VueVolume10Jours(plages: List<PlageVolume10Jours>) {
    if (plages.isEmpty()) return
    val indexInitial = remember(plages) {
        plages.indexOfLast { it.sorties > 0 }.takeIf { it >= 0 } ?: plages.lastIndex
    }
    var indexSelectionne by rememberSaveable(plages.size) { mutableIntStateOf(indexInitial) }
    val idx = indexSelectionne.coerceIn(0, plages.lastIndex)
    val selection = plages[idx]
    val maxMinutes = plages.maxOf { it.minutes }.coerceAtLeast(1)
    val maxKm = plages.maxOf { it.distanceKm }.coerceAtLeast(1.0)
    val aDesKm = plages.any { it.distanceKm > 0.0 }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            LegendeCouleur(Washi.matchaFonce, "Minutes (max $maxMinutes)")
            LegendeCouleur(
                Washi.mizuFonce,
                if (aDesKm) "Km (max ${String.format(Locale.FRANCE, "%.1f", maxKm)})" else "Km (sans GPS)",
            )
        }
        GraphiqueBarresVolume(
            plages = plages,
            indexSelectionne = idx,
            maxMinutes = maxMinutes,
            maxKm = maxKm,
            onSelection = { indexSelectionne = it },
        )
        AxeDatesVolume(plages = plages, indexSelectionne = idx, onSelection = { indexSelectionne = it })
        ResumePlageVolume(selection)
    }
}

@Composable
private fun GraphiqueBarresVolume(
    plages: List<PlageVolume10Jours>,
    indexSelectionne: Int,
    maxMinutes: Int,
    maxKm: Double,
    onSelection: (Int) -> Unit,
) {
    val selection = plages[indexSelectionne]
    val couleurMin = Washi.matcha
    val couleurMinActif = Washi.matchaFonce
    val couleurKm = Washi.mizu
    val couleurKmActif = Washi.mizuFonce
    val couleurFondBarre = Washi.papierFonce
    val couleurLigneBase = Washi.trait
    val description = "Graphique volume par plage de 10 jours. Plage sélectionnée : ${formaterPlage(selection)}, " +
        "${selection.minutes} minutes, ${formaterKm(selection.distanceKm)}."

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(104.dp)
            .semantics { contentDescription = description }
            .pointerInput(plages.size) {
                detectTapGestures { offset ->
                    val slot = size.width.toFloat() / plages.size
                    onSelection((offset.x / slot).toInt().coerceIn(0, plages.lastIndex))
                }
            },
    ) {
        val slotW = size.width / plages.size
        val ecartInter = 3.dp.toPx()
        val barreW = (slotW * 0.28f).coerceIn(6.dp.toPx(), 18.dp.toPx())
        val hauteurMax = size.height - 8.dp.toPx()
        val baselineY = size.height - 2.dp.toPx()
        val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

        drawLine(couleurLigneBase, Offset(0f, baselineY), Offset(size.width, baselineY), strokeWidth = 1.5.dp.toPx())
        plages.forEachIndexed { i, plage ->
            val centreX = i * slotW + slotW / 2f
            val actif = i == indexSelectionne
            val hMin = if (plage.minutes > 0) (plage.minutes.toFloat() / maxMinutes * hauteurMax).coerceAtLeast(6.dp.toPx()) else 3.dp.toPx()
            val hKm = if (plage.distanceKm > 0.0) (plage.distanceKm.toFloat() / maxKm.toFloat() * hauteurMax).coerceAtLeast(6.dp.toPx()) else 3.dp.toPx()
            drawRoundRect(
                color = if (plage.minutes == 0) couleurFondBarre else if (actif) couleurMinActif else couleurMin,
                topLeft = Offset(centreX - ecartInter / 2f - barreW, baselineY - hMin),
                size = Size(barreW, hMin),
                cornerRadius = radius,
            )
            drawRoundRect(
                color = if (plage.distanceKm <= 0.0) couleurFondBarre else if (actif) couleurKmActif else couleurKm,
                topLeft = Offset(centreX + ecartInter / 2f, baselineY - hKm),
                size = Size(barreW, hKm),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun AxeDatesVolume(plages: List<PlageVolume10Jours>, indexSelectionne: Int, onSelection: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        plages.forEachIndexed { i, plage ->
            val actif = i == indexSelectionne
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSelection(i) }
                    .padding(vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    formaterDateCourte(plage.fin),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (actif) Washi.sumi else Washi.sumiDoux,
                    fontWeight = if (actif) FontWeight.ExtraBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ResumePlageVolume(selection: PlageVolume10Jours) {
    Surface(shape = MaterialTheme.shapes.medium, color = Washi.papierFonce, modifier = Modifier.fillMaxWidth()) {
        val nbLabel = when (selection.sorties) {
            0 -> "Aucune sortie"
            1 -> "1 sortie"
            else -> "${selection.sorties} sorties"
        }
        val resume = buildList {
            add(formaterPlage(selection))
            add(nbLabel)
            if (selection.minutes > 0) add("${selection.minutes} min")
            if (selection.distanceKm > 0.0) add(formaterKm(selection.distanceKm))
        }.joinToString(" · ")
        Text(
            resume,
            style = MaterialTheme.typography.labelMedium,
            color = Washi.sumi,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun LegendeCouleur(couleur: Color, libelle: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(couleur))
        Text(libelle, style = MaterialTheme.typography.labelSmall, color = Washi.sumiDoux)
    }
}
