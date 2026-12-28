package fr.fractio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.appli
import fr.fractio.core.AnalyseurTendancesJournal
import fr.fractio.core.CalculateurBilanGlobal
import fr.fractio.core.Duree
import fr.fractio.core.FiltreJournal
import fr.fractio.core.GeometrieGps
import fr.fractio.core.JournalFiltres
import fr.fractio.core.PeriodeBilan
import fr.fractio.core.Sortie
import fr.fractio.gps.PartageGpx
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

@Composable
fun EcranJournal(
    modifier: Modifier = Modifier,
    maintenantEpochMs: () -> Long = System::currentTimeMillis,
) {
    val context = LocalContext.current
    val depot = context.appli.depot
    val syncSanteConnect = context.appli.syncSanteConnect
    val journal by depot.journal.collectAsStateWithLifecycle(initialValue = null)
    val profilVitesses by context.appli.reglages.profilVitesses.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var aSupprimer by remember { mutableStateOf<Sortie?>(null) }
    var aEnregistrerBoucle by remember { mutableStateOf<Sortie?>(null) }
    var aModifierRessenti by remember { mutableStateOf<Sortie?>(null) }
    var envoisSanteEnCours by remember { mutableStateOf(emptySet<String>()) }
    var retoursSanteConnect by remember { mutableStateOf<Map<String, EtatRetourSanteConnect>>(emptyMap()) }
    var sortieOuverte by rememberSaveable { mutableStateOf<String?>(null) }
    var filtreActif by rememberSaveable { mutableStateOf(FiltreJournal.TOUTES) }
    var periodeBilan by rememberSaveable { mutableStateOf(PeriodeBilan.TOUT) }

    val retour = compteurRetours()
    val horodatageCourantMs = remember(retour) { maintenantEpochMs() }
    val dateReference = remember(horodatageCourantMs) {
        val zone = ZoneId.systemDefault()
        Instant.ofEpochMilli(horodatageCourantMs).atZone(zone).toLocalDate() to zone
    }
    val horodatageReferenceMs = remember(dateReference) { horodatageCourantMs }

    val liste = journal
    val comptages = remember(liste) { liste?.let(JournalFiltres::compter).orEmpty() }
    val listeFiltree = remember(liste, filtreActif) { liste?.let { JournalFiltres.filtrer(it, filtreActif) } }
    val bilanGlobal = remember(liste, periodeBilan, horodatageReferenceMs) {
        if (liste.isNullOrEmpty()) null else CalculateurBilanGlobal.calculer(liste, periodeBilan, horodatageReferenceMs)
    }
    val tendances = remember(liste, profilVitesses, horodatageReferenceMs) {
        if (liste.isNullOrEmpty()) null else AnalyseurTendancesJournal.calculer(liste, profilVitesses, horodatageReferenceMs)
    }
    val sousTitre = remember(liste, listeFiltree, filtreActif) {
        formaterSousTitreJournal(liste, listeFiltree, filtreActif)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { margesInternes ->
        LazyColumn(
            Modifier.fillMaxSize().padding(margesInternes).background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "bandeau") {
                Bandeau(
                    titre = "Journal",
                    sousTitre = sousTitre,
                    fond = Washi.mizuPale,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                )
            }
            when {
                liste == null -> item(key = "chargement") {
                    IndicateurChargementDiscret("Chargement du journal…")
                }
                liste.isEmpty() -> item(key = "vide") {
                    EtatJournalVide()
                }
                else -> {
                    bilanGlobal?.let { donneesBilan ->
                        item(key = "bilan-global") {
                            CarteBilanGlobal(
                                bilan = donneesBilan,
                                periodeActive = periodeBilan,
                                onChoixPeriode = { periodeBilan = it },
                                modifier = Modifier.padding(horizontal = 16.dp),
                                maintenantEpochMs = horodatageReferenceMs,
                            )
                        }
                    }
                    tendances?.let { donneesTendances ->
                        item(key = "tendances") {
                            CarteTendancesJournal(
                                tendances = donneesTendances,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    item(key = "filtres") {
                        BarreFiltresJournal(
                            filtreActif = filtreActif,
                            comptages = comptages,
                            onChoix = { filtreActif = it },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    val visibles = listeFiltree.orEmpty()
                    if (visibles.isEmpty()) {
                        item(key = "vide-filtre") {
                            EtatJournalFiltreVide(
                                filtreActif = filtreActif,
                                onReinitialiser = { filtreActif = FiltreJournal.TOUTES },
                            )
                        }
                    } else {
                        items(visibles, key = { it.id }) { sortie ->
                            val ouverte = sortieOuverte == sortie.id
                            LigneJournal(
                                sortie = sortie,
                                ouverte = ouverte,
                                envoiSanteEnCours = sortie.id in envoisSanteEnCours,
                                retourSanteConnect = retoursSanteConnect[sortie.id],
                                onBasculer = { sortieOuverte = if (ouverte) null else sortie.id },
                                onEnvoyerSanteConnect = {
                                    if (sortie.id !in envoisSanteEnCours) {
                                        envoisSanteEnCours = envoisSanteEnCours + sortie.id
                                        retoursSanteConnect = retoursSanteConnect - sortie.id
                                        scope.launch {
                                            try {
                                                val retourEnvoi = envoyerSortieSanteConnect(syncSanteConnect, sortie)
                                                retoursSanteConnect = retoursSanteConnect + (sortie.id to retourEnvoi)
                                            } finally {
                                                envoisSanteEnCours = envoisSanteEnCours - sortie.id
                                            }
                                        }
                                    }
                                },
                                onModifierRessenti = { aModifierRessenti = sortie },
                                onEnregistrerBoucle = { aEnregistrerBoucle = sortie },
                                onExporterGpx = {
                                    PartageGpx.partager(context, sortie).onFailure { err ->
                                        scope.launch {
                                            snackbar.showSnackbar(err.message ?: "Impossible d'exporter en GPX.")
                                        }
                                    }
                                },
                                onSupprimer = { aSupprimer = sortie },
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    DialoguesJournal(
        depot = depot,
        scope = scope,
        snackbar = snackbar,
        aEnregistrerBoucle = aEnregistrerBoucle,
        onFermerEnregistrerBoucle = { aEnregistrerBoucle = null },
        aModifierRessenti = aModifierRessenti,
        onFermerModifierRessenti = { aModifierRessenti = null },
        aSupprimer = aSupprimer,
        onFermerSupprimer = { aSupprimer = null },
    )
}

private fun formaterSousTitreJournal(
    liste: List<Sortie>?,
    listeFiltree: List<Sortie>?,
    filtreActif: FiltreJournal,
): String {
    if (liste.isNullOrEmpty()) return "Tes sorties s'y noteront toutes seules."
    val visibles = listeFiltree.orEmpty()
    val nb = if (filtreActif == FiltreJournal.TOUTES) {
        if (visibles.size == 1) "1 sortie" else "${visibles.size} sorties"
    } else {
        "${visibles.size} / ${liste.size} sorties"
    }
    val totalS = visibles.sumOf { it.dureeSecondes }
    val totalM = visibles.sumOf { it.distanceMetres ?: 0 }
    return buildList {
        add(nb)
        if (totalS >= 60) add(Duree.courte(totalS))
        if (totalM >= 100) add(GeometrieGps.formaterDistance(totalM))
    }.joinToString(" · ")
}

@Composable
private fun EtatJournalVide() {
    Column(
        Modifier.fillMaxWidth().padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EstampeFuji(Modifier.width(200.dp).height(136.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            "Le journal est vide.\nChaque sortie, terminée ou arrêtée, s'y note toute seule.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EtatJournalFiltreVide(
    filtreActif: FiltreJournal,
    onReinitialiser: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            when (filtreActif) {
                FiltreJournal.TERMINEES -> "Aucune sortie terminée pour l'instant."
                FiltreJournal.AVEC_GPS -> "Aucune sortie avec suivi GPS pour l'instant."
                FiltreJournal.TOUTES -> "Aucune sortie enregistrée."
            },
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onReinitialiser) {
            Text("Voir toutes les sorties")
        }
    }
}
