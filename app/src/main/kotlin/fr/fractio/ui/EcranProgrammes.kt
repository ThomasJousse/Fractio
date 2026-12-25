package fr.fractio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.appli
import fr.fractio.core.AnalyseurProgression
import fr.fractio.core.Bloc
import fr.fractio.core.Catalogue
import fr.fractio.core.CategorieCircuit
import fr.fractio.core.Circuit
import fr.fractio.core.Duree
import fr.fractio.core.Etape
import fr.fractio.core.Niveau
import fr.fractio.core.PlanEntrainement
import fr.fractio.core.Recommandation
import fr.fractio.core.Seance
import fr.fractio.core.SeancePlan
import fr.fractio.core.SemainePlan
import fr.fractio.core.TendanceCharge
import fr.fractio.core.TypePartie
import fr.fractio.core.dureeSecondes
import fr.fractio.core.miseAPlat
import java.util.Locale

private enum class SectionCatalogue { PLANS, CIRCUITS }

@Composable
@ReadOnlyComposable
private fun Niveau.couleurs(): Triple<Color, Color, Color> = when (this) {
    Niveau.TRES_DEBUTANT -> Triple(Washi.matchaPale, Washi.matcha, Washi.matchaFonce)
    Niveau.DEBUTANT -> Triple(Washi.mizuPale, Washi.mizu, Washi.mizuFonce)
    Niveau.INTERMEDIAIRE -> Triple(Washi.kuchinashiPale, Washi.kuchinashi, Washi.kuchinashiFonce)
    Niveau.CONFIRME -> Triple(Washi.fujiPale, Washi.fuji, Washi.fujiFonce)
}

private fun estFaite(
    seance: Seance,
    nomsJournalTermines: Set<String>,
    cochees: Set<String>,
    decochees: Set<String>,
): Boolean = (seance.id in cochees) || (seance.nom in nomsJournalTermines && seance.id !in decochees)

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
    val nomsTermines = remember(journal) { journal.filter { it.terminee }.map { it.nomSeance }.toSet() }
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
                val faites = plan.toutesLesSeances.count { estFaite(it.seance, nomsTermines, cochees, decochees) }
                val prochaine = plan.toutesLesSeances.firstOrNull { !estFaite(it.seance, nomsTermines, cochees, decochees) }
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
                        dejaFait = circuit.seance.nom in nomsTermines,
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
private fun CarteProgression(
    recommandation: Recommandation,
    onDemarrer: (Seance) -> Unit,
    onOuvrirPlan: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val profil = recommandation.profil
    val conseil = recommandation.seanceDuJour
    val etapes = remember(conseil.seance) { conseil.seance.miseAPlat() }
    val (paleTendance, vifTendance) = when (profil.tendance) {
        TendanceCharge.MONTEE -> Washi.sakuraPale to Washi.ume
        TendanceCharge.REPRISE_DOUCE -> Washi.sangoPale to Washi.sangoFonce
        TendanceCharge.STABLE -> Washi.mizuPale to Washi.mizuFonce
        TendanceCharge.DEMARRAGE -> Washi.fujiPale to Washi.fujiFonce
    }
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BadgeNiveau(profil.niveauEstime)
                Surface(shape = RoundedCornerShape(50), color = paleTendance) {
                    Text(
                        profil.tendance.libelle,
                        style = MaterialTheme.typography.labelMedium,
                        color = vifTendance,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                val gain = profil.gainVitessePourcent
                if (gain != null && gain >= 3) {
                    Surface(shape = RoundedCornerShape(50), color = Washi.matchaPale) {
                        Text(
                            "+$gain % vitesse",
                            style = MaterialTheme.typography.labelMedium,
                            color = Washi.matchaFonce,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (profil.sorties10Jours > 0) {
                val labelSorties = if (profil.sorties10Jours > 1) "${profil.sorties10Jours} sorties" else "1 sortie"
                val stats = buildList {
                    add("$labelSorties / 10 j")
                    add("${profil.minutes10Jours} min")
                    profil.km10Jours?.let { add(String.format(Locale.FRANCE, "%.1f km", it)) }
                }.joinToString(" · ")
                Text(stats, style = MaterialTheme.typography.titleSmall, color = Washi.sumi)
            }
            Text(profil.raison, style = MaterialTheme.typography.bodySmall, color = Washi.sumiDoux)

            // Séance conseillée du jour
            Surface(
                onClick = { conseil.planIdAssocie?.let(onOuvrirPlan) ?: onDemarrer(conseil.seance) },
                shape = MaterialTheme.shapes.medium,
                color = paleTendance,
            ) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text("Conseillée aujourd'hui", style = MaterialTheme.typography.labelMedium, color = vifTendance)
                                conseil.badgeAdaptation?.let { badge ->
                                    Surface(shape = RoundedCornerShape(50), color = Washi.voile) {
                                        Text(
                                            badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Washi.sumi,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Text(conseil.titre, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${conseil.contexte} · ${Duree.courte(conseil.seance.dureeTotaleSecondes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Washi.sumiDoux,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledIconButton(
                            onClick = { onDemarrer(conseil.seance) },
                            modifier = Modifier.size(48.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Washi.sumi,
                                contentColor = Washi.papier,
                            ),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Démarrer la séance conseillée", modifier = Modifier.size(26.dp))
                        }
                    }
                    Frise(etapes, hauteur = 10.dp)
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

@Composable
private fun BadgeNiveau(niveau: Niveau) {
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
private fun CartePlan(
    plan: PlanEntrainement,
    faites: Int,
    prochaine: SeancePlan?,
    onOuvrir: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (pale, moyen, vif) = plan.niveau.couleurs()
    Card(
        onClick = onOuvrir,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = pale, contentColor = Washi.sumi),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BadgeNiveau(plan.niveau)
                Surface(shape = RoundedCornerShape(50), color = Washi.voile) {
                    Text(
                        plan.frequence,
                        style = MaterialTheme.typography.labelMedium,
                        color = Washi.sumiDoux,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(plan.nom, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(2.dp))
                    Text(plan.objectif, style = MaterialTheme.typography.titleSmall, color = vif)
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Voir le programme",
                    tint = Washi.sumiDoux,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(plan.description, style = MaterialTheme.typography.bodyMedium, color = Washi.sumiDoux)

            // Progression
            val ratio = if (plan.nombreSeances > 0) faites.toFloat() / plan.nombreSeances else 0f
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        when {
                            faites == 0 -> "${plan.nombreSeances} séances · Prêt à démarrer"
                            faites >= plan.nombreSeances -> "Programme terminé !"
                            else -> "$faites / ${plan.nombreSeances} séances terminées"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (faites > 0) vif else Washi.sumiDoux,
                    )
                    if (faites > 0) {
                        Text("${(ratio * 100).toInt()} %", style = MaterialTheme.typography.labelLarge, color = vif)
                    }
                }
                LinearProgressIndicator(
                    progress = { ratio },
                    color = vif,
                    trackColor = Washi.voile,
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                )
            }

            if (prochaine != null) {
                val etapesProchaine = remember(prochaine.seance.id) { prochaine.seance.miseAPlat() }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = Washi.voile,
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (faites == 0) "1re séance · ${prochaine.titre}" else "Prochaine · ${prochaine.seance.nom}",
                            style = MaterialTheme.typography.labelLarge,
                            color = Washi.sumi,
                        )
                        Text(
                            "${prochaine.resume} · ${Duree.courte(prochaine.seance.dureeTotaleSecondes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Washi.sumiDoux,
                        )
                        Frise(etapesProchaine, hauteur = 10.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun CarteCircuit(
    circuit: Circuit,
    ouvert: Boolean,
    dejaFait: Boolean,
    onBasculer: () -> Unit,
    onDemarrer: () -> Unit,
    onPersonnaliser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val seance = circuit.seance
    val etapes = remember(seance.id) { seance.miseAPlat() }
    Surface(
        onClick = onBasculer,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(start = 18.dp, end = 12.dp, top = 16.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BadgeNiveau(circuit.niveau)
                Surface(shape = RoundedCornerShape(50), color = Washi.papierFonce) {
                    Text(
                        circuit.categorie.libelle,
                        style = MaterialTheme.typography.labelMedium,
                        color = Washi.sumiDoux,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                if (dejaFait) {
                    Surface(shape = RoundedCornerShape(50), color = Washi.matchaPale) {
                        Text(
                            "✓ Fait",
                            style = MaterialTheme.typography.labelMedium,
                            color = Washi.matchaFonce,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(seance.nom, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${Duree.courte(seance.dureeTotaleSecondes)} · ${seance.nombreEtapesJouees} étapes",
                        style = MaterialTheme.typography.bodySmall,
                        color = Washi.sumiDoux,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(circuit.resume, style = MaterialTheme.typography.titleSmall, color = Washi.ume)
                }
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    onClick = onDemarrer,
                    modifier = Modifier.size(54.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Washi.sumi,
                        contentColor = Washi.papier,
                    ),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Démarrer", modifier = Modifier.size(28.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                circuit.description,
                style = MaterialTheme.typography.bodyMedium,
                color = Washi.sumiDoux,
                modifier = Modifier.padding(end = 6.dp),
            )
            Spacer(Modifier.height(12.dp))
            Frise(etapes, Modifier.padding(end = 6.dp), hauteur = 14.dp)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (ouvert) "Masquer le détail" else "Voir les étapes",
                    style = MaterialTheme.typography.labelLarge,
                    color = Washi.sumiDoux,
                )
                Icon(
                    if (ouvert) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Washi.sumiDoux,
                )
            }
            if (ouvert) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = Washi.trait)
                Spacer(Modifier.height(10.dp))
                DetailSeance(seance)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onPersonnaliser,
                    modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copier dans mes séances")
                }
            }
        }
    }
}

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
    val nomsTermines = remember(journal) { journal.filter { it.terminee }.map { it.nomSeance }.toSet() }
    val profil = remember(journal, vitesses) {
        AnalyseurProgression.analyser(journal, vitesses, System.currentTimeMillis())
    }
    var adapterActive by rememberSaveable { mutableStateOf(true) }
    var seanceOuverte by rememberSaveable { mutableStateOf<String?>(null) }
    var semainesBascules by rememberSaveable { mutableStateOf(emptyList<Int>()) }

    val coeffActif = if (adapterActive) profil.coefficientCharge else 1.0
    val faites = plan.toutesLesSeances.count { estFaite(it.seance, nomsTermines, cochees, decochees) }
    val prochaine = plan.toutesLesSeances.firstOrNull { !estFaite(it.seance, nomsTermines, cochees, decochees) }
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
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = pale) {
                    Box {
                        Seigaiha(
                            Modifier.matchParentSize(),
                            fond = pale,
                            trait = Washi.traitSeigaiha,
                            rayon = 22.dp,
                        )
                        Column(
                            Modifier
                                .background(
                                    Brush.horizontalGradient(
                                        0f to pale,
                                        0.65f to pale.copy(alpha = 0.88f),
                                        1f to pale.copy(alpha = 0.35f),
                                    ),
                                )
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                BadgeNiveau(plan.niveau)
                                Text(plan.frequence, style = MaterialTheme.typography.labelLarge, color = Washi.sumiDoux)
                            }
                            Text(plan.objectif, style = MaterialTheme.typography.titleLarge)
                            Text(plan.description, style = MaterialTheme.typography.bodyMedium, color = Washi.sumiDoux)

                            val ratio = if (plan.nombreSeances > 0) faites.toFloat() / plan.nombreSeances else 0f
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "$faites / ${plan.nombreSeances} séances terminées",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = vif,
                                )
                                Text("${(ratio * 100).toInt()} %", style = MaterialTheme.typography.labelLarge, color = vif)
                            }
                            LinearProgressIndicator(
                                progress = { ratio },
                                color = vif,
                                trackColor = Washi.voile,
                                strokeCap = StrokeCap.Round,
                                drawStopIndicator = {},
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                            )

                            if (profil.etiquetteCharge != null) {
                                Surface(shape = MaterialTheme.shapes.medium, color = Washi.voile) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                "Adaptation automatique (${profil.etiquetteCharge})",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = Washi.sumi,
                                            )
                                            Text(
                                                "Ajuste les blocs et durées à ton volume récent.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Washi.sumiDoux,
                                            )
                                        }
                                        Switch(checked = adapterActive, onCheckedChange = { adapterActive = it })
                                    }
                                }
                            }

                            if (prochaine != null && prochaineEffective != null) {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = Washi.voile,
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                "À faire ensuite",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = vif,
                                            )
                                            Text(prochaine.seance.nom, style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                "${prochaine.resume} · ${Duree.courte(prochaineEffective.dureeTotaleSecondes)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Washi.sumiDoux,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Button(
                                            onClick = { onDemarrer(prochaineEffective) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Washi.sumi,
                                                contentColor = Washi.papier,
                                            ),
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Démarrer")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            for (semaine in plan.semaines) {
                val faitesSemaine = semaine.seances.count { estFaite(it.seance, nomsTermines, cochees, decochees) }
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
                        val faiteParJournal = sp.seance.nom in nomsTermines
                        val faite = estFaite(sp.seance, nomsTermines, cochees, decochees)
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

@Composable
private fun EnTeteSemaine(
    semaine: SemainePlan,
    faites: Int,
    depliee: Boolean,
    pale: Color,
    vif: Color,
    onBasculer: () -> Unit,
) {
    Surface(
        onClick = onBasculer,
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    ) {
        Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(pale), contentAlignment = Alignment.Center) {
                    Text("S${semaine.numero}", color = vif, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "Semaine ${semaine.numero} · ${semaine.titre}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Surface(shape = RoundedCornerShape(50), color = if (faites == semaine.seances.size) Washi.matchaPale else Washi.papierFonce) {
                    Text(
                        "$faites / ${semaine.seances.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (faites == semaine.seances.size) Washi.matchaFonce else Washi.sumiDoux,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (depliee) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (depliee) "Replier la semaine" else "Déplier la semaine",
                    tint = Washi.sumiDoux,
                )
            }
            if (depliee) {
                Text(
                    semaine.conseil,
                    style = MaterialTheme.typography.bodySmall,
                    color = Washi.sumiDoux,
                    modifier = Modifier.padding(start = 46.dp),
                )
            }
        }
    }
}

@Composable
private fun CarteSeancePlan(
    seancePlan: SeancePlan,
    seanceEffective: Seance,
    badgeAdaptation: String?,
    faite: Boolean,
    estProchaine: Boolean,
    ouverte: Boolean,
    onBasculerDetail: () -> Unit,
    onBasculerFaite: () -> Unit,
    onDemarrer: () -> Unit,
    onPersonnaliser: () -> Unit,
) {
    val seance = seanceEffective
    val etapes = remember(seance) { seance.miseAPlat() }
    val bordure = when {
        estProchaine -> BorderStroke(2.dp, Washi.ume)
        faite -> BorderStroke(1.dp, Washi.matcha)
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        onClick = onBasculerDetail,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = if (faite) Washi.matchaPale.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = bordure,
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Pastille à cocher / décocher
                Surface(
                    onClick = onBasculerFaite,
                    shape = CircleShape,
                    color = if (faite) Washi.matchaFonce else Color.Transparent,
                    border = if (faite) null else BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.size(30.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (faite) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = "Marquer comme non faite",
                                tint = MaterialTheme.colorScheme.onTertiary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Séance ${seancePlan.numero} · ${seancePlan.titre}", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(seancePlan.resume, style = MaterialTheme.typography.bodyMedium, color = Washi.ume)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "${Duree.courte(seance.dureeTotaleSecondes)} · ${seance.nombreEtapesJouees} étapes",
                            style = MaterialTheme.typography.bodySmall,
                            color = Washi.sumiDoux,
                        )
                        if (badgeAdaptation != null) {
                            Surface(shape = RoundedCornerShape(50), color = Washi.sakuraPale) {
                                Text(
                                    badgeAdaptation,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Washi.ume,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    onClick = onDemarrer,
                    modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Washi.sumi,
                        contentColor = Washi.papier,
                    ),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Démarrer", modifier = Modifier.size(26.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            Frise(etapes, hauteur = 12.dp)
            if (ouverte) {
                Spacer(Modifier.height(10.dp))
                Text(
                    seancePlan.conseil,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Washi.sumiDoux,
                )
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = Washi.trait)
                Spacer(Modifier.height(8.dp))
                DetailSeance(seance)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onPersonnaliser, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copier dans mes séances")
                }
            }
        }
    }
}

/** Vue détaillée lisible des 3 parties d'une séance du catalogue. */
@Composable
private fun DetailSeance(seance: Seance) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (type in TypePartie.entries) {
            val elements = seance.partie(type)
            if (elements.isEmpty()) continue
            val duree = elements.sumOf { it.dureeSecondes() }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "${type.libelle} · ${Duree.courte(duree)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = Washi.sumiDoux,
                )
                for (el in elements) {
                    when (el) {
                        is Etape -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(el.allure.couleurFoncee))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${el.allure.libelle} · ${Duree.courte(el.dureeSecondes)}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        is Bloc -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(Washi.fujiFonce))
                            Spacer(Modifier.width(8.dp))
                            val detail = el.etapes.joinToString(" / ") { "${Duree.courte(it.dureeSecondes)} ${it.allure.libelle}" }
                            Text(
                                "${el.repetitions} × ($detail)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}
