package fr.fractio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.appli
import fr.fractio.core.AnalyseurProgression
import fr.fractio.core.Catalogue
import fr.fractio.core.Seance
import fr.fractio.core.SuiviJournal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EcranDetailPlan(
    planId: String,
    onRetour: () -> Unit,
    onDemarrer: (Seance) -> Unit,
    onPersonnaliser: (Seance) -> Unit,
) {
    val plan = remember(planId) { Catalogue.planParId(planId) }
    if (plan == null) {
        LaunchedEffect(planId) { onRetour() }
        return
    }
    val context = LocalContext.current
    val depot = context.appli.depot
    val reglages = context.appli.reglages
    val journal by depot.journal.collectAsStateWithLifecycle(initialValue = emptyList())
    val vitesses by reglages.profilVitesses.collectAsStateWithLifecycle()
    val cochees by reglages.seancesCochees.collectAsStateWithLifecycle()
    val decochees by reglages.seancesDecochees.collectAsStateWithLifecycle()
    val suiviJournal = remember(journal) { SuiviJournal(journal) }
    val profil = remember(journal, vitesses) {
        AnalyseurProgression.analyser(journal, vitesses, System.currentTimeMillis())
    }
    var adapterActive by rememberSaveable { mutableStateOf(true) }
    var seanceOuverte by rememberSaveable { mutableStateOf<String?>(null) }
    var semainesBascules by rememberSaveable { mutableStateOf(emptyList<Int>()) }

    val coeffActif = if (adapterActive) profil.coefficientCharge else 1.0
    val faites = plan.toutesLesSeances.count { suiviJournal.estFaite(it.seance, cochees, decochees) }
    val prochaine = plan.toutesLesSeances.firstOrNull { !suiviJournal.estFaite(it.seance, cochees, decochees) }
    val prochaineEffective = remember(prochaine, coeffActif) {
        prochaine?.let { AnalyseurProgression.adapterSeance(it.seance, coeffActif) }
    }
    val (pale, _, vif) = plan.niveau.couleurs()

    BackHandler(onBack = onRetour)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(plan.nom, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onRetour) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
            )
        },
    ) { marges ->
        LazyColumn(
            Modifier.fillMaxSize().padding(marges),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "resume-plan") {
                ResumePlan(
                    plan = plan,
                    profil = profil,
                    faites = faites,
                    pale = pale,
                    vif = vif,
                    adapterActive = adapterActive,
                    onBasculerAdaptation = { adapterActive = it },
                    prochaine = prochaine,
                    prochaineEffective = prochaineEffective,
                    onDemarrer = onDemarrer,
                )
            }

            for (semaine in plan.semaines) {
                val faitesSemaine = semaine.seances.count { suiviJournal.estFaite(it.seance, cochees, decochees) }
                val terminee = faitesSemaine == semaine.seances.size
                // Une semaine 100 % terminée est repliée par défaut, mais dépliable d'un appui.
                val depliee = if (semaine.numero in semainesBascules) terminee else !terminee
                item(key = "semaine-${semaine.numero}") {
                    EnTeteSemaine(
                        semaine = semaine,
                        faites = faitesSemaine,
                        depliee = depliee,
                        pale = pale,
                        vif = vif,
                        onBasculer = {
                            semainesBascules = if (semaine.numero in semainesBascules) {
                                semainesBascules - semaine.numero
                            } else {
                                semainesBascules + semaine.numero
                            }
                        },
                    )
                }
                if (depliee) {
                    items(semaine.seances, key = { it.seance.id }) { sp ->
                        val faiteParJournal = suiviJournal.estFaiteParJournal(sp.seance)
                        val faite = suiviJournal.estFaite(sp.seance, cochees, decochees)
                        val ouverte = seanceOuverte == sp.seance.id
                        val seanceEffective = remember(sp.seance.id, coeffActif, faite) {
                            if (faite) sp.seance else AnalyseurProgression.adapterSeance(sp.seance, coeffActif)
                        }
                        val badge = if (!faite && seanceEffective.id != sp.seance.id) profil.etiquetteCharge else null
                        CarteSeancePlan(
                            seancePlan = sp,
                            seanceEffective = seanceEffective,
                            badgeAdaptation = badge,
                            faite = faite,
                            estProchaine = prochaine?.seance?.id == sp.seance.id,
                            ouverte = ouverte,
                            onBasculerDetail = { seanceOuverte = if (ouverte) null else sp.seance.id },
                            onBasculerFaite = { reglages.basculerSeanceProgramme(sp.seance.id, faiteParJournal) },
                            onDemarrer = { onDemarrer(seanceEffective) },
                            onPersonnaliser = { onPersonnaliser(seanceEffective) },
                        )
                    }
                }
            }
        }
    }
}
