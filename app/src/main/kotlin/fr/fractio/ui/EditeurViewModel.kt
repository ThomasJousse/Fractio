package fr.fractio.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.fractio.FractioAppli
import fr.fractio.core.Allure
import fr.fractio.core.Bloc
import fr.fractio.core.Element
import fr.fractio.core.Etape
import fr.fractio.core.REPETITIONS_MAX
import fr.fractio.core.REPETITIONS_MIN
import fr.fractio.core.Seance
import fr.fractio.core.TypePartie
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** Tient la séance en cours d'édition ; chaque changement est enregistré tout seul. */
class EditeurViewModel(private val appli: FractioAppli, seanceId: String) : ViewModel() {
    private val _seance = MutableStateFlow<Seance?>(null)
    val seance: StateFlow<Seance?> = _seance
    private val _chargee = MutableStateFlow(false)
    val chargee: StateFlow<Boolean> = _chargee
    private val _erreur = MutableStateFlow<String?>(null)
    val erreur: StateFlow<String?> = _erreur
    private var enregistrement: Job? = null
    private val modifiee = AtomicBoolean(false)

    init {
        viewModelScope.launch {
            try {
                _seance.value = appli.depot.seance(seanceId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Échec du chargement de la séance", e)
                _erreur.value = "Impossible de charger cette séance."
            } finally {
                _chargee.value = true
            }
        }
    }

    fun effacerErreur() {
        _erreur.value = null
    }

    private fun modifier(transformation: (Seance) -> Seance) {
        val s = _seance.value ?: return
        _seance.value = transformation(s)
        modifiee.set(true)
        enregistrement?.cancel()
        enregistrement = viewModelScope.launch {
            delay(400)
            enregistrer()
        }
    }

    private var dernierEnregistrement: Deferred<Boolean>? = null

    private fun propre(s: Seance) = if (s.nom.isBlank()) s.copy(nom = "Sans nom") else s.copy(nom = s.nom.trim())

    /**
     * Enregistre la séance si elle a changé. Hors du ViewModel, pour aller au bout même si
     * l'écran se ferme, et à la suite du précédent enregistrement pour garder l'ordre.
     */
    private fun enregistrer(): Deferred<Boolean>? {
        enregistrement?.cancel()
        val s = _seance.value ?: return dernierEnregistrement
        if (!modifiee.compareAndSet(true, false)) return dernierEnregistrement
        val precedent = dernierEnregistrement
        val copie = propre(s)
        return appli.scopeAppli.async {
            precedent?.join()
            try {
                appli.depot.enregistrer(copie)
                _erreur.value = null
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Échec de l'enregistrement de la séance", e)
                modifiee.set(true)
                _erreur.value = "Impossible d'enregistrer la séance."
                false
            }
        }.also { dernierEnregistrement = it }
    }

    /** À la sortie de l'éditeur : enregistrement immédiat. */
    fun quitter() {
        enregistrer()
    }

    /** Enregistre tout de suite, puis lance [suite] avec la séance enregistrée si l'écriture réussit. */
    fun enregistrerPuis(suite: (Seance) -> Unit) {
        val s = _seance.value ?: return
        modifiee.set(true)
        val job = enregistrer()
        viewModelScope.launch {
            val ok = job?.await() ?: true
            if (ok) suite(propre(s))
        }
    }

    override fun onCleared() {
        enregistrer()
    }

    private companion object {
        const val TAG = "FractioEditeur"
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
