package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.fractio.core.RessentiSortie
import fr.fractio.core.Sortie

@Composable
internal fun couleursRessenti(rpe: Int): Pair<Color, Color> = when (rpe) {
    1 -> Washi.matchaPale to Washi.matchaFonce
    2 -> Washi.mizuPale to Washi.mizuFonce
    3 -> Washi.kuchinashiPale to Washi.kuchinashiFonce
    4 -> Washi.sangoPale to Washi.sangoFonce
    5 -> Washi.sakuraPale to Washi.nadeshikoFonce
    else -> Washi.papierFonce to Washi.sumiDoux
}

@Composable
internal fun PastilleRessenti(
    rpe: Int,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val valide = RessentiSortie.normaliserRpe(rpe) ?: return
    val (fond, encre) = couleursRessenti(valide)
    val texte = if (compact) "RPE $valide/5" else "RPE $valide/5 · ${RessentiSortie.libelle(valide)}"
    Surface(modifier = modifier, shape = RoundedCornerShape(50), color = fond) {
        Text(
            texte,
            style = MaterialTheme.typography.labelMedium,
            color = encre,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

@Composable
internal fun SelecteurRessenti(
    ressenti: Int?,
    onChoisir: (Int?) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Ressenti (RPE)", style = MaterialTheme.typography.labelLarge, color = Washi.sumi)
            val libelle = ressenti?.let { "$it/5 · ${RessentiSortie.libelle(it)}" } ?: "Non renseigné"
            val couleur = ressenti?.let { couleursRessenti(it).second } ?: Washi.sumiDoux
            Text(libelle, style = MaterialTheme.typography.labelMedium, color = couleur)
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (valeur in RessentiSortie.echelle) {
                val estChoisi = ressenti == valeur
                val (fond, encre) = couleursRessenti(valeur)
                val description = "RPE $valeur sur 5, ${RessentiSortie.libelle(valeur)}"
                Surface(
                    onClick = { onChoisir(if (estChoisi) null else valeur) },
                    shape = MaterialTheme.shapes.medium,
                    color = if (estChoisi) encre else fond,
                    contentColor = if (estChoisi) Washi.papier else encre,
                    border = BorderStroke(
                        width = if (estChoisi) 2.dp else 1.dp,
                        color = if (estChoisi) encre else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .semantics {
                            role = Role.RadioButton
                            selected = estChoisi
                            contentDescription = description
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "$valeur",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                        )
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Très facile", style = MaterialTheme.typography.labelSmall, color = Washi.sumiDoux)
            Text("Très dur", style = MaterialTheme.typography.labelSmall, color = Washi.sumiDoux)
        }

        OutlinedTextField(
            value = note,
            onValueChange = { texte ->
                onNoteChange(texte.take(RessentiSortie.NOTE_MAX_CARACTERES))
            },
            label = { Text("Note courte (optionnel)") },
            placeholder = { Text("Ex. bonnes sensations, jambes lourdes…") },
            maxLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "${note.length} / ${RessentiSortie.NOTE_MAX_CARACTERES}",
            style = MaterialTheme.typography.labelSmall,
            color = Washi.sumiDoux,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.End,
        )
    }
}

@Composable
internal fun CarteRessentiJournal(
    sortie: Sortie,
    onModifier: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rpe = RessentiSortie.normaliserRpe(sortie.ressenti)
    val note = RessentiSortie.normaliserNote(sortie.note)
    val aUnContenu = rpe != null || note != null
    val fond = rpe?.let { couleursRessenti(it).first } ?: Washi.papierFonce

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = fond,
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Ressenti & note",
                    style = MaterialTheme.typography.labelSmall,
                    color = rpe?.let { couleursRessenti(it).second } ?: Washi.sumiDoux,
                )
                TextButton(onClick = onModifier) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (aUnContenu) "Modifier" else "Ajouter")
                }
            }
            if (rpe != null) {
                PastilleRessenti(rpe = rpe, compact = false)
            }
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodyMedium, color = Washi.sumi)
            } else if (!aUnContenu) {
                Text(
                    "Ajoute ton ressenti (1 à 5) pour affiner l'adaptation automatique de la charge.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sumiDoux,
                )
            }
        }
    }
}

@Composable
internal fun DialogueRessenti(
    sortie: Sortie,
    onConfirmer: (Int?, String?) -> Unit,
    onFermer: () -> Unit,
) {
    var ressenti by rememberSaveable(sortie.id) { mutableStateOf(RessentiSortie.normaliserRpe(sortie.ressenti)) }
    var note by rememberSaveable(sortie.id) { mutableStateOf(sortie.note.orEmpty()) }

    Dialog(
        onDismissRequest = onFermer,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Ressenti & note",
                    style = MaterialTheme.typography.headlineSmall,
                    color = AlertDialogDefaults.titleContentColor,
                )
                Text(
                    sortie.nomSeance,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SelecteurRessenti(
                    ressenti = ressenti,
                    onChoisir = { ressenti = it },
                    note = note,
                    onNoteChange = { note = it },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onFermer) { Text("Annuler") }
                    TextButton(onClick = { onConfirmer(ressenti, note) }) { Text("Enregistrer") }
                }
            }
        }
    }
}
