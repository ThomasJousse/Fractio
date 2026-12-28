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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.fractio.core.BoucleFavorite
import fr.fractio.core.GeometrieGps

/** Bandeau compact permettant d'ouvrir la liste des boucles favorites hors-ligne. */
@Composable
internal fun BarreBouclesFavorites(
    nombre: Int,
    boucleActive: BoucleFavorite?,
    onOuvrirListe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onOuvrirListe,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (boucleActive != null) Washi.sakuraPale else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            1.dp,
            if (boucleActive != null) Washi.ume.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Default.Favorite,
                contentDescription = null,
                tint = Washi.ume,
                modifier = Modifier.size(18.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    boucleActive?.nom ?: "Boucles hors-ligne ($nombre)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Washi.sumi,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (boucleActive != null) {
                        "Boucle favorite active · sans réseau"
                    } else {
                        "Rejoue une boucle enregistrée sans connexion"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sumiDoux,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(shape = RoundedCornerShape(50), color = Washi.papierClair) {
                Text(
                    if (boucleActive != null) "Changer" else "Choisir",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Washi.sumi,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/** Dialogue pour nommer et enregistrer une boucle GPS en favori hors-ligne. */
@Composable
internal fun DialogueEnregistrerBoucle(
    nomInitial: String,
    distanceMetres: Int,
    onConfirmer: (String) -> Unit,
    onFermer: () -> Unit,
) {
    var nom by remember(nomInitial) { mutableStateOf(nomInitial) }

    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text("Enregistrer cette boucle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Boucle de ${GeometrieGps.formaterDistance(distanceMetres)} disponible ensuite sans réseau depuis l'écran de départ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sumiDoux,
                )
                OutlinedTextField(
                    value = nom,
                    onValueChange = { if (it.length <= 60) nom = it },
                    label = { Text("Nom de la boucle") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirmer(nom.trim().ifEmpty { nomInitial }) },
            ) {
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onFermer) { Text("Annuler") }
        },
    )
}

/** Dialogue listant les boucles favorites enregistrées pour en charger ou en supprimer une. */
@Composable
internal fun DialogueChoisirBoucleFavorite(
    boucles: List<BoucleFavorite>,
    activeId: String?,
    onSelectionner: (BoucleFavorite) -> Unit,
    onSupprimer: (BoucleFavorite) -> Unit,
    onFermer: () -> Unit,
) {
    var aSupprimer by remember { mutableStateOf<BoucleFavorite?>(null) }

    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text("Boucles hors-ligne") },
        text = {
            if (boucles.isEmpty()) {
                Text(
                    "Aucune boucle enregistrée pour le moment.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Washi.sumiDoux,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(boucles, key = { it.id }) { boucle ->
                        val active = boucle.id == activeId
                        Surface(
                            onClick = {
                                onSelectionner(boucle)
                                onFermer()
                            },
                            shape = MaterialTheme.shapes.medium,
                            color = if (active) Washi.matchaPale else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (active) Washi.matchaFonce else MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        boucle.nom,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Washi.sumi,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val rep = boucle.parcours.instructions.size
                                    val infoRep = if (rep > 0) " · $rep repères" else ""
                                    Text(
                                        "${GeometrieGps.formaterDistance(boucle.parcours.distanceTotaleMetres)}$infoRep",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Washi.sumiDoux,
                                    )
                                }
                                if (active) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "Boucle sélectionnée",
                                        tint = Washi.matchaFonce,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                IconButton(onClick = { aSupprimer = boucle }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Supprimer ${boucle.nom}",
                                        tint = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onFermer) { Text("Fermer") }
        },
    )

    aSupprimer?.let { cible ->
        AlertDialog(
            onDismissRequest = { aSupprimer = null },
            title = { Text("Supprimer cette boucle ?") },
            text = { Text(cible.nom) },
            confirmButton = {
                TextButton(onClick = {
                    onSupprimer(cible)
                    aSupprimer = null
                }) { Text("Supprimer") }
            },
            dismissButton = {
                TextButton(onClick = { aSupprimer = null }) { Text("Annuler") }
            },
        )
    }
}
