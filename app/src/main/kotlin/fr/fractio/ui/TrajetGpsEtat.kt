package fr.fractio.ui

import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.GeometrieGps
import fr.fractio.core.OptionsDosageTrace
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.ProfilVitesses
import fr.fractio.core.PropositionSeanceTrace
import fr.fractio.gps.LieuOsm
import fr.fractio.gps.RouteurBoucle

/** Étapes du flux « Partir d'un trajet GPS ». */
enum class EtapeTrajetGps {
    TRACE,
    PROPOSITIONS,
}

/** Mode de saisie du trajet GPS : classique Départ → Arrivée ou tracé Point par point. */
enum class ModeSaisieTrajet(val libelle: String) {
    DEPART_DESTINATION("Départ → Arrivée"),
    POINT_PAR_POINT("Point par point"),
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

/** Paramètres transmis au routeur pour calculer un trajet piéton (A→B ou multi-points) avec rallonge éventuelle. */
data class RequeteTrajet(
    val depart: PointGps,
    val arrivee: PointGps,
    val rallongeMetres: Int,
    val variante: Int,
    val cleOrs: String,
    val distanceDirecteMetres: Int?,
    val points: List<PointGps> = listOf(depart, arrivee),
    val fermerEnBoucle: Boolean = false,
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
    val modeSaisie: ModeSaisieTrajet = ModeSaisieTrajet.DEPART_DESTINATION,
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
    val pointsParcours: List<PointTrajet> = emptyList(),
    val fermerEnBoucle: Boolean = false,
    val texteAjoutPoint: String = "",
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
    val estModePointParPoint: Boolean
        get() = modeSaisie == ModeSaisieTrajet.POINT_PAR_POINT

    val limitePointsAtteinte: Boolean
        get() = pointsParcours.size >= RouteurBoucle.MAX_POINTS_ROUTAGE

    val peutAnnulerDernierPoint: Boolean
        get() = pointsParcours.isNotEmpty()

    val peutEffacerPoints: Boolean
        get() = pointsParcours.isNotEmpty()

    val pretPourCalcul: Boolean
        get() = if (estModePointParPoint) {
            pointsParcours.size >= 2
        } else {
            depart != null && destination != null
        }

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

    val aDesPointsSelectionnes: Boolean
        get() = if (estModePointParPoint) {
            pointsParcours.isNotEmpty()
        } else {
            depart != null || destination != null
        }

    val pointDepartCarte: PointGps?
        get() = if (estModePointParPoint) {
            pointsParcours.firstOrNull()?.point
        } else {
            depart?.point
        }

    val pointArriveeCarte: PointGps?
        get() = if (estModePointParPoint) {
            if (!fermerEnBoucle && pointsParcours.size >= 2) pointsParcours.last().point else null
        } else {
            destination?.point
        }

    /** Points intermédiaires affichés avec des pastilles numérotées (`1`, `2`, `3`…) sur la carte. */
    val pointsPassageCarte: List<PointGps>
        get() {
            if (!estModePointParPoint || pointsParcours.size < 2) return emptyList()
            return if (fermerEnBoucle) {
                pointsParcours.drop(1).map { it.point }
            } else if (pointsParcours.size >= 3) {
                pointsParcours.subList(1, pointsParcours.lastIndex).map { it.point }
            } else {
                emptyList()
            }
        }

    val pointReferenceCarte: PointGps?
        get() = if (estModePointParPoint) {
            pointsParcours.lastOrNull()?.point ?: positionGps ?: domicile ?: depart?.point
        } else {
            depart?.point ?: positionGps ?: domicile ?: destination?.point
        }

    val resumeTracePropositions: String
        get() = buildString {
            if (estModePointParPoint) {
                val nature = if (fermerEnBoucle) "Boucle" else "Parcours"
                append("$nature · ${pointsParcours.size} points")
            } else {
                val dep = depart?.libelle ?: "Départ"
                val dest = destination?.libelle ?: "Destination"
                append("$dep → $dest")
            }
            if (rallongeActive) {
                append(" · +${GeometrieGps.formaterDistance(rallongeMetres)}")
            }
        }
}
