package fr.fractio.ui

import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.OptionsDosageTrace
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.ProfilVitesses
import fr.fractio.core.PropositionSeanceTrace
import fr.fractio.gps.LieuOsm

/** Étapes du flux « Partir d'un trajet GPS ». */
enum class EtapeTrajetGps {
    TRACE,
    PROPOSITIONS,
}

/** Champ de point actif pour la saisie d'adresse, les raccourcis et l'appui sur la carte. */
enum class ChampTrajet(val libelle: String) {
    DEPART("Départ"),
    DESTINATION("Destination"),
}

/** Provenance d'un point de départ ou de destination choisi par l'utilisateur. */
enum class OriginePoint {
    POSITION_GPS,
    DOMICILE,
    ADRESSE,
    CARTE,
}

/** Point géographique nommé choisi pour le départ ou la destination. */
data class PointTrajet(
    val point: PointGps,
    val libelle: String,
    val detail: String = "",
    val origine: OriginePoint,
)

/** Paramètres transmis au routeur pour calculer un trajet piéton A→B avec rallonge éventuelle. */
data class RequeteTrajet(
    val depart: PointGps,
    val arrivee: PointGps,
    val rallongeMetres: Int,
    val variante: Int,
    val cleOrs: String,
    val distanceDirecteMetres: Int?,
)

/** Les 4 états d'une recherche d'adresse/lieu sur OpenStreetMap (plus l'état inactif). */
sealed interface EtatRechercheAdresse {
    data object Inactive : EtatRechercheAdresse
    data object Chargement : EtatRechercheAdresse
    data class Resultats(val lieux: List<LieuOsm>) : EtatRechercheAdresse
    data object Vide : EtatRechercheAdresse
    data class Erreur(val message: String) : EtatRechercheAdresse
}

/** État complet du flux « Partir d'un trajet GPS » (étape 1 : trace et rallonge, étape 2 : propositions calibrées). */
data class EtatTrajetGps(
    val etape: EtapeTrajetGps = EtapeTrajetGps.TRACE,
    val permissionGps: Boolean = false,
    val positionGps: PointGps? = null,
    val rechercheGpsEnCours: Boolean = false,
    val erreurGps: String? = null,
    val domicile: PointGps? = null,
    val profilVitesses: ProfilVitesses = ProfilVitesses(),
    val depart: PointTrajet? = null,
    val destination: PointTrajet? = null,
    val texteDepart: String = "",
    val texteDestination: String = "",
    val champActif: ChampTrajet = ChampTrajet.DESTINATION,
    val etatRecherche: EtatRechercheAdresse = EtatRechercheAdresse.Inactive,
    val distanceDirecteMetres: Int? = null,
    val rallongeMetres: Int = 0,
    val varianteDetour: Int = 0,
    val parcours: ParcoursBoucle? = null,
    val calculTrajetEnCours: Boolean = false,
    val messageChargementTrajet: String? = null,
    val erreurTrajet: String? = null,
    val optionsDosage: OptionsDosageTrace = OptionsDosageTrace(),
    val propositions: List<PropositionSeanceTrace> = emptyList(),
) {
    val pretPourCalcul: Boolean
        get() = depart != null && destination != null

    val peutContinuerVersPropositions: Boolean
        get() = parcours != null && !calculTrajetEnCours && erreurTrajet == null

    val distanceActuelleMetres: Int?
        get() = parcours?.distanceTotaleMetres

    val rallongeActive: Boolean
        get() = rallongeMetres > 0

    val peutInverser: Boolean
        get() = depart != null || destination != null || texteDepart.isNotBlank() || texteDestination.isNotBlank()

    val peutReduireRallonge: Boolean
        get() = pretPourCalcul && rallongeMetres > 0

    val peutAugmenterRallonge: Boolean
        get() {
            if (!pretPourCalcul) return false
            val base = distanceDirecteMetres ?: parcours?.distanceTotaleMetres ?: return false
            return base + rallongeMetres + GenerateurWaypoints.PAS_RALLONGE_TRAJET_METRES <=
                GenerateurWaypoints.DISTANCE_BOUCLE_MAX_METRES.toInt()
        }

    val pointReferenceCarte: PointGps?
        get() = depart?.point ?: positionGps ?: domicile ?: destination?.point
}
