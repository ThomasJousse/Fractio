package fr.fractio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.appli
import fr.fractio.core.Duree
import fr.fractio.core.FormateurStats
import fr.fractio.core.GeometrieGps
import fr.fractio.core.PassageKm
import fr.fractio.core.PointGps
import fr.fractio.core.Sortie
import fr.fractio.core.StatAllure
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private val formatDate = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy · HH:mm", Locale.FRANCE)
private val formatJour = DateTimeFormatter.ofPattern("d", Locale.FRANCE)
private val formatMois = DateTimeFormatter.ofPattern("MMM", Locale.FRANCE)
private val formatJourSemaine = DateTimeFormatter.ofPattern("EEEE", Locale.FRANCE)
private val formatHeureMinute = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE)

fun dateSortie(epochMs: Long): String =
    formatDate.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())).replaceFirstChar { it.uppercase() }

@Composable
fun EcranJournal(modifier: Modifier = Modifier) {
    val depot = LocalContext.current.appli.depot
    val journal by depot.journal.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    var aSupprimer by remember { mutableStateOf<Sortie?>(null) }
    var sortieOuverte by rememberSaveable { mutableStateOf<String?>(null) }

    val liste = journal
    val sousTitre = remember(liste) {
        when {
            liste.isNullOrEmpty() -> "Tes sorties s'y noteront toutes seules."
            else -> {
                val nb = if (liste.size == 1) "1 sortie" else "${liste.size} sorties"
                val totalS = liste.sumOf { it.dureeSecondes }
                val totalM = liste.sumOf { it.distanceMetres ?: 0 }
                buildList {
                    add(nb)
                    if (totalS >= 60) add(Duree.courte(totalS))
                    if (totalM >= 100) add(GeometrieGps.formaterDistance(totalM))
                }.joinToString(" · ")
            }
        }
    }

    LazyColumn(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "bandeau") {
            Bandeau(
                titre = "Journal",
                sousTitre = sousTitre,
                fond = Washi.mizuPale,
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            )
        }
        when {
            liste == null -> Unit
            liste.isEmpty() -> item(key = "vide") {
                Column(
                    Modifier.fillMaxWidth().padding(40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EstampeFuji(Modifier.width(200.dp).height(136.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Le journal est vide.\nChaque sortie, terminée ou arrêtée, s'y note toute seule.",
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> items(liste, key = { it.id }) { sortie ->
                val ouverte = sortieOuverte == sortie.id
                LigneJournal(
                    sortie = sortie,
                    ouverte = ouverte,
                    onBasculer = { sortieOuverte = if (ouverte) null else sortie.id },
                    onSupprimer = { aSupprimer = sortie },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }

    aSupprimer?.let { s ->
        AlertDialog(
            onDismissRequest = { aSupprimer = null },
            title = { Text("Supprimer cette sortie ?") },
            text = { Text("${s.nomSeance}, ${dateSortie(s.debutEpochMs)}") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { depot.supprimerSortie(s.id) }
                    aSupprimer = null
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { aSupprimer = null }) { Text("Annuler") } },
        )
    }
}

private data class MetriqueCarte(
    val libelle: String,
    val valeur: String,
    val detail: String? = null,
    val fond: Color,
    val accent: Color,
)

@Composable
private fun LigneJournal(
    sortie: Sortie,
    ouverte: Boolean,
    onBasculer: () -> Unit,
    onSupprimer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val zone = ZoneId.systemDefault()
    val debut = Instant.ofEpochMilli(sortie.debutEpochMs).atZone(zone)
    val fin = Instant.ofEpochMilli(sortie.debutEpochMs + sortie.dureeSecondes * 1000L).atZone(zone)
    val horaire = "${formatJourSemaine.format(debut).replaceFirstChar { it.uppercase() }} · " +
        "${formatHeureMinute.format(debut)} → ${formatHeureMinute.format(fin)}"

    val (pale, vif) = if (sortie.terminee) Washi.matchaPale to Washi.matchaFonce else Washi.sangoPale to Washi.sangoFonce
    val vitesseMoy = FormateurStats.vitesseMoyenneKmh(sortie.distanceMetres, sortie.dureeSecondes)
    val allureMoy = vitesseMoy?.let { FormateurStats.formaterAllure(it) }

    Surface(
        onClick = onBasculer,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, if (ouverte) Washi.mizu else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column {
            Row(
                Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Petite page de calendrier
                Surface(shape = MaterialTheme.shapes.medium, color = pale, modifier = Modifier.width(56.dp)) {
                    Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(formatJour.format(debut), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                        Text(formatMois.format(debut).trimEnd('.'), style = MaterialTheme.typography.labelMedium, color = vif)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(sortie.nomSeance, style = MaterialTheme.typography.titleMedium)
                    Text(
                        horaire,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        PastilleStat(
                            texte = if (sortie.terminee) "Terminée" else "Arrêtée",
                            fond = pale,
                            encre = vif,
                        )
                        sortie.distanceMetres?.let { d ->
                            PastilleStat(
                                texte = GeometrieGps.formaterDistance(d),
                                fond = Washi.mizuPale,
                                encre = Washi.mizuFonce,
                            )
                        }
                        if (allureMoy != null) {
                            PastilleStat(
                                texte = allureMoy,
                                fond = Washi.sakuraPale,
                                encre = Washi.ume,
                            )
                        }
                    }
                    if (!ouverte) {
                        sortie.etapeAtteinte?.let {
                            Spacer(Modifier.height(4.dp))
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        Duree.chrono(sortie.dureeSecondes),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                    )
                    Spacer(Modifier.height(4.dp))
                    Icon(
                        imageVector = if (ouverte) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (ouverte) "Replier les statistiques" else "Afficher toutes les statistiques",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            AnimatedVisibility(visible = ouverte) {
                DetailsSortie(
                    sortie = sortie,
                    vitesseMoy = vitesseMoy,
                    allureMoy = allureMoy,
                    onSupprimer = onSupprimer,
                )
            }
        }
    }
}

@Composable
private fun DetailsSortie(
    sortie: Sortie,
    vitesseMoy: Double?,
    allureMoy: String?,
    onSupprimer: () -> Unit,
) {
    val stats = sortie.stats
    val calories = stats?.caloriesEstimees ?: FormateurStats.estimerCalories(
        distanceMetres = sortie.distanceMetres,
        dureeSecondes = sortie.dureeSecondes,
        parAllure = stats?.parAllure.orEmpty(),
        denivelePositifMetres = stats?.denivelePositifMetres,
    )

    val metriques = buildList {
        // 1. Durée & complétion
        val pct = stats?.let { FormateurStats.pourcentageAccompli(sortie.dureeSecondes, it.dureePrevueSecondes, sortie.terminee) }
        val detailDuree = when {
            stats != null && pct != null -> "$pct % · ${Duree.chrono(stats.dureePrevueSecondes)} prévues"
            sortie.terminee -> "100 % terminée"
            else -> "Sortie écourtée"
        }
        add(
            MetriqueCarte(
                libelle = "Durée",
                valeur = Duree.chrono(sortie.dureeSecondes),
                detail = detailDuree,
                fond = Washi.matchaPale,
                accent = Washi.matchaFonce,
            ),
        )

        // 2. Distance GPS
        sortie.distanceMetres?.let { d ->
            val detailDist = when {
                stats?.avecGuidageGps == true && stats.recalculsGps > 0 ->
                    "Boucle GPS · ${stats.recalculsGps} recalcul${if (stats.recalculsGps > 1) "s" else ""}"
                stats?.avecGuidageGps == true -> "Boucle GPS guidée"
                else -> "Mesurée au GPS"
            }
            add(
                MetriqueCarte(
                    libelle = "Distance",
                    valeur = GeometrieGps.formaterDistance(d),
                    detail = detailDist,
                    fond = Washi.mizuPale,
                    accent = Washi.mizuFonce,
                ),
            )
        }

        // 3. Allure & vitesse moyenne
        if (vitesseMoy != null && allureMoy != null) {
            add(
                MetriqueCarte(
                    libelle = "Allure moyenne",
                    valeur = allureMoy,
                    detail = FormateurStats.formaterVitesse(vitesseMoy),
                    fond = Washi.sakuraPale,
                    accent = Washi.ume,
                ),
            )
        }

        // 4. Pointe / meilleure allure
        stats?.vitesseMaxKmh?.let { vmax ->
            val allureMax = FormateurStats.formaterAllure(vmax)
            add(
                MetriqueCarte(
                    libelle = "Pointe soutenue",
                    valeur = allureMax ?: FormateurStats.formaterVitesse(vmax),
                    detail = if (allureMax != null) FormateurStats.formaterVitesse(vmax) else null,
                    fond = Washi.kuchinashiPale,
                    accent = Washi.kuchinashiFonce,
                ),
            )
        }

        // 5. Meilleur kilomètre (si au moins 2 km enregistrés)
        if (stats != null && stats.kilometres.size >= 2) {
            stats.kilometres.minByOrNull { it.dureeSecondes }?.let { best ->
                add(
                    MetriqueCarte(
                        libelle = "Meilleur km",
                        valeur = FormateurStats.formaterAllureKm(best.dureeSecondes),
                        detail = "Km ${best.numero} · ${FormateurStats.formaterVitesse(best.vitesseKmh)}",
                        fond = Washi.matchaPale,
                        accent = Washi.matchaFonce,
                    ),
                )
            }
        }

        // 6. Dénivelé positif / négatif
        if (stats?.denivelePositifMetres != null) {
            val dPlus = stats.denivelePositifMetres
            val dMoins = stats.deniveleNegatifMetres ?: 0
            add(
                MetriqueCarte(
                    libelle = "Dénivelé",
                    valeur = "+$dPlus m",
                    detail = "−$dMoins m négatif",
                    fond = Washi.fujiPale,
                    accent = Washi.fujiFonce,
                ),
            )
        }

        // 6. Étapes effectuées
        if (stats != null && stats.etapesTotales > 0) {
            val pctEtapes = ((stats.etapesTerminees.toDouble() / stats.etapesTotales) * 100.0).roundToInt()
            add(
                MetriqueCarte(
                    libelle = "Étapes",
                    valeur = "${stats.etapesTerminees} / ${stats.etapesTotales}",
                    detail = "$pctEtapes % de la séance",
                    fond = Washi.papierFonce,
                    accent = Washi.sumiDoux,
                ),
            )
        }

        // 7. Calories estimées
        if (calories != null) {
            add(
                MetriqueCarte(
                    libelle = "Énergie (est.)",
                    valeur = "~$calories kcal",
                    detail = "base 70 kg",
                    fond = Washi.sangoPale,
                    accent = Washi.sangoFonce,
                ),
            )
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        sortie.etapeAtteinte?.let { etape ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = Washi.sangoPale,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "Arrêtée à : $etape",
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sangoFonce,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        // Grille 2 colonnes de métriques clés (une tuile seule en fin de grille occupe toute la largeur)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (paire in metriques.chunked(2)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in paire) {
                        TuileMetrique(m, Modifier.weight(1f))
                    }
                }
            }
        }

        // Tracé GPS miniature
        if (stats != null && stats.trace.size >= 2) {
            ApercuTraceGps(
                trace = stats.trace,
                distanceMetres = sortie.distanceMetres,
            )
        }

        // Répartition détaillée par allure
        if (stats != null && stats.parAllure.isNotEmpty()) {
            BlocAllures(stats.parAllure)
        }

        // Passages au kilomètre
        if (stats != null && stats.kilometres.isNotEmpty()) {
            BlocKilometres(stats.kilometres)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onSupprimer) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Supprimer la ligne",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Supprimer", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TuileMetrique(m: MetriqueCarte, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = m.fond,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(m.libelle, style = MaterialTheme.typography.labelSmall, color = m.accent)
            Text(m.valeur, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = Washi.sumi)
            m.detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Washi.sumiDoux)
            }
        }
    }
}

@Composable
private fun PastilleStat(texte: String, fond: Color, encre: Color) {
    Surface(shape = RoundedCornerShape(50), color = fond) {
        Text(
            texte,
            style = MaterialTheme.typography.labelMedium,
            color = encre,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

/** Miniature vectorielle hors-ligne du tracé GPS réel, aux couleurs Washi. */
@Composable
private fun ApercuTraceGps(trace: List<PointGps>, distanceMetres: Int?) {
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
private fun BlocAllures(parAllure: List<StatAllure>) {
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
private fun BlocKilometres(kilometres: List<PassageKm>) {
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
