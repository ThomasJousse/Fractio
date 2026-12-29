package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.fractio.core.Duree
import fr.fractio.core.GeometrieGps
import fr.fractio.core.OptionsDosageTrace
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PropositionSeanceTrace
import fr.fractio.core.Seance
import fr.fractio.core.StyleSeanceTrace
import fr.fractio.core.TypePartie
import fr.fractio.core.dureeSecondes
import fr.fractio.core.miseAPlat

/**
 * Étape 2 du flux « Partir d'un trajet GPS » :
 * récapitulatif du trajet, options interactives de dosage et 4 séances calibrées prêtes à
 * démarrer avec guidage ou à personnaliser dans l'éditeur.
 */
@Composable
internal fun ContenuPropositionsTrajet(
    etat: EtatTrajetGps,
    onModifierTrajet: () -> Unit,
    onBasculerPlusDeMarche: () -> Unit,
    onBasculerPlusDeFooting: () -> Unit,
    onBasculerPlusDeBlocs: () -> Unit,
    onReinitialiserDosage: () -> Unit,
    onLancer: (Seance, ParcoursBoucle) -> Unit,
    onPersonnaliser: (Seance) -> Unit,
    modifier: Modifier = Modifier,
) {
    val parcours = etat.parcours
    if (parcours == null || etat.propositions.isEmpty()) {
        Column(
            modifier = modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Aucun trajet sélectionné pour générer des séances.",
                style = MaterialTheme.typography.titleMedium,
                color = Washi.sumi,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onModifierTrajet,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Choisir un trajet")
            }
        }
        return
    }

    var stylesOuverts by remember { mutableStateOf(emptySet<StyleSeanceTrace>()) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "bandeau-trace") {
            BandeauRecapitulatifTrajet(
                etat = etat,
                parcours = parcours,
                onModifierTrajet = onModifierTrajet,
            )
        }

        item(key = "panneau-dosage") {
            PanneauDosageTrace(
                distanceMetres = parcours.distanceTotaleMetres,
                options = etat.optionsDosage,
                onBasculerPlusDeMarche = onBasculerPlusDeMarche,
                onBasculerPlusDeFooting = onBasculerPlusDeFooting,
                onBasculerPlusDeBlocs = onBasculerPlusDeBlocs,
                onReinitialiser = onReinitialiserDosage,
            )
        }

        items(etat.propositions, key = { it.style.name }) { proposition ->
            val ouvert = proposition.style in stylesOuverts
            CartePropositionSeance(
                proposition = proposition,
                ouvert = ouvert,
                onBasculer = {
                    stylesOuverts = if (ouvert) {
                        stylesOuverts - proposition.style
                    } else {
                        stylesOuverts + proposition.style
                    }
                },
                onDemarrer = { onLancer(proposition.seance, parcours) },
                onPersonnaliser = { onPersonnaliser(proposition.seance) },
            )
        }

        item(key = "marge-bas") {
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun BandeauRecapitulatifTrajet(
    etat: EtatTrajetGps,
    parcours: ParcoursBoucle,
    onModifierTrajet: () -> Unit,
) {
    val depart = etat.depart?.libelle ?: "Départ"
    val destination = etat.destination?.libelle ?: "Destination"
    val distance = GeometrieGps.formaterDistance(parcours.distanceTotaleMetres)
    val sousTitre = buildString {
        append("$depart → $destination")
        if (etat.rallongeActive) {
            append(" · +${GeometrieGps.formaterDistance(etat.rallongeMetres)}")
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = Washi.matchaPale,
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Default.Place,
                contentDescription = null,
                tint = Washi.matchaFonce,
                modifier = Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    "Trace choisie : $distance",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = Washi.sumi,
                )
                Text(
                    sousTitre,
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sumiDoux,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = onModifierTrajet,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Modifier")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PanneauDosageTrace(
    distanceMetres: Int,
    options: OptionsDosageTrace,
    onBasculerPlusDeMarche: () -> Unit,
    onBasculerPlusDeFooting: () -> Unit,
    onBasculerPlusDeBlocs: () -> Unit,
    onReinitialiser: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Dosage de séance",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Washi.sumi,
                    )
                    Text(
                        "Recalibre instantanément les 4 propositions sur ${GeometrieGps.formaterDistance(distanceMetres)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Washi.sumiDoux,
                    )
                }
                if (!options.estNeutre) {
                    TextButton(
                        onClick = onReinitialiser,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Réinitialiser")
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PuceDosage(
                    libelle = "+ de marche",
                    selectionnee = options.plusDeMarche,
                    onClick = onBasculerPlusDeMarche,
                )
                PuceDosage(
                    libelle = "+ de footing",
                    selectionnee = options.plusDeFooting,
                    onClick = onBasculerPlusDeFooting,
                )
                PuceDosage(
                    libelle = "+ de blocs",
                    selectionnee = options.plusDeBlocs,
                    onClick = onBasculerPlusDeBlocs,
                )
            }
        }
    }
}

@Composable
private fun PuceDosage(
    libelle: String,
    selectionnee: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selectionnee,
        onClick = onClick,
        label = {
            Text(
                libelle,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selectionnee) FontWeight.Bold else FontWeight.Medium,
            )
        },
        leadingIcon = if (selectionnee) {
            {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            null
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Washi.sakura,
            selectedLabelColor = Washi.sumi,
            selectedLeadingIconColor = Washi.sumi,
        ),
        modifier = Modifier.heightIn(min = 48.dp),
    )
}

@Composable
private fun CartePropositionSeance(
    proposition: PropositionSeanceTrace,
    ouvert: Boolean,
    onBasculer: () -> Unit,
    onDemarrer: () -> Unit,
    onPersonnaliser: () -> Unit,
) {
    val seance = proposition.seance
    val etapes = remember(seance) { seance.miseAPlat() }
    val (fondBadge, encreBadge) = proposition.style.couleurs()

    Surface(
        onClick = onBasculer,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(shape = RoundedCornerShape(50), color = fondBadge) {
                    Text(
                        proposition.style.libelle,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = encreBadge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
                Text(
                    "${Duree.courte(proposition.dureeSecondes)} · ~${GeometrieGps.formaterDistance(proposition.distanceEstimeeMetres)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = Washi.sumi,
                )
            }

            Text(
                proposition.resume,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Washi.ume,
            )

            Text(
                proposition.description,
                style = MaterialTheme.typography.bodyMedium,
                color = Washi.sumiDoux,
            )

            Frise(etapes, hauteur = 14.dp)

            val syntheseParties = TypePartie.entries.joinToString(" · ") { type ->
                val duree = seance.partie(type).sumOf { it.dureeSecondes() }
                "${type.libelle} ${Duree.courte(duree)}"
            }
            Text(
                syntheseParties,
                style = MaterialTheme.typography.bodySmall,
                color = Washi.sumiDoux,
            )

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (ouvert) "Masquer le détail" else "Voir les étapes (${seance.nombreEtapesJouees})",
                    style = MaterialTheme.typography.labelLarge,
                    color = Washi.sumiDoux,
                )
                Icon(
                    if (ouvert) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Washi.sumiDoux,
                )
            }

            if (ouvert) {
                HorizontalDivider(color = Washi.trait)
                DetailSeance(seance)
            }

            Spacer(Modifier.height(2.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onPersonnaliser,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Personnaliser ${proposition.style.libelle}" },
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Personnaliser", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = onDemarrer,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Washi.sumi,
                        contentColor = Washi.papier,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Démarrer ${proposition.style.libelle}" },
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Démarrer", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun StyleSeanceTrace.couleurs(): Pair<Color, Color> = when (this) {
    StyleSeanceTrace.ALTERNANCE_DOUCE -> Washi.matchaPale to Washi.matchaFonce
    StyleSeanceTrace.ENDURANCE_CONTINUE -> Washi.mizuPale to Washi.mizuFonce
    StyleSeanceTrace.FRACTIONNE_RYTHME -> Washi.sangoPale to Washi.sangoFonce
    StyleSeanceTrace.FARTLEK_VARIATIONS -> Washi.kuchinashiPale to Washi.kuchinashiFonce
}
