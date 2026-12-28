package fr.fractio.ui

import android.app.Activity
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.fractio.appli
import fr.fractio.core.AnnoncesGps
import fr.fractio.core.COMPTE_A_REBOURS_SECONDES
import fr.fractio.core.Duree
import fr.fractio.core.EtapePlanifiee
import fr.fractio.core.EtatGuidage
import fr.fractio.core.GeometrieGps
import fr.fractio.core.Programme
import fr.fractio.gps.CarteBoucle
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.sortie.SortieService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Ce qu'on voit en allumant l'écran pendant la sortie. Visible par-dessus l'écran
 * de verrouillage ; l'écran s'éteint normalement.
 */
@Composable
fun EcranSortie(vue: SortieEnDirect.Vue, onFermer: () -> Unit) {
    val context = LocalContext.current
    val activite = context as? Activity
    val retour = compteurRetours()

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
            is SortieEnDirect.Vue.Preparation -> Preparation(vue.nomSeance) { SortieService.arreter(context) }
            is SortieEnDirect.Vue.EnCours -> EnCours(vue) { SortieService.arreter(context) }
            is SortieEnDirect.Vue.Finie -> Finie(vue, onFermer)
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
            Etiquette(nom, Washi.papierClair)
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
private fun EnCours(vue: SortieEnDirect.Vue.EnCours, onArreter: () -> Unit) {
    val etat = vue.etat
    val guidage = vue.guidage
    var voirCarte by rememberSaveable { mutableStateOf(false) }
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
                Etiquette("Appel en cours : sons coupés, le chrono continue", Washi.voileSortie)
                Spacer(Modifier.height(12.dp))
            }
            BoutonMaintenir(
                "Maintenir pour arrêter",
                onArreter,
                Modifier.fillMaxWidth(),
                fond = Washi.voileSortie,
                remplissage = Washi.sumi.copy(alpha = 0.25f),
                couleurTexte = Washi.sumi,
            )
        }
    }
}

@Composable
private fun BandeauDirection(
    guidage: EtatGuidage,
    carteOuverte: Boolean,
    onBasculerCarte: () -> Unit,
) {
    val instr = guidage.prochaineInstruction
    val texte = when {
        guidage.recalculEnCours -> "Recalcul de l'itinéraire…"
        guidage.horsParcours -> "Hors parcours"
        instr != null -> AnnoncesGps.annonceDirection(instr)
        else -> "Retour à l'arrivée"
    }
    val fleche = when {
        guidage.horsParcours || guidage.recalculEnCours -> "↺"
        instr != null -> AnnoncesGps.fleche(instr.direction)
        else -> "⚑"
    }
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (guidage.horsParcours) Washi.sangoPale else Washi.voileSortie,
        contentColor = Washi.sumi,
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(fleche, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            Spacer(Modifier.width(10.dp))
            Text(
                texte,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Surface(
                onClick = onBasculerCarte,
                shape = RoundedCornerShape(50),
                color = Washi.sumi,
                contentColor = Washi.papier,
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (carteOuverte) Icons.Default.Close else Icons.Default.Place,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (carteOuverte) "Chrono" else "Carte", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** Petite étiquette arrondie. */
@Composable
private fun Etiquette(texte: String, fond: Color) {
    Surface(shape = RoundedCornerShape(50), color = fond, contentColor = Washi.sumi) {
        Text(
            texte,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** Anneau qui se vide au fil de l'étape, le contenu au centre. */
@Composable
private fun Anneau(
    progression: Float,
    couleur: Color,
    piste: Color,
    modifier: Modifier = Modifier,
    epaisseur: Dp = 14.dp,
    contenu: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val e = epaisseur.toPx()
            val trait = Stroke(width = e, cap = StrokeCap.Round)
            val decalage = androidx.compose.ui.geometry.Offset(e / 2, e / 2)
            val taille = androidx.compose.ui.geometry.Size(size.width - e, size.height - e)
            drawArc(piste, 0f, 360f, useCenter = false, topLeft = decalage, size = taille, style = Stroke(width = e))
            if (progression > 0f) {
                drawArc(couleur, -90f, 360f * progression.coerceIn(0f, 1f), useCenter = false, topLeft = decalage, size = taille, style = trait)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = contenu)
    }
}

@Composable
private fun ColumnScope.CompteARebours(etat: Programme.Etat.CompteARebours, premiere: EtapePlanifiee?) {
    Spacer(Modifier.weight(1f))
    Anneau(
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
        Etiquette("Puis ${it.partie.libelle.lowercase()} : ${it.allure.libelle} ${Duree.chrono(it.dureeSecondes)}", it.allure.couleur)
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.EtapeEnCours(etat: Programme.Etat.EnCours, vue: SortieEnDirect.Vue.EnCours) {
    val e = etat.etape
    Spacer(Modifier.height(8.dp))
    Etiquette(e.partie.libelle, Washi.voileSortie)
    Spacer(Modifier.weight(1f))
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val cote = minOf(maxWidth * 0.9f, maxHeight * 0.88f, 380.dp)
        Anneau(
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
        Pave("Reste", Duree.chronoRestant(etat.totalRestantMs), Modifier.weight(1f))
        Pave("Étape", "${e.index + 1} / ${vue.nombreEtapes}", Modifier.weight(1f))
        vue.guidage?.let { g ->
            Pave("Distance", GeometrieGps.formaterDistance(g.distanceParcourueMetres), Modifier.weight(1f))
        }
    }
    vue.suivante?.let {
        Spacer(Modifier.height(12.dp))
        Etiquette("Ensuite : ${it.allure.libelle} ${Duree.chrono(it.dureeSecondes)}", Washi.voileSortie)
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun Pave(titre: String, valeur: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = Washi.voileSortie, contentColor = Washi.sumi) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(titre, style = MaterialTheme.typography.labelMedium, color = Washi.sumiDoux)
            Text(valeur, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun Finie(vue: SortieEnDirect.Vue.Finie, onFermer: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ressenti by rememberSaveable(vue.sortieId) { mutableStateOf<Int?>(null) }
    var note by rememberSaveable(vue.sortieId) { mutableStateOf("") }
    var enEnregistrement by remember { mutableStateOf(false) }
    var erreurEnregistrement by remember { mutableStateOf<String?>(null) }
    val aSaisiRessenti = vue.sortieId != null && (ressenti != null || note.isNotBlank())

    Box(Modifier.fillMaxSize().background(Washi.papier)) {
        Seigaiha(
            Modifier.fillMaxWidth().height(180.dp).align(Alignment.BottomCenter),
            fond = Washi.papier,
            trait = Washi.trait.copy(alpha = 0.45f),
            rayon = 28.dp,
        )
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            EstampeFuji(Modifier.width(200.dp).height(136.dp))
            Spacer(Modifier.height(20.dp))
            if (vue.terminee) {
                Text("お疲れさま", style = MaterialTheme.typography.titleMedium, color = Washi.ume, letterSpacing = 4.sp)
            }
            Text(
                if (vue.terminee) "Séance terminée" else "Sortie arrêtée",
                style = MaterialTheme.typography.headlineLarge,
            )
            Text(vue.nomSeance, style = MaterialTheme.typography.titleMedium, color = Washi.sumiDoux)
            Spacer(Modifier.height(20.dp))
            Surface(
                shape = MaterialTheme.shapes.large,
                color = if (vue.terminee) Washi.matchaPale else Washi.sangoPale,
            ) {
                Column(Modifier.padding(horizontal = 28.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Duree.chrono(vue.dureeSecondes), fontSize = 56.sp, fontWeight = FontWeight.Black, fontFamily = Nunito)
                    vue.distanceMetres?.let { d ->
                        Text(
                            GeometrieGps.formaterDistance(d),
                            style = MaterialTheme.typography.titleLarge,
                            color = Washi.sumiDoux,
                        )
                    }
                    vue.etapeAtteinte?.let {
                        Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Notée au journal.", color = Washi.sumiDoux)
            if (vue.sortieId != null) {
                Spacer(Modifier.height(18.dp))
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = Washi.papierClair,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelecteurRessenti(
                        ressenti = ressenti,
                        onChoisir = {
                            ressenti = it
                            erreurEnregistrement = null
                        },
                        note = note,
                        onNoteChange = {
                            note = it
                            erreurEnregistrement = null
                        },
                        modifier = Modifier.padding(16.dp),
                    )
                }
                erreurEnregistrement?.let { msg ->
                    Spacer(Modifier.height(8.dp))
                    Text(msg, color = Washi.sangoFonce, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(24.dp))
            Button(
                enabled = !enEnregistrement,
                onClick = {
                    val sortieId = vue.sortieId
                    if (sortieId == null || !aSaisiRessenti) {
                        onFermer()
                    } else {
                        enEnregistrement = true
                        erreurEnregistrement = null
                        scope.launch {
                            try {
                                context.appli.depot.mettreAJourRessenti(sortieId, ressenti, note)
                                onFermer()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w("FractioSortie", "Échec de l'enregistrement du ressenti", e)
                                erreurEnregistrement = "Impossible d'enregistrer le ressenti. Réessaie."
                            } finally {
                                enEnregistrement = false
                            }
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Washi.sumi, contentColor = Washi.papier),
                modifier = Modifier.height(52.dp),
            ) {
                if (enEnregistrement) {
                    CircularProgressIndicator(
                        color = Washi.papier,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    if (aSaisiRessenti) "Enregistrer et fermer" else "Fermer",
                    Modifier.padding(horizontal = 24.dp),
                )
            }
        }
    }
}
