package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.GeometrieGps
import fr.fractio.core.PointGps
import fr.fractio.gps.CarteBoucle
import fr.fractio.gps.RouteurBoucle

/**
 * Zone carte interactive de l'étape 1 : affiche le tracé A→B (ou les points Départ/Arrivée posés),
 * permet de toucher la carte pour placer le champ actif et propose l'autorisation GPS si besoin.
 */
@Composable
internal fun ZoneCarteTrajet(
    etat: EtatTrajetGps,
    afficherCarteSansGps: Boolean,
    onAfficherCarteSansGps: () -> Unit,
    onDemanderGps: () -> Unit,
    onAppuiCarte: (PointGps) -> Unit,
    modifier: Modifier = Modifier,
) {
    val montrerInviteGps = !etat.permissionGps &&
        etat.domicile == null &&
        !etat.aDesPointsSelectionnes &&
        !afficherCarteSansGps

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.large)) {
            if (montrerInviteGps) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        Icons.Default.Place,
                        contentDescription = null,
                        tint = Washi.mizuFonce,
                        modifier = Modifier.size(44.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Autorise la localisation pour pré-remplir ton départ",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Tu peux aussi rechercher une adresse ci-dessus ou ouvrir la carte directement.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Washi.sumiDoux,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onDemanderGps) { Text("Autoriser le GPS") }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onAfficherCarteSansGps) {
                        Text("Placer sur la carte")
                    }
                }
            } else {
                CarteBoucle(
                    parcours = etat.parcours,
                    position = etat.positionGps ?: etat.domicile,
                    pointDepart = etat.pointDepartCarte,
                    pointArrivee = etat.pointArriveeCarte,
                    pointsPassage = etat.pointsPassageCarte,
                    onAppuiCarte = onAppuiCarte,
                    modifier = Modifier.fillMaxSize(),
                )

                val conseilCarte = when {
                    etat.estModePointParPoint && etat.limitePointsAtteinte ->
                        "Limite de ${RouteurBoucle.MAX_POINTS_ROUTAGE} points atteinte"
                    etat.estModePointParPoint && etat.pointsParcours.isEmpty() ->
                        "Touche la carte pour poser le départ"
                    etat.estModePointParPoint ->
                        "Touche la carte pour ajouter le point ${etat.pointsParcours.size + 1}"
                    etat.champActif == ChampTrajet.DEPART ->
                        "Touche la carte pour placer le départ"
                    else ->
                        "Touche la carte pour placer la destination"
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Washi.papierClair.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                ) {
                    Text(
                        conseilCarte,
                        style = MaterialTheme.typography.labelMedium,
                        color = Washi.sumi,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                if (etat.calculTrajetEnCours) {
                    Box(
                        Modifier.fillMaxSize().background(Washi.papier.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = Washi.ume,
                                trackColor = Washi.sakuraPale,
                                strokeCap = StrokeCap.Round,
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                etat.messageChargementTrajet ?: "Calcul du trajet piéton…",
                                style = MaterialTheme.typography.titleSmall,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Panneau de synthèse du trajet et de pilotage de la rallonge (±500 m + Autre détour),
 * couvrant les 4 états : vide, chargement, erreur et succès.
 */
@Composable
internal fun PanneauResultatEtRallonge(
    etat: EtatTrajetGps,
    onAjusterRallonge: (Int) -> Unit,
    onAutreDetour: () -> Unit,
    onReessayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pas = GenerateurWaypoints.PAS_RALLONGE_TRAJET_METRES
    when {
        !etat.pretPourCalcul -> {
            Surface(
                modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(
                    when {
                        etat.estModePointParPoint && etat.pointsParcours.isEmpty() ->
                            "Touche la carte ou utilise un raccourci pour poser le point de départ, puis ajoute tes points suivants."
                        etat.estModePointParPoint ->
                            "Ajoute au moins un deuxième point sur la carte ou par recherche pour tracer le parcours."
                        etat.depart == null && etat.destination == null ->
                            "Choisis un départ et une destination par recherche ou sur la carte pour calculer ton trajet."
                        etat.depart == null ->
                            "Choisis un point de départ pour calculer le trajet piéton."
                        else ->
                            "Choisis une destination par recherche ou en touchant la carte pour tracer le trajet."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Washi.sumiDoux,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
        }

        etat.erreurTrajet != null -> {
            Surface(
                modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = Washi.sangoPale,
            ) {
                Column(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        etat.erreurTrajet,
                        style = MaterialTheme.typography.bodySmall,
                        color = Washi.sumi,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (etat.distanceDirecteMetres == 0 && etat.peutAugmenterRallonge) {
                            TextButton(onClick = { onAjusterRallonge(+pas) }) {
                                Text("Ajouter +500 m")
                            }
                        }
                        TextButton(onClick = onReessayer) {
                            Text("Réessayer")
                        }
                    }
                }
            }
        }

        etat.parcours != null -> {
            val distanceActuelle = etat.parcours.distanceTotaleMetres
            val distanceDirecte = etat.distanceDirecteMetres ?: distanceActuelle
            Surface(
                modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = Washi.matchaPale,
            ) {
                Column(
                    Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            val titreParcours = if (etat.estModePointParPoint && etat.fermerEnBoucle) {
                                "Boucle de ${GeometrieGps.formaterDistance(distanceActuelle)}"
                            } else {
                                "Trajet de ${GeometrieGps.formaterDistance(distanceActuelle)}"
                            }
                            Text(
                                titreParcours,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Washi.sumi,
                            )
                            val detailDirect = buildString {
                                if (etat.estModePointParPoint) {
                                    append("${etat.pointsParcours.size} points · ")
                                }
                                append("Direct : ${GeometrieGps.formaterDistance(distanceDirecte)}")
                                if (etat.rallongeActive) {
                                    append(" · +${GeometrieGps.formaterDistance(etat.rallongeMetres)} demandés")
                                }
                            }
                            Text(
                                detailDirect,
                                style = MaterialTheme.typography.bodySmall,
                                color = Washi.sumiDoux,
                            )
                        }
                        if (etat.rallongeActive) {
                            OutlinedButton(
                                enabled = !etat.calculTrajetEnCours,
                                onClick = onAutreDetour,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .semantics { contentDescription = "Calculer un autre détour" },
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Autre détour")
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            if (etat.rallongeActive) {
                                "Rallonge : +${GeometrieGps.formaterDistance(etat.rallongeMetres)}"
                            } else {
                                "Rallonger le trajet"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Washi.sumi,
                            modifier = Modifier.weight(1f),
                        )
                        BoutonPasRallonge(
                            libelle = "−500 m",
                            description = "Retirer 500 mètres au trajet",
                            actif = etat.peutReduireRallonge && !etat.calculTrajetEnCours,
                            onClick = { onAjusterRallonge(-pas) },
                        )
                        BoutonPasRallonge(
                            libelle = "+500 m",
                            description = "Ajouter 500 mètres au trajet",
                            actif = etat.peutAugmenterRallonge && !etat.calculTrajetEnCours,
                            onClick = { onAjusterRallonge(+pas) },
                        )
                    }
                }
            }
        }

        else -> {
            Surface(
                modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                IndicateurChargementDiscret(
                    texte = etat.messageChargementTrajet ?: "Calcul du trajet piéton…",
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun BoutonPasRallonge(
    libelle: String,
    description: String,
    actif: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = actif,
        shape = RoundedCornerShape(50),
        color = if (actif) Washi.papierClair else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (actif) MaterialTheme.colorScheme.outlineVariant else Color.Transparent,
        ),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = description },
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                libelle,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (actif) Washi.sumi else MaterialTheme.colorScheme.outline,
            )
        }
    }
}
