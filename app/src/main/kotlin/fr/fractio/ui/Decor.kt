package fr.fractio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 青海波 seigaiha : vagues en écailles superposées, motif japonais traditionnel.
 * Géométrie mise en cache par taille et rayon via [drawWithCache] pour ne pas recalculer à chaque frame.
 */
@Composable
fun Seigaiha(
    modifier: Modifier = Modifier,
    fond: Color,
    trait: Color,
    rayon: Dp = 22.dp,
) {
    Box(
        modifier
            .clipToBounds()
            .drawWithCache {
                val r = rayon.toPx()
                val epaisseur = Stroke(width = r * 0.07f)
                val r93 = r * 0.93f
                val r66 = r * 0.66f
                val r39 = r * 0.39f
                val r12 = r * 0.12f
                val pasX = 2 * r
                val pasY = r / 2
                val centres = ArrayList<Offset>()
                var ligne = 0
                var y = 0f
                while (y < size.height + r) {
                    var x = (if (ligne % 2 == 0) 0f else r) - pasX
                    while (x < size.width + pasX) {
                        centres.add(Offset(x, y))
                        x += pasX
                    }
                    y += pasY
                    ligne++
                }
                onDrawBehind {
                    for (i in 0 until centres.size) {
                        val c = centres[i]
                        drawCircle(fond, r, c)
                        drawCircle(trait, r93, c, style = epaisseur)
                        drawCircle(trait, r66, c, style = epaisseur)
                        drawCircle(trait, r39, c, style = epaisseur)
                        drawCircle(trait, r12, c)
                    }
                }
            },
    )
}

/** Petite estampe : soleil (ou lune en mode sombre), mont Fuji enneigé et nuages. */
@Composable
fun EstampeFuji(modifier: Modifier = Modifier) {
    val sombre = Washi.estSombre
    val soleil = if (sombre) Color(0xFFEFAAB9) else Washi.sakura
    val montagne = if (sombre) Color(0xFF4F7A8E) else Washi.mizu
    val neigeCouleur = if (sombre) Color(0xFFEBE4DC) else Washi.papierClair
    val nuages = if (sombre) Color(0xFF7B709E) else Washi.fuji
    val sol = if (sombre) Color(0xFF4C6E49) else Washi.matcha
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // Soleil / Lune
        drawCircle(soleil, radius = h * 0.2f, center = Offset(w * 0.72f, h * 0.3f))
        // Montagne
        val mont = Path().apply {
            moveTo(w * 0.05f, h * 0.92f)
            lineTo(w * 0.40f, h * 0.30f)
            quadraticTo(w * 0.5f, h * 0.24f, w * 0.60f, h * 0.30f)
            lineTo(w * 0.95f, h * 0.92f)
            close()
        }
        drawPath(mont, montagne)
        // Neige
        val neige = Path().apply {
            moveTo(w * 0.40f, h * 0.30f)
            quadraticTo(w * 0.5f, h * 0.24f, w * 0.60f, h * 0.30f)
            lineTo(w * 0.67f, h * 0.43f)
            lineTo(w * 0.60f, h * 0.40f)
            lineTo(w * 0.55f, h * 0.46f)
            lineTo(w * 0.50f, h * 0.40f)
            lineTo(w * 0.45f, h * 0.46f)
            lineTo(w * 0.40f, h * 0.40f)
            lineTo(w * 0.33f, h * 0.43f)
            close()
        }
        drawPath(neige, neigeCouleur)
        // Nuages
        val trait = Stroke(width = h * 0.035f, cap = StrokeCap.Round)
        drawLine(nuages, Offset(w * 0.12f, h * 0.55f), Offset(w * 0.32f, h * 0.55f), trait.width, StrokeCap.Round)
        drawLine(nuages, Offset(w * 0.18f, h * 0.63f), Offset(w * 0.40f, h * 0.63f), trait.width, StrokeCap.Round)
        drawLine(nuages, Offset(w * 0.66f, h * 0.68f), Offset(w * 0.88f, h * 0.68f), trait.width, StrokeCap.Round)
        // Sol
        drawRect(sol, topLeft = Offset(0f, h * 0.9f), size = Size(w, h * 0.1f))
    }
}

/** Fond pastel stable pour une séance, d'après son identifiant. */
@Composable
@ReadOnlyComposable
fun couleurPale(id: String): Color = Washi.pales[(id.hashCode() and 0x7fffffff) % Washi.pales.size]

/** Bandeau d'en-tête : titre, sous-titre et vagues seigaiha. */
@Composable
fun Bandeau(titre: String, sousTitre: String?, fond: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp),
        color = fond,
        contentColor = Washi.sumi,
    ) {
        Box {
            Seigaiha(
                Modifier.matchParentSize(),
                fond = fond,
                trait = Washi.traitSeigaiha,
                rayon = 26.dp,
            )
            // Voile pour garder le texte lisible sur le motif.
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                            0f to fond,
                            0.55f to fond.copy(alpha = 0.85f),
                            1f to fond.copy(alpha = 0f),
                        ),
                    ),
            )
            Column(Modifier.statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 26.dp)) {
                Text(titre, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                if (sousTitre != null) {
                    Text(sousTitre, style = MaterialTheme.typography.bodyLarge, color = Washi.sumiDoux)
                }
            }
        }
    }
}
