package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.core.Duree
import fr.fractio.core.FormateurStats
import fr.fractio.core.GeometrieGps
import fr.fractio.core.PassageKm
import fr.fractio.core.PointGps
import fr.fractio.core.StatAllure
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** Miniature vectorielle hors-ligne du tracé GPS réel, aux couleurs Washi. */
@Composable
internal fun ApercuTraceGps(trace: List<PointGps>, distanceMetres: Int?) {
    val couleurTrace = Washi.ume
    val couleurHalo = Washi.sakura.copy(alpha = 0.35f)
    val couleurDepart = Washi.matchaFonce
    val couleurArrivee = Washi.ume
    val couleurAnneau = MaterialTheme.colorScheme.surfaceContainerLowest
    val boucleFermee = GeometrieGps.distanceMetres(trace.first(), trace.last()) <= 45.0

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Tracé GPS", style = MaterialTheme.typography.labelLarge, color = Washi.sumi)
            Text(
                if (boucleFermee) "Boucle fermée" else "Parcours enregistré",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = Washi.papierFonce,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column {
                Canvas(Modifier.fillMaxWidth().height(136.dp).padding(14.dp)) {
                    val latMoy = trace.map { it.lat }.average()
                    val cosLat = cos(Math.toRadians(latMoy)).coerceAtLeast(0.1)
                    val xs = trace.map { it.lon * cosLat }
                    val ys = trace.map { it.lat }
                    val minX = xs.minOrNull() ?: return@Canvas
                    val maxX = xs.maxOrNull() ?: return@Canvas
                    val minY = ys.minOrNull() ?: return@Canvas
                    val maxY = ys.maxOrNull() ?: return@Canvas
                    val spanX = max(maxX - minX, 1e-6)
                    val spanY = max(maxY - minY, 1e-6)
                    val echelle = minOf(size.width / spanX, size.height / spanY)
                    val offsetX = (size.width - spanX * echelle) / 2.0
                    val offsetY = (size.height - spanY * echelle) / 2.0

                    fun projete(i: Int): Offset {
                        val x = offsetX + (xs[i] - minX) * echelle
                        val y = size.height - (offsetY + (ys[i] - minY) * echelle)
                        return Offset(x.toFloat(), y.toFloat())
                    }

                    val pts = List(trace.size) { projete(it) }
                    val chemin = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                    }
                    drawPath(
                        chemin,
                        color = couleurHalo,
                        style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    drawPath(
                        chemin,
                        color = couleurTrace,
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )

                    // Flèche directionnelle au premier quart du tracé
                    val idxFleche = (pts.size / 4).coerceIn(1, pts.lastIndex)
                    val pA = pts[idxFleche - 1]
                    val pB = pts[idxFleche]
                    val angle = atan2((pB.y - pA.y).toDouble(), (pB.x - pA.x).toDouble())
                    val taille = 7.dp.toPx()
                    val milieu = Offset((pA.x + pB.x) / 2f, (pA.y + pB.y) / 2f)
                    val aile1 = Offset(
                        (milieu.x - taille * cos(angle - 0.55)).toFloat(),
                        (milieu.y - taille * sin(angle - 0.55)).toFloat(),
                    )
                    val aile2 = Offset(
                        (milieu.x - taille * cos(angle + 0.55)).toFloat(),
                        (milieu.y - taille * sin(angle + 0.55)).toFloat(),
                    )
                    val fleche = Path().apply {
                        moveTo(aile1.x, aile1.y)
                        lineTo(milieu.x, milieu.y)
                        lineTo(aile2.x, aile2.y)
                    }
                    drawPath(
                        fleche,
                        color = couleurDepart,
                        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )

                    // Point d'arrivée (si distinct du départ)
                    if (!boucleFermee) {
                        drawCircle(couleurAnneau, radius = 6.dp.toPx(), center = pts.last())
                        drawCircle(couleurArrivee, radius = 4.dp.toPx(), center = pts.last())
                    }
                    // Point de départ
                    drawCircle(couleurAnneau, radius = 6.5.dp.toPx(), center = pts.first())
                    drawCircle(couleurDepart, radius = 4.5.dp.toPx(), center = pts.first())
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LegendePoint(couleurDepart, if (boucleFermee) "Départ / Arrivée" else "Départ")
                        if (!boucleFermee) LegendePoint(couleurArrivee, "Arrivée")
                    }
                    distanceMetres?.let {
                        Text(
                            GeometrieGps.formaterDistance(it),
                            style = MaterialTheme.typography.labelSmall,
                            color = Washi.sumiDoux,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendePoint(couleur: Color, libelle: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(couleur))
        Text(libelle, style = MaterialTheme.typography.labelSmall, color = Washi.sumiDoux)
    }
}

@Composable
internal fun BlocAllures(parAllure: List<StatAllure>) {
    val totalS = parAllure.sumOf { it.dureeSecondes }.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Répartition par allure", style = MaterialTheme.typography.labelLarge, color = Washi.sumi)

        // Barre proportionnelle colorée par allure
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
