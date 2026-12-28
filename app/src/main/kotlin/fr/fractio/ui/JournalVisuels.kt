package fr.fractio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.core.Allure
import fr.fractio.core.Duree
import fr.fractio.core.FormateurStats
import fr.fractio.core.GeometrieGps
import fr.fractio.core.PassageKm
import fr.fractio.core.PointGps
import fr.fractio.core.SegmentTraceAllure
import fr.fractio.core.StatAllure
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt

/** Repli vectoriel hors-ligne du tracé GPS coloré par allure (utilisé uniquement si `MapView` est indisponible). */
@Composable
internal fun ApercuTraceVectoriel(
    segments: List<SegmentTraceAllure>,
    modifier: Modifier = Modifier,
) {
    val couleursAllures = mapOf(
        Allure.MARCHE to Allure.MARCHE.couleurFoncee,
        Allure.FOOTING to Allure.FOOTING.couleurFoncee,
        Allure.TEMPO to Allure.TEMPO.couleurFoncee,
        Allure.VITE to Allure.VITE.couleurFoncee,
        Allure.SPRINT to Allure.SPRINT.couleurFoncee,
    )
    val couleurDefaut = Washi.ume
    val couleurHalo = Washi.papier
    val couleurDepart = Washi.matchaFonce
    val couleurArrivee = Washi.ume
    val couleurAnneau = MaterialTheme.colorScheme.surfaceContainerLowest

    val tousPoints = segments.flatMap { it.points }
    if (tousPoints.size < 2) return
    val boucleFermee = GeometrieGps.distanceMetres(tousPoints.first(), tousPoints.last()) <= 45.0

    Canvas(modifier.background(Washi.papierFonce).padding(14.dp)) {
        val latMoy = tousPoints.map { it.lat }.average()
        val cosLat = cos(Math.toRadians(latMoy)).coerceAtLeast(0.1)
        val minX = tousPoints.minOf { it.lon * cosLat }
        val maxX = tousPoints.maxOf { it.lon * cosLat }
        val minY = tousPoints.minOf { it.lat }
        val maxY = tousPoints.maxOf { it.lat }
        val spanX = max(maxX - minX, 1e-6)
        val spanY = max(maxY - minY, 1e-6)
        val echelle = minOf(size.width / spanX, size.height / spanY)
        val offsetX = (size.width - spanX * echelle) / 2.0
        val offsetY = (size.height - spanY * echelle) / 2.0

        fun projete(p: PointGps): Offset {
            val x = offsetX + (p.lon * cosLat - minX) * echelle
            val y = size.height - (offsetY + (p.lat - minY) * echelle)
            return Offset(x.toFloat(), y.toFloat())
        }

        val cheminGlobal = Path().apply {
            val deb = projete(tousPoints.first())
            moveTo(deb.x, deb.y)
            for (i in 1 until tousPoints.size) {
                val pt = projete(tousPoints[i])
                lineTo(pt.x, pt.y)
            }
        }
        drawPath(
            cheminGlobal,
            color = couleurHalo,
            style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        for (seg in segments) {
            if (seg.points.size < 2) continue
            val cheminSeg = Path().apply {
                val p0 = projete(seg.points.first())
                moveTo(p0.x, p0.y)
                for (i in 1 until seg.points.size) {
                    val p = projete(seg.points[i])
                    lineTo(p.x, p.y)
                }
            }
            val couleur = seg.allure?.let { couleursAllures[it] } ?: couleurDefaut
            drawPath(
                cheminSeg,
                color = couleur,
                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        val pDepart = projete(tousPoints.first())
        val pArrivee = projete(tousPoints.last())
        if (!boucleFermee) {
            drawCircle(couleurAnneau, radius = 6.dp.toPx(), center = pArrivee)
            drawCircle(couleurArrivee, radius = 4.dp.toPx(), center = pArrivee)
        }
        drawCircle(couleurAnneau, radius = 6.5.dp.toPx(), center = pDepart)
        drawCircle(couleurDepart, radius = 4.5.dp.toPx(), center = pDepart)
    }
}

@Composable
internal fun BlocAllures(parAllure: List<StatAllure>) {
    val totalS = parAllure.sumOf { it.dureeSecondes }.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Répartition par allure", style = MaterialTheme.typography.labelLarge, color = Washi.sumi)

        Row(
            Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
            horizontalArrangement = Arrangement.spacedBy(1.5.dp),
        ) {
            for (stat in parAllure) {
                val poids = (stat.dureeSecondes.toFloat() / totalS).coerceAtLeast(0.02f)
                Box(Modifier.weight(poids).fillMaxSize().background(stat.allure.couleurFrise))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (stat in parAllure) {
                val pct = ((stat.dureeSecondes.toDouble() / totalS) * 100.0).roundToInt()
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(18.dp).clip(CircleShape).background(stat.allure.couleur),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(stat.allure.couleurFoncee))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stat.allure.libelle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${Duree.chrono(stat.dureeSecondes)} ($pct %)",
                        style = MaterialTheme.typography.bodySmall,
                        color = Washi.sumiDoux,
                    )
                    val infoGps = buildList {
                        stat.distanceMetres?.let { add(GeometrieGps.formaterDistance(it)) }
                        stat.vitesseKmh?.let { v ->
                            FormateurStats.formaterAllure(v)?.let { add(it) } ?: add(FormateurStats.formaterVitesse(v))
                        }
                    }.joinToString(" · ")
                    if (infoGps.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Surface(shape = RoundedCornerShape(50), color = Washi.papierFonce) {
                            Text(
                                infoGps,
                                style = MaterialTheme.typography.labelSmall,
                                color = Washi.sumi,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BlocKilometres(kilometres: List<PassageKm>) {
    val meilleur = if (kilometres.size >= 2) kilometres.minByOrNull { it.dureeSecondes }?.numero else null
    val vmax = kilometres.maxOfOrNull { it.vitesseKmh }?.coerceAtLeast(1.0) ?: 1.0

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Passages au kilomètre", style = MaterialTheme.typography.labelLarge, color = Washi.sumi)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for (km in kilometres) {
                val estMeilleur = km.numero == meilleur
                val ratio = (km.vitesseKmh / vmax).toFloat().coerceIn(0.2f, 1f)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (estMeilleur) "Km ${km.numero} ★" else "Km ${km.numero}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (estMeilleur) Washi.matchaFonce else Washi.sumiDoux,
                        fontWeight = if (estMeilleur) FontWeight.ExtraBold else FontWeight.Medium,
                        modifier = Modifier.width(56.dp),
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Washi.papierFonce),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(ratio)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(50))
                                .background(if (estMeilleur) Washi.matcha else Washi.mizu),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        FormateurStats.formaterAllureKm(km.dureeSecondes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Washi.sumi,
                    )
                    km.deniveleMetres?.let { d ->
                        val signe = if (d >= 0) "+$d" else "−${kotlin.math.abs(d)}"
                        Text(
                            " · ${signe} m",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
