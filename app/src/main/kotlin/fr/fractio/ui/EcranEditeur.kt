package fr.fractio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.fractio.FractioAppli
import fr.fractio.appli
import fr.fractio.core.Allure
import fr.fractio.core.Bloc
import fr.fractio.core.Duree
import fr.fractio.core.Element
import fr.fractio.core.Etape
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ProfilVitesses
import fr.fractio.core.REPETITIONS_MAX
import fr.fractio.core.REPETITIONS_MIN
import fr.fractio.core.Seance
import fr.fractio.core.TypePartie
import fr.fractio.core.dureeSecondes
import fr.fractio.core.miseAPlat
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Tient la séance en cours d'édition ; chaque changement est enregistré tout seul. */
class EditeurViewModel(private val appli: FractioAppli, seanceId: String) : ViewModel() {
    private val _seance = MutableStateFlow<Seance?>(null)
    val seance: StateFlow<Seance?> = _seance
    private val _chargee = MutableStateFlow(false)
    val chargee: StateFlow<Boolean> = _chargee
    private var enregistrement: Job? = null
    private var modifiee = false

    init {
        viewModelScope.launch {
            _seance.value = appli.depot.seance(seanceId)
            _chargee.value = true
        }
    }

    private fun modifier(transformation: (Seance) -> Seance) {
        val s = _seance.value ?: return
        _seance.value = transformation(s)
        modifiee = true
        enregistrement?.cancel()
        enregistrement = viewModelScope.launch {
            delay(400)
            enregistrer()
        }
    }

    private var dernierEnregistrement: Job? = null

    private fun propre(s: Seance) = if (s.nom.isBlank()) s.copy(nom = "Sans nom") else s.copy(nom = s.nom.trim())

    /**
     * Enregistre la séance si elle a changé. Hors du ViewModel, pour aller au bout même si
     * l'écran se ferme, et à la suite du précédent enregistrement pour garder l'ordre.
     */
    private fun enregistrer(): Job? {
        enregistrement?.cancel()
        val s = _seance.value ?: return dernierEnregistrement
        if (!modifiee) return dernierEnregistrement
        modifiee = false
        val precedent = dernierEnregistrement
        val copie = propre(s)
        return appli.scopeAppli.launch {
            precedent?.join()
            appli.depot.enregistrer(copie)
        }.also { dernierEnregistrement = it }
    }

    /** À la sortie de l'éditeur : enregistrement immédiat. */
    fun quitter() {
        enregistrer()
    }

    /** Enregistre tout de suite, puis lance [suite] avec la séance enregistrée. */
    fun enregistrerPuis(suite: (Seance) -> Unit) {
        val s = _seance.value ?: return
        modifiee = true
        val job = enregistrer()
        viewModelScope.launch {
            job?.join()
            suite(propre(s))
        }
    }

    override fun onCleared() {
        enregistrer()
    }

    fun renommer(nom: String) = modifier { it.copy(nom = nom.take(60)) }

    private fun modifierPartie(type: TypePartie, f: (List<Element>) -> List<Element>) =
        modifier { it.avecPartie(type, f(it.partie(type))) }

    fun ajouterEtape(type: TypePartie) = modifierPartie(type) { it + etapeParDefaut(type) }

    fun ajouterBloc(type: TypePartie) = modifierPartie(type) {
        it + Bloc(
            repetitions = 6,
            etapes = listOf(Etape(dureeSecondes = 60, allure = Allure.VITE), Etape(dureeSecondes = 60, allure = Allure.MARCHE)),
        )
    }

    fun supprimer(type: TypePartie, id: String) = modifierPartie(type) { liste -> liste.filterNot { it.id == id } }

    fun deplacer(type: TypePartie, de: Int, vers: Int) = modifierPartie(type) { it.deplacer(de, vers) }

    /** Modifie une étape, où qu'elle soit dans la partie (seule ou dans un bloc). */
    fun modifierEtape(type: TypePartie, id: String, f: (Etape) -> Etape) = modifierPartie(type) { liste ->
        liste.map { el ->
            when {
                el is Etape && el.id == id -> f(el)
                el is Bloc -> el.copy(etapes = el.etapes.map { if (it.id == id) f(it) else it })
                else -> el
            }
        }
    }

    private fun modifierBloc(type: TypePartie, blocId: String, f: (Bloc) -> Bloc) = modifierPartie(type) { liste ->
        liste.map { if (it is Bloc && it.id == blocId) f(it) else it }
    }

    fun repetitions(type: TypePartie, blocId: String, n: Int) =
        modifierBloc(type, blocId) { it.copy(repetitions = n.coerceIn(REPETITIONS_MIN, REPETITIONS_MAX)) }

    fun ajouterEtapeBloc(type: TypePartie, blocId: String) = modifierBloc(type, blocId) { bloc ->
        val derniere = bloc.etapes.lastOrNull()
        val allure = if (derniere == null || derniere.allure == Allure.MARCHE || derniere.allure == Allure.FOOTING) {
            Allure.VITE
        } else {
            Allure.MARCHE
        }
        bloc.copy(etapes = bloc.etapes + Etape(dureeSecondes = derniere?.dureeSecondes ?: 60, allure = allure))
    }

    fun supprimerEtapeBloc(type: TypePartie, blocId: String, etapeId: String) =
        modifierBloc(type, blocId) { b -> b.copy(etapes = b.etapes.filterNot { it.id == etapeId }) }

    fun deplacerDansBloc(type: TypePartie, blocId: String, de: Int, vers: Int) =
        modifierBloc(type, blocId) { it.copy(etapes = it.etapes.deplacer(de, vers)) }

    private fun etapeParDefaut(type: TypePartie) = when (type) {
        TypePartie.ECHAUFFEMENT -> Etape(dureeSecondes = 300, allure = Allure.FOOTING)
        TypePartie.CORPS -> Etape(dureeSecondes = 60, allure = Allure.VITE)
        TypePartie.RETOUR_AU_CALME -> Etape(dureeSecondes = 300, allure = Allure.MARCHE)
    }
}

private fun <T> List<T>.deplacer(de: Int, vers: Int): List<T> {
    if (de !in indices || vers !in indices || de == vers) return this
    return toMutableList().apply { add(vers, removeAt(de)) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EcranEditeur(
    seanceId: String,
    ouverture: Int,
    onRetour: () -> Unit,
    onDemarrer: (Seance) -> Unit,
) {
    val appli = LocalContext.current.appli
    // Une clé par ouverture : rouvrir l'éditeur relit toujours la séance enregistrée.
    val vm: EditeurViewModel = viewModel(key = "editeur-$seanceId-$ouverture") { EditeurViewModel(appli, seanceId) }
    val seance by vm.seance.collectAsStateWithLifecycle()
    val chargee by vm.chargee.collectAsStateWithLifecycle()
    val profilVitesses by appli.reglages.profilVitesses.collectAsStateWithLifecycle()
    val retour = {
        vm.quitter()
        onRetour()
    }

    if (chargee && seance == null) {
        LaunchedEffect(seanceId) { onRetour() }
        return
    }

    BackHandler(onBack = retour)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Séance") },
                navigationIcon = {
                    IconButton(onClick = retour) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    val s = seance
                    if (s != null) {
                        Button(
                            onClick = { vm.enregistrerPuis(onDemarrer) },
                            enabled = s.estJouable,
                            modifier = Modifier.padding(end = 8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Washi.sumi, contentColor = Washi.papier),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Text("Démarrer", Modifier.padding(start = 4.dp))
                        }
                    }
                },
            )
        },
    ) { marges ->
        val s = seance ?: return@Scaffold
        Column(
            Modifier
                .fillMaxSize()
                .padding(marges)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextField(
                value = s.nom,
                onValueChange = vm::renommer,
                label = { Text("Nom de la séance") },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge,
                shape = MaterialTheme.shapes.medium,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedLabelColor = Washi.ume,
                    cursorColor = Washi.ume,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Resume(s, profilVitesses)
            for (type in TypePartie.entries) {
                Partie(s, type, vm)
            }
            Spacer(Modifier.height(48.dp))
        }
    }
}

@Composable
private fun Resume(s: Seance, profilVitesses: ProfilVitesses) {
    val etapes = remember(s) { s.miseAPlat() }
    val distanceEstimeeMetres = remember(etapes, profilVitesses) {
        profilVitesses.distanceEstimeeMetres(etapes).roundToInt()
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = Washi.sakuraPale) {
        Box {
            Seigaiha(
                Modifier.matchParentSize(),
                fond = Washi.sakuraPale,
                trait = Washi.traitSeigaiha,
                rayon = 20.dp,
            )
            Column(
                Modifier
                    .background(
                        Brush.horizontalGradient(0f to Washi.sakuraPale, 0.6f to Washi.sakuraPale.copy(alpha = 0.9f), 1f to Washi.sakuraPale.copy(alpha = 0.4f)),
                    )
                    .padding(20.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Durée totale", style = MaterialTheme.typography.labelLarge, color = Washi.sumiDoux)
                    if (s.estJouable && distanceEstimeeMetres > 0) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Washi.papierClair.copy(alpha = 0.9f),
                        ) {
                            Text(
                                "~${GeometrieGps.formaterDistance(distanceEstimeeMetres)}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Washi.sumi,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(Duree.chrono(s.dureeTotaleSecondes), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (s.estJouable) "${s.nombreEtapesJouees} étapes" else "Ajoute au moins une étape",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (s.estJouable) Washi.sumiDoux else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Frise(etapes, hauteur = 22.dp)
            }
        }
    }
}

@Composable
private fun Partie(s: Seance, type: TypePartie, vm: EditeurViewModel) {
    val elements = s.partie(type)
    var blocASupprimer by remember { mutableStateOf<Bloc?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EnTetePartie(type, elements.sumOf { it.dureeSecondes() })
        ListeReordonnable(
            elements = elements,
            cle = { it.id },
            onDeplacer = { de, vers -> vm.deplacer(type, de, vers) },
        ) { element, poignee, _ ->
            when (element) {
                is Etape -> LigneEtape(
                    etape = element,
                    poignee = { Poignee(poignee) },
                    onModifier = { f -> vm.modifierEtape(type, element.id, f) },
                    onSupprimer = { vm.supprimer(type, element.id) },
                )
                is Bloc -> CarteBloc(
                    bloc = element,
                    poignee = { Poignee(poignee) },
                    type = type,
                    vm = vm,
                    onSupprimer = { blocASupprimer = element },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { vm.ajouterEtape(type) },
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = Washi.sumi),
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Étape", Modifier.padding(start = 6.dp))
            }
            FilledTonalButton(
                onClick = { vm.ajouterBloc(type) },
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Washi.fujiPale, contentColor = Washi.sumi),
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Bloc", Modifier.padding(start = 6.dp))
            }
        }
    }
    blocASupprimer?.let { b ->
        AlertDialog(
            onDismissRequest = { blocASupprimer = null },
            title = { Text("Supprimer ce bloc ?") },
            text = { Text("${b.repetitions} × ${b.etapes.size} étape(s), ${Duree.courte(b.dureeSecondes)}.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.supprimer(type, b.id)
                    blocASupprimer = null
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { blocASupprimer = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun LigneEtape(
    etape: Etape,
    poignee: @Composable () -> Unit,
    onModifier: ((Etape) -> Etape) -> Unit,
    onSupprimer: () -> Unit,
    dansBloc: Boolean = false,
) {
    var choixDuree by remember { mutableStateOf(false) }
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = if (dansBloc) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            poignee()
            SelecteurAllure(etape.allure, onChoix = { a -> onModifier { it.copy(allure = a) } })
            Spacer(Modifier.width(8.dp))
            Surface(
                onClick = { choixDuree = true },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    Duree.chrono(etape.dureeSecondes),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onSupprimer) {
                Icon(Icons.Default.Close, contentDescription = "Supprimer l'étape", tint = MaterialTheme.colorScheme.outline)
            }
        }
    }
    if (choixDuree) {
        DialogueDuree(
            initiale = etape.dureeSecondes,
            onValider = { d ->
                choixDuree = false
                onModifier { it.copy(dureeSecondes = d) }
            },
            onAnnuler = { choixDuree = false },
        )
    }
}

@Composable
private fun CarteBloc(
    bloc: Bloc,
    poignee: @Composable () -> Unit,
    type: TypePartie,
    vm: EditeurViewModel,
    onSupprimer: () -> Unit,
) {
    var choixRepetitions by remember { mutableStateOf(false) }
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = Washi.fujiPale,
    ) {
        Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                poignee()
                Text("Bloc", style = MaterialTheme.typography.titleMedium, color = Washi.fujiFonce)
                Spacer(Modifier.weight(1f))
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { vm.repetitions(type, bloc.id, bloc.repetitions - 1) },
                            enabled = bloc.repetitions > REPETITIONS_MIN,
                            modifier = Modifier.size(40.dp),
                        ) { Text("−", style = MaterialTheme.typography.titleLarge) }
                        Box(Modifier.clickable { choixRepetitions = true }.padding(horizontal = 6.dp, vertical = 6.dp)) {
                            Text("${bloc.repetitions} ×", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                        }
                        IconButton(
                            onClick = { vm.repetitions(type, bloc.id, bloc.repetitions + 1) },
                            enabled = bloc.repetitions < REPETITIONS_MAX,
                            modifier = Modifier.size(40.dp),
                        ) { Text("+", style = MaterialTheme.typography.titleLarge) }
                    }
                }
                IconButton(onClick = onSupprimer) {
                    Icon(Icons.Default.Close, contentDescription = "Supprimer le bloc", tint = Washi.fujiFonce)
                }
            }
            Spacer(Modifier.height(4.dp))
            ListeReordonnable(
                elements = bloc.etapes,
                cle = { it.id },
                onDeplacer = { de, vers -> vm.deplacerDansBloc(type, bloc.id, de, vers) },
                modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                espacement = 6.dp,
            ) { etape, poigneeEtape, _ ->
                LigneEtape(
                    etape = etape,
                    poignee = { Poignee(poigneeEtape) },
                    onModifier = { f -> vm.modifierEtape(type, etape.id, f) },
                    onSupprimer = { vm.supprimerEtapeBloc(type, bloc.id, etape.id) },
                    dansBloc = true,
                )
            }
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { vm.ajouterEtapeBloc(type, bloc.id) },
                    colors = ButtonDefaults.textButtonColors(contentColor = Washi.fujiFonce),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("Étape dans le bloc", Modifier.padding(start = 4.dp))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (bloc.etapes.isEmpty()) "Bloc vide" else Duree.courte(bloc.dureeSecondes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Washi.fujiFonce,
                )
            }
        }
    }
    if (choixRepetitions) {
        DialogueNombre(
            titre = "Nombre de répétitions",
            initial = bloc.repetitions,
            bornes = REPETITIONS_MIN..REPETITIONS_MAX,
            onValider = {
                choixRepetitions = false
                vm.repetitions(type, bloc.id, it)
            },
            onAnnuler = { choixRepetitions = false },
        )
    }
}
