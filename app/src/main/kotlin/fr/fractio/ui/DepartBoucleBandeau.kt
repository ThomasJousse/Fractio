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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.fractio.core.GeometrieGps
import fr.fractio.core.PointGps
import fr.fractio.gps.CarteBoucle

/** Zone carte de l'écran de départ : demande GPS, carte interactive, points de passage, badge favori/domicile et chargement. */
@Composable
internal fun ZoneCarteDepart(
    etat: EtatDepartBoucle,
    onDemanderGps: () -> Unit,
    onOuvrirFavoris: () -> Unit,
    onAppuiCarte: (PointGps) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.large)) {
            if (!etat.permissionGps && etat.domicile == null && etat.parcours == null) {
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
                        "Autorise la localisation pour tracer une boucle depuis ta porte",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "La position reste uniquement sur ton téléphone. Tu peux aussi lancer sans GPS.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Washi.sumiDoux,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onDemanderGps) { Text("Autoriser le GPS") }
                    if (etat.bouclesFavorites.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onOuvrirFavoris) {
                            Text("Utiliser une boucle hors-ligne")
                        }
                    }
                }
            } else {
                CarteBoucle(
                    parcours = etat.parcours,
                    position = etat.depart,
                    pointDepart = etat.depart,
                    pointsPassage = etat.pointsPassage,
                    onAppuiCarte = onAppuiCarte,
                    modifier = Modifier.fillMaxSize(),
                )
                val active = etat.boucleFavoriteActive
                if (active != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Washi.sakuraPale.copy(alpha = 0.94f),
                        modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                    ) {
                        Text(
                            "Hors-ligne : ${active.nom}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Washi.ume,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                } else if (etat.utiliseDomicile) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Washi.papierClair.copy(alpha = 0.92f),
                        modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                    ) {
                        Text(
                            "Départ : Domicile",
                            style = MaterialTheme.typography.labelMedium,
                            color = Washi.sumi,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                val conseilPassages = when {
                    etat.limitePointsPassageAtteinte ->
                        "Limite de ${EtatDepartBoucle.MAX_POINTS_PASSAGE} passages atteinte"
                    etat.pointsPassage.isEmpty() ->
                        "Touche la carte pour ajouter un passage"
                    else -> {
                        val nb = etat.pointsPassage.size
                        "$nb ${if (nb == 1) "passage" else "passages"} · touche pour ajouter"
                    }
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Washi.papierClair.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                ) {
                    Text(
                        conseilPassages,
                        style = MaterialTheme.typography.labelMedium,
                        color = Washi.sumi,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                etat.chargement?.let { msg ->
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
                            Text(msg, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

/** Bandeau résumant la boucle prête à démarrer, ou l'erreur avec repli vers les boucles hors-ligne. */
@Composable
internal fun BandeauResultatBoucle(
    etat: EtatDepartBoucle,
    onAutreBoucle: () -> Unit,
    onEnregistrerBoucle: () -> Unit,
    onOuvrirFavoris: () -> Unit,
) {
    val parcours = etat.parcours
    if (parcours != null) {
        val estFavorite = etat.boucleFavoriteActive != null
        Surface(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = Washi.matchaPale,
        ) {
            Row(
                Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Boucle de ${GeometrieGps.formaterDistance(parcours.distanceTotaleMetres)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        when {
                            estFavorite ->
                                "Enregistrée hors-ligne · ${parcours.instructions.size} repères"
                            etat.pointsPassage.isNotEmpty() -> {
                                val nb = etat.pointsPassage.size
                                "$nb ${if (nb == 1) "passage" else "passages"} · ${parcours.instructions.size} repères · guidage vocal"
                            }
                            else ->
                                "${parcours.instructions.size} repères · guidage vocal avec noms de rues"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Washi.sumiDoux,
                    )
                }
                IconButton(
                    enabled = etat.chargement == null && !estFavorite,
                    onClick = onEnregistrerBoucle,
                ) {
                    Icon(
                        imageVector = if (estFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (estFavorite) "Boucle déjà enregistrée" else "Enregistrer cette boucle",
                        tint = if (estFavorite) Washi.ume else Washi.sumi,
                    )
                }
                OutlinedButton(
                    enabled = etat.chargement == null,
                    onClick = onAutreBoucle,
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Autre")
                }
            }
        }
    } else {
        etat.erreur?.let { msg ->
            Surface(
                Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = Washi.sangoPale,
            ) {
                Column(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = Washi.sumi,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        if (etat.bouclesFavorites.isNotEmpty()) {
                            TextButton(onClick = onOuvrirFavoris) { Text("Boucles hors-ligne") }
                        }
                        TextButton(onClick = onAutreBoucle) { Text("Réessayer") }
                    }
                }
            }
        }
    }
}
