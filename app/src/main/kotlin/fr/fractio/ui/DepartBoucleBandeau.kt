package fr.fractio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.fractio.core.GeometrieGps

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
                        if (estFavorite) {
                            "Enregistrée hors-ligne · ${parcours.instructions.size} repères"
                        } else {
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
