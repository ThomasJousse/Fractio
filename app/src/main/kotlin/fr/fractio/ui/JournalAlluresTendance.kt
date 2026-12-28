package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fr.fractio.core.Allure
import fr.fractio.core.EvolutionAllure
import fr.fractio.core.FormateurStats
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VueEvolutionAllures(evolutions: List<EvolutionAllure>) {
    val avecDonnees = remember(evolutions) { evolutions.filter { it.points.isNotEmpty() } }
    if (avecDonnees.isEmpty()) {
        EtatSansMesuresAllures(evolutions)
        return
    }

    val allureInitiale = remember(avecDonnees) {
        avecDonnees.firstOrNull { it.allure == Allure.FOOTING }?.allure
            ?: avecDonnees.maxByOrNull { it.points.size }?.allure
            ?: avecDonnees.first().allure
    }
    var allureChoisieNom by rememberSaveable(avecDonnees.size) { mutableStateOf(allureInitiale.name) }
    val serie = avecDonnees.firstOrNull { it.allure.name == allureChoisieNom } ?: avecDonnees.first()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SelecteurAlluresTendance(
            series = avecDonnees,
            selectionnee = serie.allure,
            onChoix = { allureChoisieNom = it.name },
        )
        EnTeteEvolutionAllure(serie)
        if (serie.points.size < 2) {
            val p = serie.points.single()
            Surface(shape = MaterialTheme.shapes.medium, color = Washi.papierFonce, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "1 mesure (${formaterDateCourte(p.date)}) : ${FormateurStats.formaterVitesse(p.vitesseObserveeKmh)}. " +
                        "Ajoute une 2e sortie GPS à cette allure pour tracer la courbe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sumiDoux,
                    modifier = Modifier.padding(12.dp),
                )
            }
        } else {
            GraphiqueCourbeAllure(serie)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EtatSansMesuresAllures(evolutions: List<EvolutionAllure>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Aucune allure GPS mesurée pour l'instant. Tes vitesses calibrées actuelles :",
            style = MaterialTheme.typography.bodySmall,
            color = Washi.sumiDoux,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (ev in evolutions) {
                Surface(shape = RoundedCornerShape(50), color = ev.allure.couleur) {
                    Text(
                        "${ev.allure.libelle} · ${FormateurStats.formaterVitesse(ev.vitesseActuelleKmh)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Washi.sumi,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SelecteurAlluresTendance(
    series: List<EvolutionAllure>,
    selectionnee: Allure,
    onChoix: (Allure) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (ev in series) {
            val active = ev.allure == selectionnee
            Surface(
                onClick = { onChoix(ev.allure) },
                shape = RoundedCornerShape(50),
                color = if (active) ev.allure.couleur else Washi.papierFonce,
                contentColor = if (active) Washi.sumi else Washi.sumiDoux,
                border = if (active) BorderStroke(1.dp, ev.allure.couleurFoncee) else null,
            ) {
                Text(
                    ev.allure.libelle,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun EnTeteEvolutionAllure(serie: EvolutionAllure) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val allureTxt = FormateurStats.formaterAllure(serie.vitesseActuelleKmh)
        Column {
            Text(
                buildString {
                    append(FormateurStats.formaterVitesse(serie.vitesseActuelleKmh))
                    if (allureTxt != null) append(" · $allureTxt")
                },
                style = MaterialTheme.typography.titleSmall,
                color = Washi.sumi,
            )
            Text(
                "Profil calibré actuel (${serie.points.size} mesure${if (serie.points.size > 1) "s" else ""})",
                style = MaterialTheme.typography.labelSmall,
                color = Washi.sumiDoux,
            )
        }
        serie.deltaKmh?.let { delta ->
            val signe = if (delta > 0) "+" else if (delta < 0) "−" else "±"
            val (fond, encre) = when {
                delta > 0 -> Washi.matchaPale to Washi.matchaFonce
                delta < 0 -> Washi.sangoPale to Washi.sangoFonce
                else -> Washi.papierFonce to Washi.sumiDoux
            }
            Surface(shape = RoundedCornerShape(50), color = fond) {
                Text(
                    "$signe${String.format(Locale.FRANCE, "%.1f", abs(delta))} km/h",
                    style = MaterialTheme.typography.labelMedium,
                    color = encre,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun GraphiqueCourbeAllure(serie: EvolutionAllure) {
    val couleurLigne = serie.allure.couleurFoncee
    val couleurAire = serie.allure.couleur.copy(alpha = 0.4f)
    val couleurGrille = Washi.trait
    val couleurPointObs = Washi.sumiDoux.copy(alpha = 0.45f)
    val couleurAnneau = MaterialTheme.colorScheme.surfaceContainerLowest

    val valeurs = serie.points.flatMap { listOf(it.vitesseCalibreeKmh, it.vitesseObserveeKmh) }
    val minBrut = valeurs.minOrNull() ?: 0.0
    val maxBrut = valeurs.maxOrNull() ?: 1.0
    val marge = ((maxBrut - minBrut) * 0.15).coerceAtLeast(0.4)
    val minAxe = (floor((minBrut - marge) * 2.0) / 2.0).coerceAtLeast(0.0)
    val maxAxe = ceil((maxBrut + marge) * 2.0) / 2.0
    val plage = (maxAxe - minAxe).coerceAtLeast(1.0)
    val descCourbe = "Évolution de l'allure ${serie.allure.libelle} sur ${serie.points.size} sorties."

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.height(104.dp).padding(end = 6.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
        ) {
            Text(String.format(Locale.FRANCE, "%.1f", maxAxe), style = MaterialTheme.typography.labelSmall, color = Washi.sumiDoux)
            Text(String.format(Locale.FRANCE, "%.1f", (minAxe + maxAxe) / 2.0), style = MaterialTheme.typography.labelSmall, color = Washi.sumiDoux)
            Text(String.format(Locale.FRANCE, "%.1f", minAxe), style = MaterialTheme.typography.labelSmall, color = Washi.sumiDoux)
        }
        Canvas(
            Modifier
                .weight(1f)
                .height(104.dp)
                .semantics { contentDescription = descCourbe },
        ) {
            val pointille = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            for (frac in listOf(0f, 0.5f, 1f)) {
                val y = size.height * frac
                drawLine(couleurGrille, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx(), pathEffect = pointille)
            }
            val padX = 6.dp.toPx()
            val usableW = (size.width - 2 * padX).coerceAtLeast(1f)
            val pts = serie.points.mapIndexed { i, p ->
                val x = padX + (i.toFloat() / (serie.points.size - 1)) * usableW
                val y = size.height - ((p.vitesseCalibreeKmh - minAxe) / plage).toFloat().coerceIn(0f, 1f) * size.height
                Offset(x, y)
            }
            val aire = Path().apply {
                moveTo(pts.first().x, size.height)
                pts.forEach { lineTo(it.x, it.y) }
                lineTo(pts.last().x, size.height)
                close()
            }
            drawPath(aire, color = couleurAire)
            val ligne = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
            }
            drawPath(ligne, color = couleurLigne, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            serie.points.forEachIndexed { i, p ->
                val yObs = size.height - ((p.vitesseObserveeKmh - minAxe) / plage).toFloat().coerceIn(0f, 1f) * size.height
                drawCircle(couleurPointObs, radius = 3.dp.toPx(), center = Offset(pts[i].x, yObs))
                drawCircle(couleurAnneau, radius = 5.dp.toPx(), center = pts[i])
                drawCircle(couleurLigne, radius = 3.5.dp.toPx(), center = pts[i])
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 34.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formaterDateCourte(serie.points.first().date), style = MaterialTheme.typography.labelSmall, color = Washi.sumiDoux)
        Text("Courbe calibrée · points observés (km/h)", style = MaterialTheme.typography.labelSmall, color = Washi.sumiDoux)
        Text(formaterDateCourte(serie.points.last().date), style = MaterialTheme.typography.labelSmall, color = Washi.sumiDoux)
    }
}
