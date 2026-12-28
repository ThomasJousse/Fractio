package fr.fractio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import fr.fractio.core.Allure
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
    val interactionSource = remember { MutableInteractionSource() }
    var animation by remember { mutableStateOf<Job?>(null) }
    Box(
        modifier
            .height(64.dp)
            .clip(RoundedCornerShape(50))
            .background(fond)
            .indication(interactionSource, LocalIndication.current)
            .focusable(interactionSource = interactionSource)
            .onKeyEvent { evenement ->
                val toucheActivation = evenement.key == Key.Enter ||
                    evenement.key == Key.NumPadEnter ||
                    evenement.key == Key.Spacebar ||
                    evenement.key == Key.DirectionCenter
                if (toucheActivation && evenement.type == KeyEventType.KeyUp) {
                    declenche()
                    true
                } else {
                    false
                }
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = texte) {
                    declenche()
                    true
                }
            }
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

/** État de chargement discret affiché pendant une lecture initiale en base. */
@Composable
fun IndicateurChargementDiscret(
    texte: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = Washi.ume,
            trackColor = Washi.sakuraPale,
            strokeCap = StrokeCap.Round,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            texte,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
