package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.fractio.core.Allure
import fr.fractio.core.Duree
import fr.fractio.core.GeometrieGps
import fr.fractio.core.SegmentTraceAllure
import fr.fractio.core.Sortie
import fr.fractio.core.TraceAllureUtil
import fr.fractio.gps.CarteTraceJournal

/**
 * Carte OpenStreetMap embarquée dans la fiche dépliée d'une sortie du Journal,
 * colorée par allure avec légende et agrandissement plein écran interactif.
 */
@Composable
internal fun BlocCarteSortieJournal(sortie: Sortie) {
    val segments = remember(sortie.stats) { TraceAllureUtil.segmentsPourJournal(sortie.stats) }
    if (segments.isEmpty()) return

    val estReel = remember(sortie.stats) { TraceAllureUtil.estTraceReel(sortie.stats) }
    val alluresPresentes = remember(segments) { TraceAllureUtil.alluresPresentes(segments) }
    val boucleFermee = remember(segments) {
        val premier = segments.first().points.first()
        val dernier = segments.last().points.last()
        GeometrieGps.distanceMetres(premier, dernier) <= 45.0
    }
    var pleinEcran by rememberSaveable(sortie.id) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (estReel) "Parcours GPS" else "Boucle GPS prévue",
                style = MaterialTheme.typography.labelLarge,
                color = Washi.sumi,
            )
            Text(
                when {
                    !estReel -> "Tracé prévu"
                    boucleFermee -> "Boucle fermée"
                    else -> "Parcours enregistré"
                },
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
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                ) {
                    CarteTraceJournal(
                        segments = segments,
                        interactive = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // Voile transparent cliquable : évite que la carte intercepte le défilement de la liste
                    // tout en permettant d'ouvrir la vue plein écran interactive d'un seul appui.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .semantics { contentDescription = "Agrandir la carte du parcours" }
                            .clickable { pleinEcran = true },
                    )
                    Surface(
                        onClick = { pleinEcran = true },
                        shape = RoundedCornerShape(50),
                        color = Washi.papierClair.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.Place,
                                contentDescription = null,
                                tint = Washi.sumi,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "Agrandir",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Washi.sumi,
                            )
                        }
                    }
                }
                LegendeCarteJournal(
                    alluresPresentes = alluresPresentes,
                    boucleFermee = boucleFermee,
                    distanceMetres = sortie.distanceMetres,
                )
            }
        }
    }

    if (pleinEcran) {
        DialogueCarteJournalPleinEcran(
            sortie = sortie,
            segments = segments,
            alluresPresentes = alluresPresentes,
            boucleFermee = boucleFermee,
            onFermer = { pleinEcran = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LegendeCarteJournal(
    alluresPresentes: List<Allure>,
    boucleFermee: Boolean,
    distanceMetres: Int?,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (alluresPresentes.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (allure in alluresPresentes) {
                    PastilleLegendeCarte(allure.couleurFoncee, allure.libelle)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PastilleLegendeCarte(Washi.matchaFonce, if (boucleFermee) "Départ / Arrivée" else "Départ")
                if (!boucleFermee) PastilleLegendeCarte(Washi.ume, "Arrivée")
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

@Composable
private fun PastilleLegendeCarte(couleur: Color, libelle: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(couleur))
        Text(libelle, style = MaterialTheme.typography.labelSmall, color = Washi.sumiDoux)
    }
}

@Composable
private fun DialogueCarteJournalPleinEcran(
    sortie: Sortie,
    segments: List<SegmentTraceAllure>,
    alluresPresentes: List<Allure>,
    boucleFermee: Boolean,
    onFermer: () -> Unit,
) {
    Dialog(
        onDismissRequest = onFermer,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(sortie.nomSeance, style = MaterialTheme.typography.titleMedium, color = Washi.sumi)
                        val resume = buildList {
                            add(Duree.chrono(sortie.dureeSecondes))
                            sortie.distanceMetres?.let { add(GeometrieGps.formaterDistance(it)) }
                        }.joinToString(" · ")
                        Text(resume, style = MaterialTheme.typography.bodySmall, color = Washi.sumiDoux)
                    }
                    IconButton(onClick = onFermer) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Fermer la carte",
                            tint = Washi.sumi,
                        )
                    }
                }
                CarteTraceJournal(
                    segments = segments,
                    interactive = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
                Surface(color = Washi.papierClair, tonalElevation = 2.dp) {
                    LegendeCarteJournal(
                        alluresPresentes = alluresPresentes,
                        boucleFermee = boucleFermee,
                        distanceMetres = sortie.distanceMetres,
                    )
                }
            }
        }
    }
}
