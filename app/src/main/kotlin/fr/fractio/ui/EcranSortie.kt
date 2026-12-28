package fr.fractio.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.fractio.core.COMPTE_A_REBOURS_SECONDES
import fr.fractio.core.Duree
import fr.fractio.core.EtapePlanifiee
import fr.fractio.core.GeometrieGps
import fr.fractio.core.Programme
import fr.fractio.gps.CarteBoucle
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.sortie.SortieService

/**
 * Ce qu'on voit en allumant l'écran pendant la sortie. Visible par-dessus l'écran
 * de verrouillage ; l'écran s'éteint normalement.
 */
@Composable
fun EcranSortie(
    vue: SortieEnDirect.Vue,
    onFermer: () -> Unit,
    onTerminerEtValider: (() -> Unit)? = null,
    onArreterSansValider: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val activite = context as? Activity
    val retour = compteurRetours()
    val actionArreter = onArreterSansValider ?: { SortieService.arreter(context) }
    val actionTerminerValider = onTerminerEtValider ?: { SortieService.terminerEtValider(context) }

    LaunchedEffect(retour) { SortieService.reveiller() }

    DisposableEffect(activite) {
        activite?.setShowWhenLocked(true)
        onDispose { activite?.setShowWhenLocked(false) }
    }
    // Pendant la sortie, « retour » range l'appli sans rien arrêter.
    BackHandler {
        if (vue is SortieEnDirect.Vue.Finie) onFermer() else activite?.moveTaskToBack(true)
    }

    // Tout le texte à l'encre sumi, quel que soit le fond.
    CompositionLocalProvider(LocalContentColor provides Washi.sumi) {
        when (vue) {
            is SortieEnDirect.Vue.Aucune -> Unit
            is SortieEnDirect.Vue.Preparation -> Preparation(vue.nomSeance, actionArreter)
            is SortieEnDirect.Vue.EnCours -> EnCours(
                vue = vue,
                onTerminerEtValider = actionTerminerValider,
                onArreterSansValider = actionArreter,
            )
            is SortieEnDirect.Vue.Finie -> FinieSortie(vue, onFermer)
        }
    }
}

@Composable
private fun Preparation(nom: String, onArreter: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Washi.papier)) {
        Seigaiha(Modifier.fillMaxSize(), fond = Washi.papier, trait = Washi.trait.copy(alpha = 0.5f), rayon = 30.dp)
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.weight(1f))
            EtiquetteSortie(nom, Washi.papierClair)
            Spacer(Modifier.height(28.dp))
            CircularProgressIndicator(color = Washi.ume, trackColor = Washi.sakuraPale, strokeCap = StrokeCap.Round)
            Spacer(Modifier.height(16.dp))
            Text("La voix s'échauffe…", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            BoutonMaintenir("Maintenir pour annuler", onArreter, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun EnCours(
    vue: SortieEnDirect.Vue.EnCours,
    onTerminerEtValider: () -> Unit,
    onArreterSansValider: () -> Unit,
) {
    val etat = vue.etat
    val guidage = vue.guidage
    var voirCarte by rememberSaveable { mutableStateOf(false) }
    var choixFinOuvert by rememberSaveable { mutableStateOf(false) }
    val departPasse = etat !is Programme.Etat.CompteARebours
    val cible = when (etat) {
        is Programme.Etat.EnCours -> etat.etape.allure.couleurFondSortie
        else -> Washi.papier
    }
    val fond by animateColorAsState(cible, tween(600), label = "fond")

    Box(Modifier.fillMaxSize().background(fond)) {
        Seigaiha(
            Modifier.fillMaxWidth().height(140.dp).align(Alignment.BottomCenter),
            fond = fond,
            trait = Washi.traitSeigaiha,
            rayon = 28.dp,
        )
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(vue.nomSeance, color = Washi.sumiDoux, style = MaterialTheme.typography.titleMedium)
            if (guidage != null) {
                Spacer(Modifier.height(8.dp))
                BandeauDirection(
                    guidage = guidage,
                    carteOuverte = voirCarte,
                    onBasculerCarte = { voirCarte = !voirCarte },
                )
            }
            if (voirCarte && guidage != null) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    Modifier.fillMaxWidth().weight(1f),
                    shape = MaterialTheme.shapes.large,
                    color = Washi.papierClair,
                ) {
                    CarteBoucle(
                        parcours = guidage.parcours,
                        position = guidage.position,
                        suivrePosition = true,
                        modifier = Modifier.fillMaxSize().clip(MaterialTheme.shapes.large),
                    )
                }
                Spacer(Modifier.height(14.dp))
            } else {
                when (etat) {
                    is Programme.Etat.CompteARebours -> CompteARebours(etat, vue.suivante)
                    is Programme.Etat.EnCours -> EtapeEnCours(etat, vue)
                    is Programme.Etat.Terminee -> Spacer(Modifier.weight(1f))
                }
            }
            if (vue.enAppel) {
                EtiquetteSortie("Appel en cours : sons coupés, le chrono continue", Washi.voileSortie)
                Spacer(Modifier.height(12.dp))
            }
            BoutonMaintenir(
                "Maintenir pour arrêter",
                onDeclenche = {
                    if (departPasse) choixFinOuvert = true else onArreterSansValider()
                },
                Modifier.fillMaxWidth(),
                fond = Washi.voileSortie,
                remplissage = Washi.sumi.copy(alpha = 0.25f),
                couleurTexte = Washi.sumi,
            )
        }
    }

    if (choixFinOuvert && departPasse) {
        DialogueChoixFinSortie(
            vue = vue,
            onTerminerEtValider = {
                choixFinOuvert = false
                onTerminerEtValider()
            },
            onArreterSansValider = {
                choixFinOuvert = false
                onArreterSansValider()
            },
            onContinuer = { choixFinOuvert = false },
        )
    }
}

@Composable
private fun ColumnScope.CompteARebours(etat: Programme.Etat.CompteARebours, premiere: EtapePlanifiee?) {
    Spacer(Modifier.weight(1f))
    AnneauSortie(
        progression = etat.restantMs / (COMPTE_A_REBOURS_SECONDES * 1000f),
        couleur = Washi.ume,
        piste = Washi.sakuraPale,
        modifier = Modifier.fillMaxWidth(0.78f),
    ) {
        Text("Départ dans", style = MaterialTheme.typography.titleLarge)
        Text(
            "${(etat.restantMs + 999) / 1000}",
            fontSize = 120.sp,
            lineHeight = 120.sp,
            fontWeight = FontWeight.Black,
            fontFamily = Nunito,
        )
    }
    premiere?.let {
        Spacer(Modifier.height(20.dp))
        EtiquetteSortie("Puis ${it.partie.libelle.lowercase()} : ${it.allure.libelle} ${Duree.chrono(it.dureeSecondes)}", it.allure.couleur)
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.EtapeEnCours(etat: Programme.Etat.EnCours, vue: SortieEnDirect.Vue.EnCours) {
    val e = etat.etape
    Spacer(Modifier.height(8.dp))
    EtiquetteSortie(e.partie.libelle, Washi.voileSortie)
    Spacer(Modifier.weight(1f))
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val cote = minOf(maxWidth * 0.9f, maxHeight * 0.88f, 380.dp)
        AnneauSortie(
            progression = etat.restantEtapeMs / (e.dureeSecondes * 1000f),
            couleur = if (Washi.estSombre) e.allure.couleurFrise else Washi.sumi.copy(alpha = 0.75f),
            piste = Washi.voileSortie,
            modifier = Modifier.width(cote),
            epaisseur = 16.dp,
        ) {
            Text(
                e.allure.libelle.uppercase(),
                fontSize = 46.sp,
                lineHeight = 48.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                maxLines = 1,
            )
            Text(
                Duree.chronoRestant(etat.restantEtapeMs),
                fontSize = 84.sp,
                lineHeight = 88.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = Nunito,
            )
            e.position?.let {
                Surface(shape = RoundedCornerShape(50), color = Washi.sumi, contentColor = Washi.papier) {
                    Text(
                        "${it.numero} / ${it.total}",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
    Spacer(Modifier.weight(1f))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PaveSortie("Reste", Duree.chronoRestant(etat.totalRestantMs), Modifier.weight(1f))
        PaveSortie("Étape", "${e.index + 1} / ${vue.nombreEtapes}", Modifier.weight(1f))
        vue.guidage?.let { g ->
            PaveSortie("Distance", GeometrieGps.formaterDistance(g.distanceParcourueMetres), Modifier.weight(1f))
        }
    }
    vue.suivante?.let {
        Spacer(Modifier.height(12.dp))
        EtiquetteSortie("Ensuite : ${it.allure.libelle} ${Duree.chrono(it.dureeSecondes)}", Washi.voileSortie)
    }
    Spacer(Modifier.height(16.dp))
}
