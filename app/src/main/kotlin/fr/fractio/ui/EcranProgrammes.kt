package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.appli
import fr.fractio.core.AnalyseurProgression
import fr.fractio.core.Catalogue
import fr.fractio.core.CategorieCircuit
import fr.fractio.core.Niveau
import fr.fractio.core.Seance
import fr.fractio.core.SuiviJournal

private enum class SectionCatalogue { PLANS, CIRCUITS }

@Composable
@ReadOnlyComposable
internal fun Niveau.couleurs(): Triple<Color, Color, Color> = when (this) {
    Niveau.TRES_DEBUTANT -> Triple(Washi.matchaPale, Washi.matcha, Washi.matchaFonce)
    Niveau.DEBUTANT -> Triple(Washi.mizuPale, Washi.mizu, Washi.mizuFonce)
    Niveau.INTERMEDIAIRE -> Triple(Washi.kuchinashiPale, Washi.kuchinashi, Washi.kuchinashiFonce)
    Niveau.CONFIRME -> Triple(Washi.fujiPale, Washi.fuji, Washi.fujiFonce)
}

@Composable
internal fun BadgeNiveau(niveau: Niveau) {
    val (_, moyen, _) = niveau.couleurs()
    Surface(shape = RoundedCornerShape(50), color = moyen, contentColor = Washi.sumi) {
        Text(
            niveau.libelle,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun EcranProgrammes(
    onOuvrirPlan: (String) -> Unit,
    onDemarrer: (Seance) -> Unit,
    onPersonnaliser: (Seance) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val depot = context.appli.depot
    val reglages = context.appli.reglages
    val journal by depot.journal.collectAsStateWithLifecycle(initialValue = emptyList())
    val vitesses by reglages.profilVitesses.collectAsStateWithLifecycle()
    val cochees by reglages.seancesCochees.collectAsStateWithLifecycle()
    val decochees by reglages.seancesDecochees.collectAsStateWithLifecycle()
    val suiviJournal = remember(journal) { SuiviJournal(journal) }
    val recommandation = remember(journal, vitesses, cochees, decochees) {
        AnalyseurProgression.recommander(journal, vitesses, cochees, decochees, System.currentTimeMillis())
    }

    var section by rememberSaveable { mutableStateOf(SectionCatalogue.PLANS) }
    var filtreNiveau by rememberSaveable { mutableStateOf<Niveau?>(null) }
    var filtreCategorie by rememberSaveable { mutableStateOf<CategorieCircuit?>(null) }
    var circuitOuvert by rememberSaveable { mutableStateOf<String?>(null) }

    val plansFiltres = remember(filtreNiveau, recommandation.plansTries) {
        recommandation.plansTries.filter { filtreNiveau == null || it.niveau == filtreNiveau }
    }
    val circuitsFiltres = remember(filtreNiveau, filtreCategorie, recommandation.circuitsTries) {
        recommandation.circuitsTries.filter {
            (filtreNiveau == null || it.niveau == filtreNiveau) &&
                (filtreCategorie == null || it.categorie == filtreCategorie)
        }
    }

    LazyColumn(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "bandeau") {
            Bandeau(
                titre = "Programmes",
                sousTitre = "Évolutif · du très débutant au confirmé",
                fond = Washi.matchaPale,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item(key = "progression") {
            CarteProgression(
                recommandation = recommandation,
                onDemarrer = onDemarrer,
                onOuvrirPlan = onOuvrirPlan,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        item(key = "selecteur-section") {
            SelecteurSection(
                section = section,
                nbPlans = Catalogue.plans.size,
                nbCircuits = Catalogue.circuits.size,
                onChoix = { section = it },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        item(key = "filtre-niveau") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PastilleFiltre(
                    texte = "Tous les niveaux",
                    selectionne = filtreNiveau == null,
                    fondActif = Washi.sumi,
                    encreActive = Washi.papier,
                    onClick = { filtreNiveau = null },
                )
                for (n in Niveau.entries) {
                    val (_, moyen, _) = n.couleurs()
                    val libelle = if (n == recommandation.profil.niveauEstime) "${n.libelle} ★" else n.libelle
                    PastilleFiltre(
                        texte = libelle,
                        selectionne = filtreNiveau == n,
                        fondActif = moyen,
                        encreActive = Washi.sumi,
                        onClick = { filtreNiveau = if (filtreNiveau == n) null else n },
                    )
                }
            }
        }

        if (section == SectionCatalogue.PLANS) {
            items(plansFiltres, key = { it.id }) { plan ->
                val faites = plan.toutesLesSeances.count { suiviJournal.estFaite(it.seance, cochees, decochees) }
                val prochaine = plan.toutesLesSeances.firstOrNull { !suiviJournal.estFaite(it.seance, cochees, decochees) }
                CartePlan(
                    plan = plan,
                    faites = faites,
                    prochaine = prochaine,
                    onOuvrir = { onOuvrirPlan(plan.id) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        } else {
            item(key = "filtre-categorie") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PastilleFiltre(
                        texte = "Toutes catégories",
                        selectionne = filtreCategorie == null,
                        fondActif = Washi.sakura,
                        encreActive = Washi.sumi,
                        onClick = { filtreCategorie = null },
                    )
                    for (cat in CategorieCircuit.entries) {
                        PastilleFiltre(
                            texte = cat.libelle,
                            selectionne = filtreCategorie == cat,
                            fondActif = Washi.sakura,
                            encreActive = Washi.sumi,
                            onClick = { filtreCategorie = if (filtreCategorie == cat) null else cat },
                        )
                    }
                }
            }

            if (circuitsFiltres.isEmpty()) {
                item(key = "aucun-circuit") {
                    Text(
                        "Aucun circuit pour ce filtre.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Washi.sumiDoux,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                    )
                }
            } else {
                items(circuitsFiltres, key = { it.id }) { circuit ->
                    val ouvert = circuitOuvert == circuit.id
                    CarteCircuit(
                        circuit = circuit,
                        ouvert = ouvert,
                        dejaFait = suiviJournal.estFaiteParJournal(circuit.seance),
                        onBasculer = { circuitOuvert = if (ouvert) null else circuit.id },
                        onDemarrer = { onDemarrer(circuit.seance) },
                        onPersonnaliser = { onPersonnaliser(circuit.seance) },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SelecteurSection(
    section: SectionCatalogue,
    nbPlans: Int,
    nbCircuits: Int,
    onChoix: (SectionCatalogue) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
        color = Washi.papierFonce,
    ) {
        Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OngletPilule(
                texte = "Plans ($nbPlans)",
                actif = section == SectionCatalogue.PLANS,
                onClick = { onChoix(SectionCatalogue.PLANS) },
                modifier = Modifier.weight(1f),
            )
            OngletPilule(
                texte = "Circuits ($nbCircuits)",
                actif = section == SectionCatalogue.CIRCUITS,
                onClick = { onChoix(SectionCatalogue.CIRCUITS) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun OngletPilule(
    texte: String,
    actif: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (actif) Washi.sumi else Color.Transparent,
        contentColor = if (actif) Washi.papier else Washi.sumiDoux,
    ) {
        Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(texte, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun PastilleFiltre(
    texte: String,
    selectionne: Boolean,
    fondActif: Color,
    encreActive: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selectionne) fondActif else MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = if (selectionne) encreActive else Washi.sumiDoux,
        border = if (selectionne) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            texte,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}
