package fr.fractio.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.fractio.FractioAppli
import fr.fractio.core.BoucleFavorite
import fr.fractio.core.BouclesFavorites
import fr.fractio.core.CapCardinal
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Seance
import fr.fractio.core.miseAPlat
import fr.fractio.gps.CapteurGps
import fr.fractio.gps.RouteurBoucle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Paramètres transmis au routeur pour générer une boucle. */
data class RequeteBoucle(
    val depart: PointGps,
    val distanceCibleMetres: Double,
    val indexCap: Int,
    val cleOrs: String,
    val capDegres: Double?,
    val sensHoraire: Boolean?,
)

/** État complet de l'écran de préparation d'une boucle GPS avant le départ. */
data class EtatDepartBoucle(
    val seance: Seance? = null,
    val chargee: Boolean = false,
    val distanceBaseMetres: Double = 0.0,
    val ajustementDistanceMetres: Int = 0,
    val capChoisi: CapCardinal? = null,
    val sensHoraire: Boolean = true,
    val permissionGps: Boolean = false,
    val domicile: PointGps? = null,
    val depart: PointGps? = null,
    val utiliseDomicile: Boolean = false,
    val parcours: ParcoursBoucle? = null,
    val chargement: String? = null,
    val erreur: String? = null,
    val bouclesFavorites: List<BoucleFavorite> = emptyList(),
    val boucleFavoriteActiveId: String? = null,
    val messageInfo: String? = null,
) {
    val boucleFavoriteActive: BoucleFavorite?
        get() = bouclesFavorites.firstOrNull { it.id == boucleFavoriteActiveId }

    val distanceCibleMetres: Double
        get() = (distanceBaseMetres + ajustementDistanceMetres).coerceIn(
            GenerateurWaypoints.DISTANCE_BOUCLE_MIN_METRES,
            GenerateurWaypoints.DISTANCE_BOUCLE_MAX_METRES,
        )

    val peutReduireDistance: Boolean
        get() = distanceCibleMetres > GenerateurWaypoints.DISTANCE_BOUCLE_MIN_METRES + 1.0

    val peutAugmenterDistance: Boolean
        get() = distanceCibleMetres < GenerateurWaypoints.DISTANCE_BOUCLE_MAX_METRES - 1.0
}

/**
 * Pilote l'écran [EcranDepartBoucle] : charge la séance, résout le point de départ
 * (GPS ou Domicile), applique les réglages de boucle (cap, sens, distance ± 500 m),
 * lance le calcul et annule proprement toute requête précédente.
 */
class DepartBoucleViewModel(
    private val appli: FractioAppli,
    private val seanceId: String,
    permissionInitiale: Boolean = CapteurGps.autorisationAccordee(appli),
    private val debounceAjustementMs: Long = 350L,
    private val lirePositionGps: suspend (Context) -> PointGps? = { CapteurGps.positionActuelle(it) },
    private val genererBoucle: suspend (RequeteBoucle) -> ParcoursBoucle = { req ->
        RouteurBoucle.genererBoucle(
            depart = req.depart,
            distanceCibleMetres = req.distanceCibleMetres,
            indexCap = req.indexCap,
            cleOrs = req.cleOrs,
            capDegres = req.capDegres,
            sensHoraire = req.sensHoraire,
        )
    },
) : ViewModel() {

    private val _etat = MutableStateFlow(
        EtatDepartBoucle(
            permissionGps = permissionInitiale,
            domicile = appli.reglages.domicile.value,
            sensHoraire = (appli.reglages.indexCapBoucle / 8) % 2 == 0,
        ),
    )
    val etat: StateFlow<EtatDepartBoucle> = _etat.asStateFlow()

    private var jobCalcul: Job? = null
    private var requeteId = 0
    private var varianteCap = 0
    private var sensForce = false

    init {
        viewModelScope.launch {
            val seance = appli.depot.seance(seanceId)
            val etapes = seance?.miseAPlat().orEmpty()
            val distance = appli.reglages.profilVitesses.value.distanceEstimeeMetres(etapes)
            _etat.update {
                it.copy(
                    seance = seance,
                    chargee = true,
                    distanceBaseMetres = distance,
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
                _etat.update { it.copy(distanceBaseMetres = distance) }
            }
        }
        viewModelScope.launch {
            appli.depot.bouclesFavorites.collect { boucles ->
                _etat.update { courant ->
                    val activeValide = courant.boucleFavoriteActiveId?.takeIf { id -> boucles.any { it.id == id } }
                    courant.copy(bouclesFavorites = boucles, boucleFavoriteActiveId = activeValide)
                }
            }
        }
    }

    /** Sélectionne une boucle favorite enregistrée, exploitable immédiatement sans réseau. */
    fun selectionnerBoucleFavorite(boucle: BoucleFavorite) {
        jobCalcul?.cancel()
        requeteId++
        _etat.update {
            it.copy(
                depart = boucle.parcours.depart,
                utiliseDomicile = false,
                parcours = boucle.parcours,
                boucleFavoriteActiveId = boucle.id,
                chargement = null,
                erreur = null,
            )
        }
    }

    /** Enregistre le parcours actuellement affiché dans les boucles favorites hors-ligne. */
    fun enregistrerBoucleCourante(nom: String) {
        val parcours = _etat.value.parcours ?: return
        val boucle = BouclesFavorites.depuisParcours(parcours, nom, System.currentTimeMillis())
        viewModelScope.launch {
            try {
                appli.depot.enregistrerBoucleFavorite(boucle)
                _etat.update {
                    it.copy(
                        boucleFavoriteActiveId = boucle.id,
                        messageInfo = "Boucle enregistrée hors-ligne.",
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Échec de l'enregistrement de la boucle favorite", e)
                _etat.update { it.copy(messageInfo = "Impossible d'enregistrer cette boucle.") }
            }
        }
    }

    /** Supprime une boucle favorite enregistrée. */
    fun supprimerBoucleFavorite(id: String) {
        viewModelScope.launch {
            try {
                appli.depot.supprimerBoucleFavorite(id)
                _etat.update { courant ->
                    courant.copy(
                        boucleFavoriteActiveId = if (courant.boucleFavoriteActiveId == id) null else courant.boucleFavoriteActiveId,
                        messageInfo = "Boucle favorite supprimée.",
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Échec de la suppression de la boucle favorite ($id)", e)
                _etat.update { it.copy(messageInfo = "Impossible de supprimer cette boucle.") }
            }
        }
    }

    fun effacerMessageInfo() {
        _etat.update { it.copy(messageInfo = null) }
    }

    fun mettreAJourPermissionGps(accordee: Boolean) {
        _etat.update { it.copy(permissionGps = accordee) }
        if (accordee && _etat.value.parcours == null) {
            calculerBoucle(nouveauCap = false)
        }
    }

    /** Sélectionne (ou relâche en mode libre si déjà actif) un cap cardinal N / E / S / O. */
    fun choisirCap(cap: CapCardinal) {
        varianteCap = 0
        _etat.update { courant ->
            courant.copy(capChoisi = if (courant.capChoisi == cap) null else cap)
        }
        calculerBoucle(nouveauCap = false)
    }

    /** Inverse le sens de parcours (horaire ↔ antihoraire) et recalcule la boucle. */
    fun inverserSens() {
        sensForce = true
        _etat.update { it.copy(sensHoraire = !it.sensHoraire) }
        calculerBoucle(nouveauCap = false)
    }

    /** Ajuste la distance cible par pas de ± 500 m (dans les bornes autorisées) avec recalcul différé. */
    fun ajusterDistance(deltaMetres: Int) {
        val courant = _etat.value
        val actuelle = courant.distanceCibleMetres
        val cible = (actuelle + deltaMetres).coerceIn(
            GenerateurWaypoints.DISTANCE_BOUCLE_MIN_METRES,
            GenerateurWaypoints.DISTANCE_BOUCLE_MAX_METRES,
        )
        if (abs(cible - actuelle) < 1.0) return
        val nouvelAjustement = (cible - courant.distanceBaseMetres).roundToInt()
        _etat.update { it.copy(ajustementDistanceMetres = nouvelAjustement) }
        calculerBoucle(nouveauCap = false, delaiMs = debounceAjustementMs)
    }

    fun calculerBoucle(nouveauCap: Boolean, delaiMs: Long = 0L) {
        val seance = _etat.value.seance ?: return
        jobCalcul?.cancel()
        val id = ++requeteId
        jobCalcul = viewModelScope.launch {
            _etat.update { it.copy(erreur = null, boucleFavoriteActiveId = null) }
            val etatDebut = _etat.value
            if (!etatDebut.permissionGps && etatDebut.domicile == null) {
                _etat.update { it.copy(chargement = null) }
                return@launch
            }
            if (delaiMs > 0L) delay(delaiMs)

            val origine = _etat.value.depart ?: resoudreOrigine(id) ?: return@launch
            val capChoisi = _etat.value.capChoisi
            val indexCap = if (nouveauCap && capChoisi == null) {
                (appli.reglages.indexCapBoucle + 1).also { appli.reglages.indexCapBoucle = it }
            } else {
                appli.reglages.indexCapBoucle
            }
            if (nouveauCap && capChoisi != null) {
                varianteCap = (varianteCap + 1) % 3
            } else if (nouveauCap && !sensForce) {
                _etat.update { it.copy(sensHoraire = (indexCap / 8) % 2 == 0) }
            }

            val capDegres = capChoisi?.let { GenerateurWaypoints.capPourChoix(it, indexCap, varianteCap) }
            val sensParam = if (sensForce || capChoisi != null) _etat.value.sensHoraire else null
            val distanceCible = _etat.value.distanceCibleMetres

            _etat.update {
                it.copy(chargement = "Tracé de ta boucle (~${GeometrieGps.formaterDistance(distanceCible.toInt())})…")
            }
            try {
                val resultat = genererBoucle(
                    RequeteBoucle(
                        depart = origine,
                        distanceCibleMetres = distanceCible,
                        indexCap = indexCap,
                        cleOrs = appli.reglages.cleOrs,
                        capDegres = capDegres,
                        sensHoraire = sensParam,
                    ),
                )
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

    companion object {
        private const val TAG = "FractioDepartBoucle"
    }
}
