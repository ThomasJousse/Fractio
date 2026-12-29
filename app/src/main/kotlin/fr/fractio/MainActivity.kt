package fr.fractio

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.unit.dp
import fr.fractio.ui.Washi
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.Seance
import fr.fractio.donnees.ModeTheme
import fr.fractio.gps.CapteurGps
import fr.fractio.sortie.LecteurAudio
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.sortie.SortieService
import fr.fractio.ui.EcranDepartBoucle
import fr.fractio.ui.EcranDetailPlan
import fr.fractio.ui.EcranEditeur
import fr.fractio.ui.EcranJournal
import fr.fractio.ui.EcranProgrammes
import fr.fractio.ui.EcranReglages
import fr.fractio.ui.EcranSeances
import fr.fractio.ui.EcranSortie
import fr.fractio.ui.EcranTrajetGps
import fr.fractio.ui.ThemeFractio
import fr.fractio.ui.autorisee
import fr.fractio.ui.autorisationsSortie
import fr.fractio.ui.batterieExclue
import fr.fractio.ui.demanderExclusionBatterie
import fr.fractio.ui.ouvrir
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val mode by appli.reglages.modeTheme.collectAsStateWithLifecycle()
            val sombre = when (mode) {
                ModeTheme.SYSTEME -> isSystemInDarkTheme()
                ModeTheme.CLAIR -> false
                ModeTheme.SOMBRE -> true
            }
            LaunchedEffect(sombre) {
                val style = if (sombre) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            ThemeFractio(sombre = sombre) { AppFractio() }
        }
    }
}

internal fun resoudreParcoursApresAutorisations(
    parcours: ParcoursBoucle?,
    resultats: Map<String, Boolean>,
    gpsAutoriseSysteme: Boolean,
): ParcoursBoucle? {
    if (parcours == null) return null
    val accordeeDansReponse = resultats[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
        resultats[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    return if (accordeeDansReponse || gpsAutoriseSysteme) parcours else null
}

private const val TAG_NAVIGATION = "FractioNavigation"

internal sealed interface ResultatCopieSeance {
    data class Succes(val seance: Seance) : ResultatCopieSeance
    data class Echec(val message: String) : ResultatCopieSeance
}

internal suspend fun copierSeancePourPersonnalisation(
    source: Seance,
    copier: suspend (Seance) -> Seance,
): ResultatCopieSeance = try {
    ResultatCopieSeance.Succes(copier(source))
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w(TAG_NAVIGATION, "Échec de la copie de séance pour personnalisation (${e::class.simpleName})", e)
    ResultatCopieSeance.Echec(
        "Impossible de copier cette séance dans « Mes séances ». Réessaie dans un instant.",
    )
}

@Composable
internal fun DialogueErreurPersonnalisation(
    message: String,
    onFermer: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text("Copie impossible") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onFermer) { Text("OK") } },
    )
}

private var voixVerifiee = false

@Composable
private fun AppFractio() {
    val context = LocalContext.current
    val reglages = context.appli.reglages
    val depot = context.appli.depot
    val scope = rememberCoroutineScope()
    val sortie by SortieEnDirect.vue.collectAsStateWithLifecycle()
    var destination by rememberSaveable(stateSaver = DestinationSaver) { mutableStateOf<Destination>(Destination.Onglets()) }
    var ouvertures by rememberSaveable { mutableIntStateOf(0) }
    val ouvrirSeance: (String) -> Unit = { id ->
        ouvertures++
        val origine = (destination as? Destination.Onglets)?.onglet ?: Onglet.SEANCES
        destination = Destination.Editeur(id, ouvertures, origine)
    }
    var erreurPersonnalisation by rememberSaveable { mutableStateOf<String?>(null) }
    val personnaliser: (Seance) -> Unit = { source ->
        scope.launch {
            when (val resultat = copierSeancePourPersonnalisation(source, depot::copierDepuisCatalogue)) {
                is ResultatCopieSeance.Succes -> {
                    erreurPersonnalisation = null
                    ouvertures++
                    destination = Destination.Editeur(resultat.seance.id, ouvertures, Onglet.SEANCES)
                }
                is ResultatCopieSeance.Echec -> {
                    erreurPersonnalisation = resultat.message
                }
            }
        }
    }

    // Lancement effectif (avec ou sans parcours GPS) : ne demande que les autorisations manquantes.
    var idADemarrer by rememberSaveable { mutableStateOf<String?>(null) }
    val fermerPreparationSortie: () -> Unit = {
        when (val d = destination) {
            is Destination.DepartBoucle -> destination = d.retour
            is Destination.TrajetGps -> destination = Destination.Onglets(Onglet.SEANCES)
            else -> Unit
        }
    }
    val autorisations = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { resultats ->
        val parcours = reglages.parcoursADemarrer
        reglages.parcoursADemarrer = null
        val parcoursAutorise = resoudreParcoursApresAutorisations(
            parcours = parcours,
            resultats = resultats,
            gpsAutoriseSysteme = CapteurGps.autorisationAccordee(context),
        )
        if (parcours != null && parcoursAutorise == null) {
            Log.i("FractioSortie", "Localisation refusée : démarrage de la sortie sans guidage GPS.")
        }
        idADemarrer?.let { SortieService.demarrer(context, it, parcoursAutorise) }
        idADemarrer = null
        fermerPreparationSortie()
    }
    val lancerSortie: (Seance, ParcoursBoucle?) -> Unit = { s, parcours ->
        val manquantes = autorisationsSortie(avecGps = parcours != null).filterNot { autorisee(context, it) }
        if (manquantes.isEmpty()) {
            fermerPreparationSortie()
            SortieService.demarrer(context, s.id, parcours)
        } else if (idADemarrer == null) {
            idADemarrer = s.id
            reglages.parcoursADemarrer = parcours
            autorisations.launch(manquantes.toTypedArray())
        }
    }
    val demarrer: (Seance) -> Unit = { s ->
        if (s.id.startsWith("adapt-")) depot.enregistrerTemporaire(s)
        ouvertures++
        val retour = (destination as? Destination.DepartBoucle)?.retour ?: destination
        destination = Destination.DepartBoucle(s.id, ouvertures, retour)
    }

    // Premier lancement : proposer l'exclusion de l'optimisation de batterie.
    var proposerBatterie by remember { mutableStateOf(!reglages.batterieProposee && !batterieExclue(context)) }
    if (proposerBatterie) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Tenir écran éteint") },
            text = {
                Text(
                    "Pour que le chrono et les annonces tiennent 45 min écran éteint, Fractio doit être exclue de " +
                        "l'optimisation de batterie. Android va te demander de confirmer.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    reglages.batterieProposee = true
                    proposerBatterie = false
                    demanderExclusionBatterie(context)
                }) { Text("Autoriser") }
            },
            dismissButton = {
                TextButton(onClick = {
                    reglages.batterieProposee = true
                    proposerBatterie = false
                }) { Text("Plus tard") }
            },
        )
    }

    // Test de la voix au lancement (une fois par démarrage de l'appli).
    var voixAbsente by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!voixVerifiee) {
            voixVerifiee = true
            voixAbsente = LecteurAudio.voixFrancaiseDisponible(context) == false
        }
    }
    if (voixAbsente && !proposerBatterie) {
        AlertDialog(
            onDismissRequest = { voixAbsente = false },
            title = { Text("Voix française absente") },
            text = {
                Text(
                    "La synthèse vocale du téléphone ne parle pas français (ou sa voix n'est pas téléchargée) : " +
                        "les annonces seraient muettes. Les sons d'allure et les bips, eux, fonctionnent.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    voixAbsente = false
                    ouvrir(context, Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                }) { Text("Installer la voix") }
            },
            dismissButton = { TextButton(onClick = { voixAbsente = false }) { Text("Plus tard") } },
        )
    }

    erreurPersonnalisation?.let { message ->
        DialogueErreurPersonnalisation(
            message = message,
            onFermer = { erreurPersonnalisation = null },
        )
    }

    // Une sortie en cours (ou qui vient de finir) passe devant tout le reste.
    if (sortie !is SortieEnDirect.Vue.Aucune) {
        EcranSortie(sortie, onFermer = { SortieEnDirect.acquitter() })
        return
    }

    when (val dest = destination) {
        is Destination.DepartBoucle -> EcranDepartBoucle(
            seanceId = dest.seanceId,
            ouverture = dest.ouverture,
            onRetour = { destination = dest.retour },
            onLancer = lancerSortie,
        )
        is Destination.TrajetGps -> EcranTrajetGps(
            ouverture = dest.ouverture,
            onRetour = { destination = Destination.Onglets(Onglet.SEANCES) },
            onLancer = { seance, parcours ->
                depot.enregistrerTemporaire(seance)
                lancerSortie(seance, parcours)
            },
            onPersonnaliser = personnaliser,
        )
        is Destination.Editeur -> EcranEditeur(
            seanceId = dest.seanceId,
            ouverture = dest.ouverture,
            onRetour = { destination = Destination.Onglets(dest.ongletOrigine) },
            onDemarrer = demarrer,
        )
        is Destination.DetailPlan -> EcranDetailPlan(
            planId = dest.planId,
            onRetour = { destination = Destination.Onglets(Onglet.PROGRAMMES) },
            onDemarrer = demarrer,
            onPersonnaliser = personnaliser,
        )
        is Destination.Onglets -> {
            val onglet = dest.onglet
            BackHandler(enabled = onglet != Onglet.SEANCES) { destination = Destination.Onglets(Onglet.SEANCES) }

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
                        for (o in Onglet.entries) {
                            NavigationBarItem(
                                selected = onglet == o,
                                onClick = { destination = Destination.Onglets(o) },
                                icon = {
                                    Icon(
                                        when (o) {
                                            Onglet.SEANCES -> Icons.Default.PlayArrow
                                            Onglet.PROGRAMMES -> Icons.Default.Star
                                            Onglet.JOURNAL -> Icons.AutoMirrored.Filled.List
                                            Onglet.REGLAGES -> Icons.Default.Settings
                                        },
                                        contentDescription = null,
                                    )
                                },
                                label = {
                                    Text(
                                        o.titre,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = Washi.sakura,
                                    selectedIconColor = Washi.sumi,
                                    selectedTextColor = Washi.sumi,
                                    unselectedIconColor = Washi.sumiDoux,
                                    unselectedTextColor = Washi.sumiDoux,
                                ),
                            )
                        }
                    }
                },
            ) { marges ->
                val m = Modifier.padding(marges)
                when (onglet) {
                    Onglet.SEANCES -> EcranSeances(
                        onOuvrir = ouvrirSeance,
                        onDemarrer = demarrer,
                        onPartirTrajetGps = {
                            ouvertures++
                            destination = Destination.TrajetGps(ouvertures)
                        },
                        onVoirProgrammes = { destination = Destination.Onglets(Onglet.PROGRAMMES) },
                        modifier = m,
                    )
                    Onglet.PROGRAMMES -> EcranProgrammes(
                        onOuvrirPlan = { destination = Destination.DetailPlan(it) },
                        onDemarrer = demarrer,
                        onPersonnaliser = personnaliser,
                        modifier = m,
                    )
                    Onglet.JOURNAL -> EcranJournal(m)
                    Onglet.REGLAGES -> EcranReglages(m)
                }
            }
        }
    }
}
