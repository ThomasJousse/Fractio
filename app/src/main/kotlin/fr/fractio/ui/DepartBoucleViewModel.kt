package fr.fractio.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.fractio.FractioAppli
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Seance
import fr.fractio.core.miseAPlat
import fr.fractio.gps.CapteurGps
import fr.fractio.gps.RouteurBoucle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** État complet de l'écran de préparation d'une boucle GPS avant le départ. */
data class EtatDepartBoucle(
    val seance: Seance? = null,
    val chargee: Boolean = false,
    val distanceCibleMetres: Double = 0.0,
    val permissionGps: Boolean = false,
    val domicile: PointGps? = null,
    val depart: PointGps? = null,
    val utiliseDomicile: Boolean = false,
    val parcours: ParcoursBoucle? = null,
    val chargement: String? = null,
    val erreur: String? = null,
)

/**
 * Pilote l'écran [EcranDepartBoucle] : charge la séance, résout le point de départ
 * (GPS ou Domicile), lance le calcul de boucle et annule proprement toute requête
 * précédente en cas de double appui ou de changement d'orientation.
 */
class DepartBoucleViewModel(
    private val appli: FractioAppli,
    private val seanceId: String,
    permissionInitiale: Boolean = CapteurGps.autorisationAccordee(appli),
    private val lirePositionGps: suspend (Context) -> PointGps? = { CapteurGps.positionActuelle(it) },
    private val genererBoucle: suspend (PointGps, Double, Int, String) -> ParcoursBoucle = { depart, distance, indexCap, cleOrs ->
        RouteurBoucle.genererBoucle(depart, distance, indexCap, cleOrs)
    },
) : ViewModel() {

    private val _etat = MutableStateFlow(
        EtatDepartBoucle(
            permissionGps = permissionInitiale,
            domicile = appli.reglages.domicile.value,
        ),
    )
    val etat: StateFlow<EtatDepartBoucle> = _etat.asStateFlow()

    private var jobCalcul: Job? = null
    private var requeteId = 0

    init {
        viewModelScope.launch {
            val seance = appli.depot.seance(seanceId)
            val etapes = seance?.miseAPlat().orEmpty()
            val distance = appli.reglages.profilVitesses.value.distanceEstimeeMetres(etapes)
            _etat.update {
                it.copy(
                    seance = seance,
                    chargee = true,
                    distanceCibleMetres = distance,
                )
            }
            declencherSiPret()
        }
        viewModelScope.launch {
            appli.reglages.domicile.collect { dom ->
                _etat.update { it.copy(domicile = dom) }
                declencherSiPret()
            }
        }
        viewModelScope.launch {
            appli.reglages.profilVitesses.collect { vitesses ->
                val seance = _etat.value.seance ?: return@collect
                val distance = vitesses.distanceEstimeeMetres(seance.miseAPlat())
                _etat.update { it.copy(distanceCibleMetres = distance) }
            }
        }
    }

    fun mettreAJourPermissionGps(accordee: Boolean) {
        _etat.update { it.copy(permissionGps = accordee) }
        if (accordee && _etat.value.parcours == null) {
            calculerBoucle(nouveauCap = false)
        }
    }

    fun calculerBoucle(nouveauCap: Boolean) {
        val seance = _etat.value.seance ?: return
        jobCalcul?.cancel()
        val id = ++requeteId
        jobCalcul = viewModelScope.launch {
            _etat.update { it.copy(erreur = null) }
            val etatDebut = _etat.value
            if (!etatDebut.permissionGps && etatDebut.domicile == null) {
                _etat.update { it.copy(chargement = null) }
                return@launch
            }
            val origine = etatDebut.depart ?: resoudreOrigine(id) ?: return@launch
            val indexCap = if (nouveauCap) {
                (appli.reglages.indexCapBoucle + 1).also { appli.reglages.indexCapBoucle = it }
            } else {
                appli.reglages.indexCapBoucle
            }
            val distanceCible = _etat.value.distanceCibleMetres
            _etat.update {
                it.copy(chargement = "Tracé de ta boucle (~${GeometrieGps.formaterDistance(distanceCible.toInt())})…")
            }
            try {
                val resultat = genererBoucle(origine, distanceCible, indexCap, appli.reglages.cleOrs)
                if (id == requeteId) {
                    _etat.update { it.copy(parcours = resultat) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (id == requeteId) {
                    _etat.update {
                        it.copy(
                            parcours = null,
                            erreur = e.message ?: "Impossible de tracer la boucle pour « ${seance.nom} ».",
                        )
                    }
                }
            } finally {
                if (id == requeteId) {
                    _etat.update { it.copy(chargement = null) }
                }
            }
        }
    }

    private fun declencherSiPret() {
        val e = _etat.value
        if (e.seance != null && (e.permissionGps || e.domicile != null) && e.parcours == null && e.chargement == null && e.erreur == null) {
            calculerBoucle(nouveauCap = false)
        }
    }

    private suspend fun resoudreOrigine(id: Int): PointGps? {
        val courant = _etat.value
        _etat.update { it.copy(chargement = "Recherche de ta position GPS…") }
        val gps = if (courant.permissionGps) lirePositionGps(appli) else null
        val dom = _etat.value.domicile
        val (origine, depuisDomicile) = when {
            gps != null -> gps to false
            dom != null -> dom to true
            else -> {
                if (id == requeteId) {
                    _etat.update {
                        it.copy(
                            chargement = null,
                            erreur = "Position GPS introuvable (essaie près d'une fenêtre ou enregistre ton domicile dans Réglages).",
                        )
                    }
                }
                return null
            }
        }
        if (id == requeteId) {
            _etat.update { it.copy(depart = origine, utiliseDomicile = depuisDomicile) }
        }
        return origine
    }
}
