package fr.fractio.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.fractio.FractioAppli
import fr.fractio.core.FiltreDeplacementGps
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.GeometrieGps
import fr.fractio.core.OptionsDosageTrace
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.gps.CapteurGps
import fr.fractio.gps.GeocodeurOsm
import fr.fractio.gps.LieuOsm
import fr.fractio.gps.RouteurBoucle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Pilote le choix d'une trace GPS en mode Départ → Arrivée ou Point par point :
 * pré-remplissage du Départ (GPS ou Domicile), recherche d'adresses OSM, pose directe sur la carte,
 * raccourcis Ma position / Domicile, inversion Départ ↔ Destination, ajout jusqu'à 25 points,
 * fermeture en boucle, calcul automatique du trajet piéton et rallonge par pas de ±500 m avec
 * variante « Autre détour ».
 */
class TrajetGpsViewModel(
    private val appli: FractioAppli,
    permissionInitiale: Boolean = CapteurGps.autorisationAccordee(appli),
    private val debounceRechercheMs: Long = 350L,
    private val debounceRallongeMs: Long = 350L,
    private val lirePositionGps: suspend (Context) -> PointGps? = { CapteurGps.positionActuelle(it) },
    private val rechercherAdresse: suspend (String, PointGps?) -> List<LieuOsm> = { requete, proximite ->
        GeocodeurOsm.rechercher(requete = requete, proximite = proximite)
    },
    private val calculerTrajetRouteur: suspend (RequeteTrajet) -> ParcoursBoucle = { req ->
        RouteurBoucle.calculerItinerairePoints(
            points = req.points,
            fermerEnBoucle = req.fermerEnBoucle,
            rallongeMetres = req.rallongeMetres,
            variante = req.variante,
            cleOrs = req.cleOrs,
            distanceDirecteMetres = req.distanceDirecteMetres,
        )
    },
) : ViewModel() {

    private val domicileInitial = appli.reglages.domicile.value
    private val profilInitial = appli.reglages.profilVitesses.value

    private val _etat = MutableStateFlow(
        EtatTrajetGps(
            permissionGps = permissionInitiale,
            domicile = domicileInitial,
            profilVitesses = profilInitial,
            champActif = if (permissionInitiale || domicileInitial != null) {
                ChampTrajet.DESTINATION
            } else {
                ChampTrajet.DEPART
            },
        ),
    )
    val etat: StateFlow<EtatTrajetGps> = _etat.asStateFlow()

    private var jobGps: Job? = null
    private var jobRecherche: Job? = null
    private var jobTrajet: Job? = null
    private var rechercheId = 0
    private var requeteTrajetId = 0

    init {
        viewModelScope.launch {
            appli.reglages.domicile.collect { dom ->
                _etat.update { courant ->
                    val preRemplirDomicile = dom != null &&
                        !courant.estModePointParPoint &&
                        courant.depart == null &&
                        courant.texteDepart.isBlank() &&
                        !courant.rechercheGpsEnCours &&
                        !courant.permissionGps
                    if (preRemplirDomicile) {
                        courant.copy(
                            domicile = dom,
                            depart = PointTrajet(dom, LIBELLE_DOMICILE, origine = OriginePoint.DOMICILE),
                            texteDepart = LIBELLE_DOMICILE,
                            champActif = ChampTrajet.DESTINATION,
                        )
                    } else {
                        courant.copy(domicile = dom)
                    }
                }
            }
        }
        viewModelScope.launch {
            appli.reglages.profilVitesses.collect { profil ->
                _etat.update { courant ->
                    if (courant.profilVitesses == profil) {
                        courant
                    } else {
                        courant.copy(
                            profilVitesses = profil,
                            propositions = genererPropositionsSiPret(courant.parcours, profil, courant.optionsDosage),
                        )
                    }
                }
            }
        }
        initialiserDepart()
    }

    /** Bascule entre le mode « Départ → Arrivée » et le mode « Point par point » en conservant le départ existant. */
    fun changerModeSaisie(mode: ModeSaisieTrajet) {
        if (_etat.value.modeSaisie == mode) return
        annulerRechercheEnCours()
        annulerCalculTrajet()
        _etat.update { it.appliquerChangementMode(mode) }
        if (_etat.value.pretPourCalcul) {
            calculerTrajet(delaiMs = 0L)
        }
    }

    /** Sélectionne quel champ (Départ ou Destination) reçoit la saisie, les raccourcis et l'appui carte. */
    fun selectionnerChampActif(champ: ChampTrajet) {
        if (_etat.value.champActif == champ) return
        annulerRechercheEnCours()
        _etat.update {
            it.copy(
                champActif = champ,
                etatRecherche = EtatRechercheAdresse.Inactive,
            )
        }
    }

    /** Met à jour le texte saisi pour [champ] et lance une recherche OSM après un court délai. */
    fun modifierTexte(champ: ChampTrajet, valeur: String) {
        _etat.update { courant ->
            when (champ) {
                ChampTrajet.DEPART -> courant.copy(champActif = champ, texteDepart = valeur)
                ChampTrajet.DESTINATION -> courant.copy(champActif = champ, texteDestination = valeur)
            }
        }
        lancerRecherche(valeur)
    }

    /** Met à jour le texte de recherche d'adresse pour ajouter un point en mode « Point par point ». */
    fun modifierTexteAjoutPoint(valeur: String) {
        if (!_etat.value.estModePointParPoint || _etat.value.limitePointsAtteinte) return
        _etat.update { it.copy(texteAjoutPoint = valeur) }
        lancerRecherche(valeur)
    }

    /** Efface la saisie de recherche d'adresse en mode « Point par point ». */
    fun effacerTexteAjoutPoint() {
        annulerRechercheEnCours()
        _etat.update {
            it.copy(
                texteAjoutPoint = "",
                etatRecherche = EtatRechercheAdresse.Inactive,
            )
        }
    }

    /** Relance la recherche d'adresse du champ actif (utile depuis l'état d'erreur). */
    fun relancerRecherche() {
        val courant = _etat.value
        val texte = when {
            courant.estModePointParPoint -> courant.texteAjoutPoint
            courant.champActif == ChampTrajet.DEPART -> courant.texteDepart
            else -> courant.texteDestination
        }
        lancerRecherche(texte, delaiMs = 0L)
    }

    /** Efface le champ demandé et réinitialise le trajet calculé. */
    fun effacerChamp(champ: ChampTrajet) {
        annulerRechercheEnCours()
        annulerCalculTrajet()
        _etat.update { courant ->
            val base = courant.reinitialiserParcours().copy(champActif = champ)
            when (champ) {
                ChampTrajet.DEPART -> base.copy(depart = null, texteDepart = "")
                ChampTrajet.DESTINATION -> base.copy(destination = null, texteDestination = "")
            }
        }
    }

    /** Retire le dernier point posé en mode « Point par point » et recalcule si au moins 2 points restent. */
    fun annulerDernierPoint() {
        val courant = _etat.value
        if (!courant.estModePointParPoint || courant.pointsParcours.isEmpty()) return
        annulerRechercheEnCours()
        annulerCalculTrajet()
        val restants = courant.pointsParcours.dropLast(1)
        _etat.update { it.reinitialiserParcours().copy(pointsParcours = restants) }
        if (restants.size >= 2) {
            calculerTrajet(delaiMs = 0L)
        }
    }

    /** Efface tous les points posés en mode « Point par point » et réinitialise le trajet. */
    fun effacerPointsParcours() {
        val courant = _etat.value
        if (!courant.estModePointParPoint) return
        if (courant.pointsParcours.isEmpty() && courant.texteAjoutPoint.isEmpty()) return
        annulerRechercheEnCours()
        annulerCalculTrajet()
        _etat.update { it.reinitialiserParcours().copy(pointsParcours = emptyList(), texteAjoutPoint = "") }
    }

    /** Active ou désactive « Fermer en boucle » en mode « Point par point » et recalcule automatiquement. */
    fun basculerFermerEnBoucle() {
        val courant = _etat.value
        if (!courant.estModePointParPoint) return
        annulerCalculTrajet()
        _etat.update {
            it.copy(
                etape = EtapeTrajetGps.TRACE,
                fermerEnBoucle = !it.fermerEnBoucle,
                distanceDirecteMetres = null,
                rallongeMetres = 0,
                varianteDetour = 0,
                erreurTrajet = null,
            )
        }
        if (_etat.value.pretPourCalcul) {
            calculerTrajet(delaiMs = 0L)
        }
    }

    /** Applique un lieu issu de la recherche OSM sur le champ actif ou l'ajoute au parcours point par point. */
    fun selectionnerLieu(lieu: LieuOsm) {
        val point = PointTrajet(
            point = lieu.point,
            libelle = lieu.libelle,
            detail = lieu.detail,
            origine = OriginePoint.ADRESSE,
        )
        if (_etat.value.estModePointParPoint) {
            ajouterPointParcours(point)
        } else {
            appliquerPoint(_etat.value.champActif, point)
        }
    }

    /** Pose un point par appui direct sur la carte pour le champ actif ou l'ajoute en mode « Point par point ». */
    fun poserPointSurCarte(point: PointGps) {
        if (!FiltreDeplacementGps.estPointValide(point)) return
        val detail = String.format(Locale.FRANCE, "%.4f, %.4f", point.lat, point.lon)
        val choix = PointTrajet(
            point = point,
            libelle = LIBELLE_CARTE,
            detail = detail,
            origine = OriginePoint.CARTE,
        )
        if (_etat.value.estModePointParPoint) {
            ajouterPointParcours(choix)
        } else {
            appliquerPoint(_etat.value.champActif, choix)
        }
    }

    /** Applique le raccourci « Ma position » sur [champ] (ou l'ajoute en mode « Point par point »). */
    fun utiliserMaPosition(champ: ChampTrajet = _etat.value.champActif) {
        val courant = _etat.value
        if (courant.estModePointParPoint && courant.limitePointsAtteinte) return
        _etat.update { it.copy(champActif = champ, erreurGps = null) }
        if (!_etat.value.permissionGps) {
            _etat.update {
                it.copy(erreurGps = "Autorise la localisation pour utiliser ta position actuelle.")
            }
            return
        }
        val modePointParPoint = courant.estModePointParPoint
        jobGps?.cancel()
        jobGps = viewModelScope.launch {
            _etat.update { it.copy(rechercheGpsEnCours = true, erreurGps = null) }
            try {
                val pt = lirePositionGps(appli) ?: _etat.value.positionGps
                if (pt != null && FiltreDeplacementGps.estPointValide(pt)) {
                    _etat.update { it.copy(positionGps = pt) }
                    val choix = PointTrajet(pt, LIBELLE_MA_POSITION, origine = OriginePoint.POSITION_GPS)
                    if (modePointParPoint && _etat.value.estModePointParPoint) {
                        ajouterPointParcours(choix)
                    } else if (!modePointParPoint && !_etat.value.estModePointParPoint) {
                        appliquerPoint(champ = champ, point = choix)
                    }
                } else {
                    _etat.update {
                        it.copy(erreurGps = "Position GPS introuvable pour l'instant. Cherche une adresse ou touche la carte.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Échec de la récupération GPS", e)
                _etat.update {
                    it.copy(erreurGps = "Impossible de récupérer ta position GPS.")
                }
            } finally {
                _etat.update { it.copy(rechercheGpsEnCours = false) }
            }
        }
    }

    /** Applique le raccourci « Domicile » sur [champ] (ou l'ajoute en mode « Point par point »). */
    fun utiliserDomicile(champ: ChampTrajet = _etat.value.champActif) {
        val courant = _etat.value
        val dom = courant.domicile ?: return
        val choix = PointTrajet(dom, LIBELLE_DOMICILE, origine = OriginePoint.DOMICILE)
        if (courant.estModePointParPoint) {
            ajouterPointParcours(choix)
        } else {
            appliquerPoint(champ = champ, point = choix)
        }
    }

    /** Met à jour l'état de l'autorisation GPS après le dialogue système Android. */
    fun mettreAJourPermissionGps(accordee: Boolean, cibleSiAccordee: ChampTrajet? = null) {
        _etat.update { it.copy(permissionGps = accordee, erreurGps = null) }
        if (!accordee) {
            if (cibleSiAccordee != null) {
                _etat.update {
                    it.copy(erreurGps = "Localisation refusée. Choisis une adresse ou touche la carte.")
                }
            }
            return
        }
        val courant = _etat.value
        if (courant.estModePointParPoint) {
            if (cibleSiAccordee != null || courant.pointsParcours.isEmpty()) {
                utiliserMaPosition()
            }
            return
        }
        when {
            cibleSiAccordee != null -> utiliserMaPosition(cibleSiAccordee)
            courant.depart == null || courant.depart.origine == OriginePoint.DOMICILE ->
                utiliserMaPosition(ChampTrajet.DEPART)
        }
    }

    /** Inverse Départ ↔ Destination et recalcule automatiquement le trajet si les deux points existent. */
    fun inverserDepartDestination() {
        if (!_etat.value.peutInverser) return
        annulerRechercheEnCours()
        annulerCalculTrajet()
        _etat.update { it.appliquerInversion() }
        if (_etat.value.pretPourCalcul) {
            calculerTrajet(delaiMs = 0L)
        }
    }

    /**
     * Ajuste la rallonge de distance par pas de ±500 m (sans jamais descendre sous le trajet direct
     * ni dépasser la borne maximale de 45 km).
     */
    fun ajusterRallonge(deltaMetres: Int) {
        val courant = _etat.value
        if (!courant.pretPourCalcul) return
        val base = courant.distanceDirecteMetres ?: courant.parcours?.distanceTotaleMetres ?: return
        val maxRallonge = (GenerateurWaypoints.DISTANCE_BOUCLE_MAX_METRES.toInt() - base).coerceAtLeast(0)
        val nouvelleRallonge = (courant.rallongeMetres + deltaMetres).coerceIn(0, maxRallonge)
        if (nouvelleRallonge == courant.rallongeMetres) return
        _etat.update {
            it.copy(
                rallongeMetres = nouvelleRallonge,
                varianteDetour = if (nouvelleRallonge == 0) 0 else it.varianteDetour,
            )
        }
        calculerTrajet(delaiMs = debounceRallongeMs)
    }

    /** Explore une autre variante de détour lorsque une rallonge est active. */
    fun autreDetour() {
        val courant = _etat.value
        if (!courant.pretPourCalcul || !courant.rallongeActive) return
        _etat.update { it.copy(varianteDetour = it.varianteDetour + 1) }
        calculerTrajet(delaiMs = 0L)
    }

    /** Relance manuellement le calcul du trajet après une erreur. */
    fun reessayerCalculTrajet() {
        if (!_etat.value.pretPourCalcul) return
        calculerTrajet(delaiMs = 0L)
    }

    /** Passe à l'étape 2 (propositions de séances calibrées sur la trace choisie). */
    fun ouvrirPropositions() {
        val courant = _etat.value
        val parcours = courant.parcours ?: return
        if (!courant.peutContinuerVersPropositions) return
        val propositions = courant.propositions.ifEmpty {
            genererPropositionsSiPret(parcours, courant.profilVitesses, courant.optionsDosage)
        }
        _etat.update {
            it.copy(
                etape = EtapeTrajetGps.PROPOSITIONS,
                propositions = propositions,
            )
        }
    }

    /** Revient à l'étape 1 (trace et rallonge) en conservant les choix courants. */
    fun revenirAuTrajet() {
        if (_etat.value.etape == EtapeTrajetGps.TRACE) return
        _etat.update { it.copy(etape = EtapeTrajetGps.TRACE) }
    }

    /** Active ou désactive l'option de dosage « + de marche » et régénère instantanément les propositions. */
    fun basculerPlusDeMarche() {
        mettreAJourDosage { it.copy(plusDeMarche = !it.plusDeMarche) }
    }

    /** Active ou désactive l'option de dosage « + de footing » et régénère instantanément les propositions. */
    fun basculerPlusDeFooting() {
        mettreAJourDosage { it.copy(plusDeFooting = !it.plusDeFooting) }
    }

    /** Active ou désactive l'option de dosage « + de blocs » et régénère instantanément les propositions. */
    fun basculerPlusDeBlocs() {
        mettreAJourDosage { it.copy(plusDeBlocs = !it.plusDeBlocs) }
    }

    /** Remet les options de dosage à zéro et régénère les propositions calibrées sur la trace. */
    fun reinitialiserDosage() {
        if (_etat.value.optionsDosage.estNeutre) return
        mettreAJourDosage { OptionsDosageTrace() }
    }

    private fun mettreAJourDosage(transformation: (OptionsDosageTrace) -> OptionsDosageTrace) {
        _etat.update { courant ->
            val nouvellesOptions = transformation(courant.optionsDosage)
            courant.copy(
                optionsDosage = nouvellesOptions,
                propositions = genererPropositionsSiPret(courant.parcours, courant.profilVitesses, nouvellesOptions),
            )
        }
    }

    private fun initialiserDepart() {
        val courant = _etat.value
        if (courant.permissionGps) {
            jobGps = viewModelScope.launch {
                _etat.update { it.copy(rechercheGpsEnCours = true, erreurGps = null) }
                try {
                    val pt = lirePositionGps(appli)
                    if (pt != null && FiltreDeplacementGps.estPointValide(pt)) {
                        _etat.update { c ->
                            val pointGps = PointTrajet(pt, LIBELLE_MA_POSITION, origine = OriginePoint.POSITION_GPS)
                            when {
                                c.estModePointParPoint && c.pointsParcours.isEmpty() -> c.copy(
                                    positionGps = pt,
                                    pointsParcours = listOf(pointGps),
                                )
                                c.depart != null || c.texteDepart.isNotBlank() -> c.copy(positionGps = pt)
                                else -> c.copy(
                                    positionGps = pt,
                                    depart = pointGps,
                                    texteDepart = LIBELLE_MA_POSITION,
                                    champActif = ChampTrajet.DESTINATION,
                                )
                            }
                        }
                    } else {
                        appliquerDomicileParDefautOuErreur()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Échec de la localisation initiale", e)
                    appliquerDomicileParDefautOuErreur()
                } finally {
                    _etat.update { it.copy(rechercheGpsEnCours = false) }
                }
            }
        } else if (courant.domicile != null) {
            _etat.update {
                it.copy(
                    depart = PointTrajet(courant.domicile, LIBELLE_DOMICILE, origine = OriginePoint.DOMICILE),
                    texteDepart = LIBELLE_DOMICILE,
                    champActif = ChampTrajet.DESTINATION,
                )
            }
        }
    }

    private fun appliquerDomicileParDefautOuErreur() {
        _etat.update { c ->
            if (c.depart != null || c.texteDepart.isNotBlank()) return@update c
            val dom = c.domicile
            if (dom != null) {
                c.copy(
                    depart = PointTrajet(dom, LIBELLE_DOMICILE, origine = OriginePoint.DOMICILE),
                    texteDepart = LIBELLE_DOMICILE,
                    champActif = ChampTrajet.DESTINATION,
                )
            } else {
                c.copy(
                    champActif = ChampTrajet.DEPART,
                    erreurGps = "Position GPS introuvable pour l'instant. Cherche une adresse ou touche la carte.",
                )
            }
        }
    }

    private fun ajouterPointParcours(point: PointTrajet) {
        annulerRechercheEnCours()
        if (_etat.value.limitePointsAtteinte) {
            _etat.update {
                it.copy(
                    texteAjoutPoint = "",
                    etatRecherche = EtatRechercheAdresse.Inactive,
                )
            }
            return
        }
        _etat.update { courant ->
            courant.copy(
                pointsParcours = courant.pointsParcours + point,
                texteAjoutPoint = "",
                etatRecherche = EtatRechercheAdresse.Inactive,
                erreurGps = null,
                distanceDirecteMetres = null,
                rallongeMetres = 0,
                varianteDetour = 0,
                erreurTrajet = null,
            )
        }
        if (_etat.value.pretPourCalcul) {
            calculerTrajet(delaiMs = 0L)
        }
    }

    private fun appliquerPoint(champ: ChampTrajet, point: PointTrajet) {
        annulerRechercheEnCours()
        _etat.update { it.appliquerPointChamp(champ, point) }
        if (_etat.value.pretPourCalcul) {
            calculerTrajet(delaiMs = 0L)
        }
    }

    private fun lancerRecherche(requeteBrute: String, delaiMs: Long = debounceRechercheMs) {
        annulerRechercheEnCours()
        val propre = GeocodeurOsm.nettoyerRequete(requeteBrute)
        if (propre.length < GeocodeurOsm.LONGUEUR_MIN_REQUETE) {
            _etat.update { it.copy(etatRecherche = EtatRechercheAdresse.Inactive) }
            return
        }
        val id = ++rechercheId
        jobRecherche = viewModelScope.launch {
            if (delaiMs > 0L) delay(delaiMs)
            _etat.update { it.copy(etatRecherche = EtatRechercheAdresse.Chargement) }
            try {
                val lieux = rechercherAdresse(propre, _etat.value.pointReferenceCarte)
                if (id == rechercheId) {
                    val resultat = if (lieux.isEmpty()) {
                        EtatRechercheAdresse.Vide
                    } else {
                        EtatRechercheAdresse.Resultats(lieux)
                    }
                    _etat.update { it.copy(etatRecherche = resultat) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (id == rechercheId) {
                    _etat.update {
                        it.copy(
                            etatRecherche = EtatRechercheAdresse.Erreur(
                                e.message ?: "Impossible de rechercher cette adresse.",
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun calculerTrajet(delaiMs: Long) {
        val etatCourant = _etat.value
        val cible = etatCourant.extraireCibleCalcul() ?: return
        val pointsRequete = cible.points
        val fermerEnBoucle = cible.fermerEnBoucle
        annulerCalculTrajet()
        val id = ++requeteTrajetId

        val distanceVolOiseau = GeometrieGps.longueurTraceMetres(pointsRequete)
        val rallongeInitiale = etatCourant.rallongeMetres
        if (distanceVolOiseau < SEUIL_POINTS_CONFONDUS_METRES && rallongeInitiale == 0) {
            val msg = if (etatCourant.estModePointParPoint) {
                "Les points choisis sont au même endroit : place un autre point ou ajoute +500 m."
            } else {
                "Départ et destination sont au même endroit : choisis un autre point ou ajoute +500 m."
            }
            _etat.update {
                it.copy(
                    parcours = null,
                    propositions = emptyList(),
                    distanceDirecteMetres = 0,
                    calculTrajetEnCours = false,
                    messageChargementTrajet = null,
                    erreurTrajet = msg,
                )
            }
            return
        }

        val departRequete = pointsRequete.first()
        val arriveeRequete = if (fermerEnBoucle) departRequete else pointsRequete.last()

        jobTrajet = viewModelScope.launch {
            _etat.update { it.copy(erreurTrajet = null) }
            if (delaiMs > 0L) delay(delaiMs)

            val courant = _etat.value
            val rallonge = courant.rallongeMetres
            val variante = courant.varianteDetour
            val directe = courant.distanceDirecteMetres
            val messageChargement = when {
                rallonge > 0 -> "Calcul du détour (+${GeometrieGps.formaterDistance(rallonge)})…"
                fermerEnBoucle -> "Calcul de la boucle piétonne…"
                else -> "Calcul du trajet piéton…"
            }
            _etat.update {
                it.copy(
                    calculTrajetEnCours = true,
                    messageChargementTrajet = messageChargement,
                )
            }
            try {
                val resultat = calculerTrajetRouteur(
                    RequeteTrajet(
                        depart = departRequete,
                        arrivee = arriveeRequete,
                        rallongeMetres = rallonge,
                        variante = variante,
                        cleOrs = appli.reglages.cleOrs,
                        distanceDirecteMetres = directe,
                        points = pointsRequete,
                        fermerEnBoucle = fermerEnBoucle,
                    ),
                )
                if (id == requeteTrajetId) {
                    _etat.update { c ->
                        c.copy(
                            parcours = resultat,
                            propositions = genererPropositionsSiPret(resultat, c.profilVitesses, c.optionsDosage),
                            distanceDirecteMetres = if (rallonge == 0) {
                                resultat.distanceTotaleMetres
                            } else {
                                c.distanceDirecteMetres ?: resultat.distanceTotaleMetres
                            },
                            erreurTrajet = null,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (id == requeteTrajetId) {
                    _etat.update {
                        it.copy(
                            parcours = null,
                            propositions = emptyList(),
                            erreurTrajet = e.message ?: "Impossible de calculer ce trajet piéton.",
                        )
                    }
                }
            } finally {
                if (id == requeteTrajetId) {
                    _etat.update {
                        it.copy(
                            calculTrajetEnCours = false,
                            messageChargementTrajet = null,
                        )
                    }
                }
            }
        }
    }

    private fun annulerRechercheEnCours() {
        jobRecherche?.cancel()
        rechercheId++
    }

    private fun annulerCalculTrajet() {
        jobTrajet?.cancel()
        requeteTrajetId++
    }

    companion object {
        private const val TAG = "FractioTrajetGps"
        private const val SEUIL_POINTS_CONFONDUS_METRES = 50.0
        const val LIBELLE_MA_POSITION = "Ma position"
        const val LIBELLE_DOMICILE = "Domicile"
        const val LIBELLE_CARTE = "Point sur la carte"
    }
}
