package fr.fractio.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.fractio.FractioAppli
import fr.fractio.core.BoucleFavorite
import fr.fractio.core.BouclesFavorites
import fr.fractio.core.CapCardinal
import fr.fractio.core.FiltreDeplacementGps
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.miseAPlat
import fr.fractio.donnees.Depot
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

/**
 * Pilote l'écran [EcranDepartBoucle] : charge la séance et les tracés GPS récents du journal,
 * résout le point de départ (GPS ou Domicile), applique les réglages de boucle (cap, sens,
 * distance ± 500 m, points de passage sur la carte), mémorise les tracés déjà proposés dans la
 * session pour éviter les répétitions et annule proprement toute requête précédente.
 */
class DepartBoucleViewModel(
    private val appli: FractioAppli,
    private val seanceId: String,
    permissionInitiale: Boolean = CapteurGps.autorisationAccordee(appli),
    private val debounceAjustementMs: Long = 350L,
    private val lirePositionGps: suspend (Context) -> PointGps? = { CapteurGps.positionActuelle(it) },
    private val chargerTracesJournal: suspend () -> List<List<PointGps>> = {
        appli.depot.tracesRecentesJournal(Depot.MAX_TRACES_RECENTES_JOURNAL)
    },
    private val genererBoucle: suspend (RequeteBoucle) -> ParcoursBoucle = { req ->
        RouteurBoucle.genererBoucle(
            depart = req.depart,
            distanceCibleMetres = req.distanceCibleMetres,
            indexCap = req.indexCap,
            cleOrs = req.cleOrs,
            capDegres = req.capDegres,
            sensHoraire = req.sensHoraire,
            pointsPassage = req.pointsPassage,
            tracesDejaVues = req.tracesDejaVues,
        )
    },
) : ViewModel() {

    private val _etat = MutableStateFlow(
        EtatDepartBoucle(
            permissionGps = permissionInitiale,
            domicile = appli.reglages.domicile.value,
            sensHoraire = (appli.reglages.indexCapBoucle / GenerateurWaypoints.NOMBRE_ORIENTATIONS) % 2 == 0,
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
            val tracesJournal = try {
                chargerTracesJournal().filter { it.size >= 2 }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Chargement des tracés récents du journal impossible", e)
                emptyList()
            }
            val etapes = seance?.miseAPlat().orEmpty()
            val distance = appli.reglages.profilVitesses.value.distanceEstimeeMetres(etapes)
            _etat.update {
                it.copy(
                    seance = seance,
                    chargee = true,
                    distanceBaseMetres = distance,
                    tracesJournal = tracesJournal,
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
                pointsPassage = emptyList(),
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
        val points = _etat.value.pointsPassage
        _etat.update { courant ->
            courant.copy(
                sensHoraire = !courant.sensHoraire,
                pointsPassage = if (courant.pointsPassage.size >= 2) {
                    courant.pointsPassage.asReversed()
                } else {
                    courant.pointsPassage
                },
            )
        }
        calculerBoucle(nouveauCap = points.size == 1)
    }

    /** Ajoute un point de passage obligé posé sur la carte (jusqu'à [EtatDepartBoucle.MAX_POINTS_PASSAGE]) et recalcule. */
    fun ajouterPointPassage(point: PointGps) {
        if (!FiltreDeplacementGps.estPointValide(point)) return
        val courant = _etat.value
        if (!courant.permissionGps && courant.domicile == null && courant.depart == null) return
        if (courant.limitePointsPassageAtteinte) {
            _etat.update {
                it.copy(messageInfo = "Limite de ${EtatDepartBoucle.MAX_POINTS_PASSAGE} points de passage atteinte.")
            }
            return
        }
        _etat.update {
            it.copy(
                pointsPassage = it.pointsPassage + point,
                boucleFavoriteActiveId = null,
                erreur = null,
            )
        }
        calculerBoucle(nouveauCap = false)
    }

    /** Retire le dernier point de passage posé sur la carte et recalcule la boucle. */
    fun retirerDernierPointPassage() {
        if (_etat.value.pointsPassage.isEmpty()) return
        _etat.update {
            it.copy(
                pointsPassage = it.pointsPassage.dropLast(1),
                boucleFavoriteActiveId = null,
                erreur = null,
            )
        }
        calculerBoucle(nouveauCap = false)
    }

    /** Efface tous les points de passage posés sur la carte et recalcule une boucle libre. */
    fun effacerPointsPassage() {
        if (_etat.value.pointsPassage.isEmpty()) return
        _etat.update {
            it.copy(
                pointsPassage = emptyList(),
                boucleFavoriteActiveId = null,
                erreur = null,
            )
        }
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
        calculerBoucle(nouveauCap = false, delaiMs = debounceAjustementMs, eviterTracesSession = false)
    }

    fun calculerBoucle(
        nouveauCap: Boolean,
        delaiMs: Long = 0L,
        eviterTracesSession: Boolean = true,
    ) {
        val seance = _etat.value.seance ?: return
        jobCalcul?.cancel()
        val id = ++requeteId
        jobCalcul = viewModelScope.launch {
            _etat.update { it.copy(erreur = null, boucleFavoriteActiveId = null) }
            val etatDebut = _etat.value
            if (!etatDebut.permissionGps && etatDebut.domicile == null && etatDebut.depart == null) {
                _etat.update { it.copy(chargement = null) }
                return@launch
            }
            if (delaiMs > 0L) delay(delaiMs)

            val origine = _etat.value.depart ?: resoudreOrigine(id) ?: return@launch
            val courant = _etat.value
            val pointsPassage = courant.pointsPassage
            val aPointsPassage = pointsPassage.isNotEmpty()
            val capChoisi = courant.capChoisi
            val indexCap = if (nouveauCap && (capChoisi == null || aPointsPassage)) {
                (appli.reglages.indexCapBoucle + 1).also { appli.reglages.indexCapBoucle = it }
            } else {
                appli.reglages.indexCapBoucle
            }
            if (nouveauCap && capChoisi != null && !aPointsPassage) {
                varianteCap = (varianteCap + 1) % GenerateurWaypoints.NOMBRE_VARIANTES_CAP
            } else if (nouveauCap && !sensForce && !aPointsPassage) {
                _etat.update { it.copy(sensHoraire = (indexCap / GenerateurWaypoints.NOMBRE_ORIENTATIONS) % 2 == 0) }
            }

            val capDegres = if (aPointsPassage) {
                null
            } else {
                capChoisi?.let { GenerateurWaypoints.capPourChoix(it, indexCap, varianteCap) }
            }
            val sensParam = if (!aPointsPassage && (sensForce || capChoisi != null)) _etat.value.sensHoraire else null
            val distanceCible = _etat.value.distanceCibleMetres
            val tracesDejaVues = if (eviterTracesSession) _etat.value.tracesDejaVues else _etat.value.tracesJournal

            _etat.update {
                val distTexte = GeometrieGps.formaterDistance(distanceCible.toInt())
                val msg = if (aPointsPassage) {
                    val nb = pointsPassage.size
                    "Tracé via $nb ${if (nb == 1) "passage" else "passages"} (~$distTexte)…"
                } else {
                    "Tracé de ta boucle (~$distTexte)…"
                }
                it.copy(chargement = msg)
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
                        pointsPassage = pointsPassage,
                        tracesDejaVues = tracesDejaVues,
                    ),
                )
                if (id == requeteId) {
                    _etat.update { etatCourant ->
                        etatCourant.copy(
                            parcours = resultat,
                            tracesSession = mettreAJourTracesSession(
                                existantes = etatCourant.tracesSession,
                                trace = resultat.points,
                                remplacerDerniere = !eviterTracesSession,
                            ),
                        )
                    }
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

    private fun mettreAJourTracesSession(
        existantes: List<List<PointGps>>,
        trace: List<PointGps>,
        remplacerDerniere: Boolean,
    ): List<List<PointGps>> {
        if (trace.size < 2) return existantes
        val base = if (remplacerDerniere && existantes.isNotEmpty()) existantes.dropLast(1) else existantes
        if (base.lastOrNull() == trace) return base
        val miseAJour = base + listOf(trace)
        return if (miseAJour.size > MAX_TRACES_SESSION) {
            miseAJour.takeLast(MAX_TRACES_SESSION)
        } else {
            miseAJour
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
        private const val MAX_TRACES_SESSION = 12
    }
}
