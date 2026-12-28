package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.core.Bloc
import fr.fractio.core.Duree
import fr.fractio.core.Etape
import fr.fractio.core.REPETITIONS_MAX
import fr.fractio.core.REPETITIONS_MIN
import fr.fractio.core.Seance
import fr.fractio.core.TypePartie
import fr.fractio.core.dureeSecondes

@Composable
internal fun PartieEditeur(s: Seance, type: TypePartie, vm: EditeurViewModel) {
    val elements = s.partie(type)
    var blocASupprimer by remember { mutableStateOf<Bloc?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EnTetePartie(type, elements.sumOf { it.dureeSecondes() })
        ListeReordonnable(
            elements = elements,
            cle = { it.id },
            onDeplacer = { de, vers -> vm.deplacer(type, de, vers) },
        ) { element, poignee, _ ->
            when (element) {
                is Etape -> LigneEtape(
                    etape = element,
                    poignee = { Poignee(poignee) },
                    onModifier = { f -> vm.modifierEtape(type, element.id, f) },
                    onSupprimer = { vm.supprimer(type, element.id) },
                )
                is Bloc -> CarteBloc(
                    bloc = element,
                    poignee = { Poignee(poignee) },
                    type = type,
                    vm = vm,
                    onSupprimer = { blocASupprimer = element },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { vm.ajouterEtape(type) },
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = Washi.sumi),
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Étape", Modifier.padding(start = 6.dp))
            }
            FilledTonalButton(
                onClick = { vm.ajouterBloc(type) },
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Washi.fujiPale, contentColor = Washi.sumi),
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Bloc", Modifier.padding(start = 6.dp))
            }
        }
    }
    blocASupprimer?.let { b ->
        AlertDialog(
            onDismissRequest = { blocASupprimer = null },
            title = { Text("Supprimer ce bloc ?") },
            text = { Text("${b.repetitions} × ${b.etapes.size} étape(s), ${Duree.courte(b.dureeSecondes)}.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.supprimer(type, b.id)
                    blocASupprimer = null
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { blocASupprimer = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun LigneEtape(
    etape: Etape,
    poignee: @Composable () -> Unit,
    onModifier: ((Etape) -> Etape) -> Unit,
    onSupprimer: () -> Unit,
    dansBloc: Boolean = false,
) {
    var choixDuree by remember { mutableStateOf(false) }
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = if (dansBloc) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            poignee()
            SelecteurAllure(etape.allure, onChoix = { a -> onModifier { it.copy(allure = a) } })
            Spacer(Modifier.width(8.dp))
            Surface(
                onClick = { choixDuree = true },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    Duree.chrono(etape.dureeSecondes),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onSupprimer) {
                Icon(Icons.Default.Close, contentDescription = "Supprimer l'étape", tint = MaterialTheme.colorScheme.outline)
            }
        }
    }
    if (choixDuree) {
        DialogueDuree(
            initiale = etape.dureeSecondes,
            onValider = { d ->
                choixDuree = false
                onModifier { it.copy(dureeSecondes = d) }
            },
            onAnnuler = { choixDuree = false },
        )
    }
}

@Composable
private fun CarteBloc(
    bloc: Bloc,
    poignee: @Composable () -> Unit,
    type: TypePartie,
    vm: EditeurViewModel,
    onSupprimer: () -> Unit,
) {
    var choixRepetitions by remember { mutableStateOf(false) }
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = Washi.fujiPale,
    ) {
        Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                poignee()
                Text("Bloc", style = MaterialTheme.typography.titleMedium, color = Washi.fujiFonce)
                Spacer(Modifier.weight(1f))
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { vm.repetitions(type, bloc.id, bloc.repetitions - 1) },
                            enabled = bloc.repetitions > REPETITIONS_MIN,
                            modifier = Modifier
                                .size(48.dp)
                                .semantics { contentDescription = "Retirer une répétition au bloc" },
                        ) {
                            Text(
                                "−",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable(onClickLabel = "Modifier le nombre de répétitions") { choixRepetitions = true }
                                .semantics { contentDescription = "${bloc.repetitions} répétitions" }
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("${bloc.repetitions} ×", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                        }
                        IconButton(
                            onClick = { vm.repetitions(type, bloc.id, bloc.repetitions + 1) },
                            enabled = bloc.repetitions < REPETITIONS_MAX,
                            modifier = Modifier
                                .size(48.dp)
                                .semantics { contentDescription = "Ajouter une répétition au bloc" },
                        ) {
                            Text(
                                "+",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        }
                    }
                }
                IconButton(onClick = onSupprimer) {
                    Icon(Icons.Default.Close, contentDescription = "Supprimer le bloc", tint = Washi.fujiFonce)
                }
            }
            Spacer(Modifier.height(4.dp))
            ListeReordonnable(
                elements = bloc.etapes,
                cle = { it.id },
                onDeplacer = { de, vers -> vm.deplacerDansBloc(type, bloc.id, de, vers) },
                modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                espacement = 6.dp,
            ) { etape, poigneeEtape, _ ->
                LigneEtape(
                    etape = etape,
                    poignee = { Poignee(poigneeEtape) },
                    onModifier = { f -> vm.modifierEtape(type, etape.id, f) },
                    onSupprimer = { vm.supprimerEtapeBloc(type, bloc.id, etape.id) },
                    dansBloc = true,
                )
            }
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { vm.ajouterEtapeBloc(type, bloc.id) },
                    colors = ButtonDefaults.textButtonColors(contentColor = Washi.fujiFonce),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("Étape dans le bloc", Modifier.padding(start = 4.dp))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (bloc.etapes.isEmpty()) "Bloc vide" else Duree.courte(bloc.dureeSecondes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Washi.fujiFonce,
                )
            }
        }
    }
    if (choixRepetitions) {
        DialogueNombre(
            titre = "Nombre de répétitions",
            initial = bloc.repetitions,
            bornes = REPETITIONS_MIN..REPETITIONS_MAX,
            onValider = {
                choixRepetitions = false
                vm.repetitions(type, bloc.id, it)
            },
            onAnnuler = { choixRepetitions = false },
        )
    }
}
