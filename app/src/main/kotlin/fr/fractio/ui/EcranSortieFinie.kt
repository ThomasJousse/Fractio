package fr.fractio.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.fractio.appli
import fr.fractio.core.Duree
import fr.fractio.core.GeometrieGps
import fr.fractio.sante.ResultatSyncSanteConnect
import fr.fractio.sortie.SortieEnDirect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun FinieSortie(vue: SortieEnDirect.Vue.Finie, onFermer: () -> Unit) {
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
                    val dureePrevue = vue.dureePrevueSecondes?.takeIf { vue.terminee && it > vue.dureeSecondes }
                    dureePrevue?.let { prevue ->
                        Text(
                            "sur ${Duree.chrono(prevue)} prévues",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Washi.sumiDoux,
                            textAlign = TextAlign.Center,
                        )
                    }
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
            RetourSyncSanteConnectFinSortie(
                etat = vue.etatSanteConnect,
                avaitDistance = vue.distanceMetres != null,
            )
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

@Composable
private fun RetourSyncSanteConnectFinSortie(
    etat: SortieEnDirect.EtatSyncFinSortie,
    avaitDistance: Boolean,
) {
    when (etat) {
        SortieEnDirect.EtatSyncFinSortie.NonApplicable -> Unit
        SortieEnDirect.EtatSyncFinSortie.EnCours -> {
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(
                    color = Washi.sumiDoux,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Envoi vers Santé Connect…",
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sumiDoux,
                    textAlign = TextAlign.Center,
                )
            }
        }
        is SortieEnDirect.EtatSyncFinSortie.Envoyee -> {
            Spacer(Modifier.height(6.dp))
            Text(
                messageResultatSanteConnect(
                    resultat = ResultatSyncSanteConnect.Envoye(etat.avecDistance),
                    avaitDistance = avaitDistance,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Washi.matchaFonce,
                textAlign = TextAlign.Center,
            )
        }
        is SortieEnDirect.EtatSyncFinSortie.Echec -> {
            Spacer(Modifier.height(6.dp))
            val texte = etat.resultat?.let {
                messageResultatSanteConnect(resultat = it, avaitDistance = avaitDistance)
            } ?: "Envoi vers Santé Connect non confirmé. Tu peux réessayer depuis le Journal."
            Text(
                texte,
                style = MaterialTheme.typography.bodySmall,
                color = Washi.sangoFonce,
                textAlign = TextAlign.Center,
            )
        }
    }
}
