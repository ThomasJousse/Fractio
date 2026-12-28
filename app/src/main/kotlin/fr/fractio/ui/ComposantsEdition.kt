package fr.fractio.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fr.fractio.core.DUREE_ETAPE_MAX
import fr.fractio.core.DUREE_ETAPE_MIN
import fr.fractio.core.Duree

/** Saisie d'une durée min:s, de 5 s à 99 min, avec des raccourcis. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialogueDuree(initiale: Int, onValider: (Int) -> Unit, onAnnuler: () -> Unit) {
    var minutes by remember { mutableStateOf((initiale / 60).toString()) }
    var secondes by remember { mutableStateOf((initiale % 60).toString().padStart(2, '0')) }
    val m = if (minutes.isEmpty()) 0 else minutes.toIntOrNull()
    val s = if (secondes.isEmpty()) 0 else secondes.toIntOrNull()
    val total = if ((minutes.isNotEmpty() || secondes.isNotEmpty()) && m != null && s != null && s in 0..59) m * 60 + s else null
    val valide = total != null && total in DUREE_ETAPE_MIN..DUREE_ETAPE_MAX
    AlertDialog(
        onDismissRequest = onAnnuler,
        title = { Text("Durée de l'étape") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minutes,
                        onValueChange = { minutes = it.filter(Char::isDigit).take(2) },
                        label = { Text("min") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    Text(":", style = MaterialTheme.typography.headlineMedium)
                    OutlinedTextField(
                        value = secondes,
                        onValueChange = { secondes = it.filter(Char::isDigit).take(2) },
                        label = { Text("s") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!valide) {
                    Text("Entre 0:05 et 99:00", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (raccourci in listOf(15, 30, 45, 60, 90, 120, 180, 300, 600, 900, 1200)) {
                        SuggestionChip(
                            onClick = { onValider(raccourci) },
                            label = { Text(Duree.chrono(raccourci)) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valide, onClick = { total?.let(onValider) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onAnnuler) { Text("Annuler") } },
    )
}

/** Saisie d'un nombre entier borné (répétitions d'un bloc). */
@Composable
fun DialogueNombre(titre: String, initial: Int, bornes: IntRange, onValider: (Int) -> Unit, onAnnuler: () -> Unit) {
    var texte by remember { mutableStateOf(initial.toString()) }
    val n = texte.toIntOrNull()
    val valide = n != null && n in bornes
    AlertDialog(
        onDismissRequest = onAnnuler,
        title = { Text(titre) },
        text = {
            OutlinedTextField(
                value = texte,
                onValueChange = { texte = it.filter(Char::isDigit).take(3) },
                singleLine = true,
                isError = !valide,
                supportingText = { Text("De ${bornes.first} à ${bornes.last}") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = { TextButton(enabled = valide, onClick = { n?.let(onValider) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onAnnuler) { Text("Annuler") } },
    )
}

/**
 * Colonne dont on réordonne les éléments en les glissant par leur poignée.
 * [contenu] reçoit le Modifier à poser sur la poignée.
 */
@Composable
fun <T> ListeReordonnable(
    elements: List<T>,
    cle: (T) -> Any,
    onDeplacer: (de: Int, vers: Int) -> Unit,
    modifier: Modifier = Modifier,
    espacement: Dp = 8.dp,
    contenu: @Composable (element: T, poignee: Modifier, enGlisse: Boolean) -> Unit,
) {
    val hauteurs = remember { mutableStateMapOf<Any, Int>() }
    var cleGlissee by remember { mutableStateOf<Any?>(null) }
    var decalage by remember { mutableFloatStateOf(0f) }
    val elementsActuels by rememberUpdatedState(elements)
    val deplacer by rememberUpdatedState(onDeplacer)
    val espacePx = with(LocalDensity.current) { espacement.toPx() }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(espacement)) {
        for (element in elements) {
            val k = cle(element)
            key(k) {
                val enGlisse = cleGlissee == k
                val poignee = Modifier.pointerInput(k) {
                    detectDragGestures(
                        onDragStart = {
                            cleGlissee = k
                            decalage = 0f
                        },
                        onDragEnd = {
                            cleGlissee = null
                            decalage = 0f
                        },
                        onDragCancel = {
                            cleGlissee = null
                            decalage = 0f
                        },
                        onDrag = { changement, delta ->
                            changement.consume()
                            decalage += delta.y
                            val liste = elementsActuels
                            val i = liste.indexOfFirst { cle(it) == k }
                            if (i < 0) return@detectDragGestures
                            val suivant = liste.getOrNull(i + 1)
                            val precedent = liste.getOrNull(i - 1)
                            if (suivant != null) {
                                val h = hauteurs[cle(suivant)] ?: 0
                                if (decalage > h / 2f) {
                                    deplacer(i, i + 1)
                                    decalage -= h + espacePx
                                    return@detectDragGestures
                                }
                            }
                            if (precedent != null) {
                                val h = hauteurs[cle(precedent)] ?: 0
                                if (decalage < -h / 2f) {
                                    deplacer(i, i - 1)
                                    decalage += h + espacePx
                                }
                            }
                        },
                    )
                }
                Box(
                    Modifier
                        .onSizeChanged { hauteurs[k] = it.height }
                        .zIndex(if (enGlisse) 1f else 0f)
                        .graphicsLayer { translationY = if (enGlisse) decalage else 0f }
                        .then(if (enGlisse) Modifier.shadow(8.dp, RoundedCornerShape(12.dp)) else Modifier),
                ) {
                    contenu(element, poignee, enGlisse)
                }
            }
        }
    }
}

/** Poignée de glisser-déposer. */
@Composable
fun Poignee(modifier: Modifier) {
    Box(modifier.size(40.dp), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Menu, contentDescription = "Glisser pour déplacer", tint = MaterialTheme.colorScheme.outline)
    }
}
