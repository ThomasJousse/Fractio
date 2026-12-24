package fr.fractio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import fr.fractio.core.Allure
import fr.fractio.core.DUREE_ETAPE_MAX
import fr.fractio.core.DUREE_ETAPE_MIN
import fr.fractio.core.Duree
import fr.fractio.core.EtapePlanifiee
import fr.fractio.core.TypePartie
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Frise colorée par allure, de l'échauffement au retour au calme ; un espace sépare les parties. */
@Composable
fun Frise(etapes: List<EtapePlanifiee>, modifier: Modifier = Modifier, hauteur: Dp = 18.dp) {
    val total = etapes.lastOrNull()?.finSecondes ?: 0
    val vide = MaterialTheme.colorScheme.surfaceVariant
    val separateur = MaterialTheme.colorScheme.surfaceContainerLowest
    val traitEtape = if (Washi.estSombre) Washi.papier.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.45f)
    val couleurs = Allure.entries.associateWith { it.couleurFrise }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(hauteur)
            .clip(RoundedCornerShape(50)),
    ) {
        if (total == 0) {
            drawRoundRect(vide, cornerRadius = CornerRadius(size.height / 2))
            return@Canvas
        }
        val parSeconde = size.width / total
        for (e in etapes) {
            drawRect(
                couleurs.getValue(e.allure),
                topLeft = Offset(e.debutSecondes * parSeconde, 0f),
                size = Size(e.dureeSecondes * parSeconde + 0.5f, size.height),
            )
        }
        // Liseré fin entre deux étapes, espace franc entre deux parties.
        for (e in etapes) {
            if (e.index == 0) continue
            val x = e.debutSecondes * parSeconde
            if (e.premiereDeLaPartie) {
                drawRect(separateur, topLeft = Offset(x - 1.5.dp.toPx(), 0f), size = Size(3.dp.toPx(), size.height))
            } else if (e.dureeSecondes * parSeconde > 3.dp.toPx()) {
                drawRect(traitEtape, topLeft = Offset(x - 0.5.dp.toPx(), 0f), size = Size(1.dp.toPx(), size.height))
            }
        }
    }
}

/** Pastille d'allure : un appui ouvre la liste des 5 allures. */
@Composable
fun SelecteurAllure(allure: Allure, onChoix: (Allure) -> Unit, modifier: Modifier = Modifier) {
    var ouvert by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(
            color = allure.couleur,
            contentColor = allure.couleurTexte,
            shape = RoundedCornerShape(50),
            modifier = Modifier.clickable { ouvert = true },
        ) {
            Row(
                Modifier.padding(start = 10.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(allure.couleurFoncee))
                Spacer(Modifier.width(8.dp))
                Text(allure.libelle, fontWeight = FontWeight.ExtraBold)
                Text(" ▾", color = allure.couleurTexte.copy(alpha = 0.6f))
            }
        }
        DropdownMenu(expanded = ouvert, onDismissRequest = { ouvert = false }) {
            for (a in Allure.entries) {
                DropdownMenuItem(
                    text = { Text(a.libelle) },
                    leadingIcon = {
                        Box(
                            Modifier.size(22.dp).clip(CircleShape).background(a.couleur),
                            contentAlignment = Alignment.Center,
                        ) { Box(Modifier.size(8.dp).clip(CircleShape).background(a.couleurFoncee)) }
                    },
                    onClick = {
                        ouvert = false
                        onChoix(a)
                    },
                )
            }
        }
    }
}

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

/** Bouton qu'il faut maintenir [dureeMs] pour déclencher l'action : pas d'arrêt par accident. */
@Composable
fun BoutonMaintenir(
    texte: String,
    onDeclenche: () -> Unit,
    modifier: Modifier = Modifier,
    dureeMs: Int = 1500,
    fond: Color = Washi.sangoPale,
    remplissage: Color = Washi.sango,
    couleurTexte: Color = Washi.sumi,
) {
    val progression = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val declenche by rememberUpdatedState(onDeclenche)
    var animation by remember { mutableStateOf<Job?>(null) }
    Box(
        modifier
            .height(64.dp)
            .clip(RoundedCornerShape(50))
            .background(fond)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        animation?.cancel()
                        animation = scope.launch {
                            progression.animateTo(1f, tween(dureeMs, easing = LinearEasing))
                            declenche()
                            progression.snapTo(0f)
                        }
                        tryAwaitRelease()
                        if (progression.value < 1f) {
                            animation?.cancel()
                            scope.launch { progression.animateTo(0f, tween(200)) }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(progression.value)
                .background(remplissage),
        )
        Text(texte, color = couleurTexte, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}

/** Un compteur qui change à chaque retour sur l'écran (pour relire un état système). */
@Composable
fun compteurRetours(): Int {
    var n by remember { mutableIntStateOf(0) }
    val proprietaire = LocalLifecycleOwner.current
    DisposableEffect(proprietaire) {
        val observateur = LifecycleEventObserver { _, evenement ->
            if (evenement == Lifecycle.Event.ON_RESUME) n++
        }
        proprietaire.lifecycle.addObserver(observateur)
        onDispose { proprietaire.lifecycle.removeObserver(observateur) }
    }
    return n
}

@Composable
fun EnTetePartie(type: TypePartie, dureeSecondes: Int) {
    val (fond, encre) = when (type) {
        TypePartie.ECHAUFFEMENT -> Washi.mizuPale to Washi.mizuFonce
        TypePartie.CORPS -> Washi.sakuraPale to Washi.ume
        TypePartie.RETOUR_AU_CALME -> Washi.matchaPale to Washi.matchaFonce
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(fond), contentAlignment = Alignment.Center) {
            Text("${type.ordinal + 1}", color = encre, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.width(12.dp))
        Text(type.libelle, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        Surface(shape = RoundedCornerShape(50), color = fond) {
            Text(
                if (dureeSecondes > 0) Duree.courte(dureeSecondes) else "vide",
                style = MaterialTheme.typography.labelLarge,
                color = encre,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}
