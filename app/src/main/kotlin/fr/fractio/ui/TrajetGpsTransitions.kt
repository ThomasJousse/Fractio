package fr.fractio.ui

import fr.fractio.core.GenerateurSeancesPourTrace
import fr.fractio.core.OptionsDosageTrace
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.ProfilVitesses
import fr.fractio.core.PropositionSeanceTrace

/** Paramètres extraits de l'état pour lancer le calcul d'itinéraire piéton. */
internal data class CibleCalculTrajet(
    val points: List<PointGps>,
    val fermerEnBoucle: Boolean,
)

internal fun EtatTrajetGps.reinitialiserParcours(): EtatTrajetGps = copy(
    etape = EtapeTrajetGps.TRACE,
    etatRecherche = EtatRechercheAdresse.Inactive,
    parcours = null,
    propositions = emptyList(),
    distanceDirecteMetres = null,
    rallongeMetres = 0,
    varianteDetour = 0,
    calculTrajetEnCours = false,
    messageChargementTrajet = null,
    erreurTrajet = null,
)

internal fun EtatTrajetGps.appliquerChangementMode(mode: ModeSaisieTrajet): EtatTrajetGps {
    val base = reinitialiserParcours().copy(modeSaisie = mode, erreurGps = null)
    return when (mode) {
        ModeSaisieTrajet.POINT_PAR_POINT -> {
            val pointsInitiaux = when {
                pointsParcours.size >= 2 -> pointsParcours
                depart != null -> listOf(depart)
                else -> pointsParcours
            }
            base.copy(pointsParcours = pointsInitiaux, texteAjoutPoint = "")
        }
        ModeSaisieTrajet.DEPART_DESTINATION -> {
            val departConserve = depart ?: pointsParcours.firstOrNull()
            val texteDepartConserve = when {
                depart != null -> texteDepart
                departConserve != null -> departConserve.libelle
                else -> texteDepart
            }
            val champConserve = if (departConserve != null && destination == null) {
                ChampTrajet.DESTINATION
            } else {
                champActif
            }
            base.copy(
                depart = departConserve,
                texteDepart = texteDepartConserve,
                champActif = champConserve,
            )
        }
    }
}

internal fun EtatTrajetGps.appliquerPointChamp(champ: ChampTrajet, point: PointTrajet): EtatTrajetGps {
    val nouveauDepart = if (champ == ChampTrajet.DEPART) point else depart
    val nouvelleDestination = if (champ == ChampTrajet.DESTINATION) point else destination
    val prochainChamp = when {
        champ == ChampTrajet.DEPART && nouvelleDestination == null -> ChampTrajet.DESTINATION
        champ == ChampTrajet.DESTINATION && nouveauDepart == null -> ChampTrajet.DEPART
        else -> champ
    }
    return copy(
        depart = nouveauDepart,
        destination = nouvelleDestination,
        texteDepart = if (champ == ChampTrajet.DEPART) point.libelle else texteDepart,
        texteDestination = if (champ == ChampTrajet.DESTINATION) point.libelle else texteDestination,
        champActif = prochainChamp,
        etatRecherche = EtatRechercheAdresse.Inactive,
        erreurGps = null,
        distanceDirecteMetres = null,
        rallongeMetres = 0,
        varianteDetour = 0,
        erreurTrajet = null,
    )
}

internal fun EtatTrajetGps.appliquerInversion(): EtatTrajetGps {
    val nouveauDepart = destination
    val nouvelleDestination = depart
    val nouveauChamp = when {
        nouveauDepart == null -> ChampTrajet.DEPART
        nouvelleDestination == null -> ChampTrajet.DESTINATION
        else -> champActif
    }
    return reinitialiserParcours().copy(
        depart = nouveauDepart,
        destination = nouvelleDestination,
        texteDepart = texteDestination,
        texteDestination = texteDepart,
        champActif = nouveauChamp,
    )
}

internal fun EtatTrajetGps.extraireCibleCalcul(): CibleCalculTrajet? = if (estModePointParPoint) {
    if (pointsParcours.size < 2) {
        null
    } else {
        CibleCalculTrajet(points = pointsParcours.map { it.point }, fermerEnBoucle = fermerEnBoucle)
    }
} else {
    val dep = depart?.point ?: return null
    val dest = destination?.point ?: return null
    CibleCalculTrajet(points = listOf(dep, dest), fermerEnBoucle = false)
}

internal fun genererPropositionsSiPret(
    parcours: ParcoursBoucle?,
    profil: ProfilVitesses,
    options: OptionsDosageTrace,
): List<PropositionSeanceTrace> {
    val distance = parcours?.distanceTotaleMetres ?: return emptyList()
    return GenerateurSeancesPourTrace.generer(
        distanceMetres = distance,
        profilVitesses = profil,
        options = options,
    )
}
