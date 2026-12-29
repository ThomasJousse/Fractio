package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.fractio.gps.LieuOsm
import java.util.Locale

/**
 * Panneau de saisie Départ / Destination : champs de recherche OSM, bouton d'inversion
 * Départ ↔ Destination, raccourcis Ma position / Domicile et liste d'autocomplétion (4 états).
 */
@Composable
internal fun PanneauSaisieTrajet(
    etat: EtatTrajetGps,
    onSelectionnerChamp: (ChampTrajet) -> Unit,
    onModifierTexte: (ChampTrajet, String) -> Unit,
    onEffacerChamp: (ChampTrajet) -> Unit,
    onInverser: () -> Unit,
    onMaPosition: () -> Unit,
    onDomicile: () -> Unit,
    onSelectionnerLieu: (LieuOsm) -> Unit,
    onRelancerRecherche: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChampPointTrajet(
                            champ = ChampTrajet.DEPART,
                            valeur = etat.texteDepart,
                            placeholder = "Adresse, parc, lieu ou carte…",
                            couleurPastille = Washi.matchaFonce,
                            actif = etat.champActif == ChampTrajet.DEPART,
                            onActiver = { onSelectionnerChamp(ChampTrajet.DEPART) },
                            onChange = { onModifierTexte(ChampTrajet.DEPART, it) },
                            onEffacer = { onEffacerChamp(ChampTrajet.DEPART) },
                            onRechercher = onRelancerRecherche,
                        )
                        ChampPointTrajet(
                            champ = ChampTrajet.DESTINATION,
                            valeur = etat.texteDestination,
                            placeholder = "Où veux-tu aller ?",
                            couleurPastille = Washi.sangoFonce,
                            actif = etat.champActif == ChampTrajet.DESTINATION,
                            onActiver = { onSelectionnerChamp(ChampTrajet.DESTINATION) },
                            onChange = { onModifierTexte(ChampTrajet.DESTINATION, it) },
                            onEffacer = { onEffacerChamp(ChampTrajet.DESTINATION) },
                            onRechercher = onRelancerRecherche,
                        )
                    }
                    IconButton(
                        onClick = onInverser,
                        enabled = etat.peutInverser,
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = "Inverser départ et destination" },
                    ) {
                        Text(
                            "⇅",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (etat.peutInverser) Washi.sumi else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                }

                LigneRaccourcisTrajet(
                    champActif = etat.champActif,
                    rechercheGpsEnCours = etat.rechercheGpsEnCours,
                    domicileDisponible = etat.domicile != null,
                    onMaPosition = onMaPosition,
                    onDomicile = onDomicile,
                )

                etat.erreurGps?.let { msg ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = Washi.sangoFonce,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }

        if (etat.etatRecherche !is EtatRechercheAdresse.Inactive) {
            PanneauResultatsRecherche(
                etatRecherche = etat.etatRecherche,
                champActif = etat.champActif,
                onSelectionner = onSelectionnerLieu,
                onReessayer = onRelancerRecherche,
            )
        }
    }
}

@Composable
private fun ChampPointTrajet(
    champ: ChampTrajet,
    valeur: String,
    placeholder: String,
    couleurPastille: Color,
    actif: Boolean,
    onActiver: () -> Unit,
    onChange: (String) -> Unit,
    onEffacer: () -> Unit,
    onRechercher: () -> Unit,
) {
    val descriptionEffacer = if (champ == ChampTrajet.DEPART) {
        "Effacer le départ"
    } else {
        "Effacer la destination"
    }
    OutlinedTextField(
        value = valeur,
        onValueChange = onChange,
        singleLine = true,
        label = { Text(champ.libelle) },
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = {
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(couleurPastille),
            )
        },
        trailingIcon = if (valeur.isNotEmpty()) {
            {
                IconButton(
                    onClick = onEffacer,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = descriptionEffacer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onRechercher() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = couleurPastille,
            unfocusedBorderColor = if (actif) couleurPastille.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) onActiver() },
    )
}

@Composable
private fun LigneRaccourcisTrajet(
    champActif: ChampTrajet,
    rechercheGpsEnCours: Boolean,
    domicileDisponible: Boolean,
    onMaPosition: () -> Unit,
    onDomicile: () -> Unit,
) {
    val cible = if (champActif == ChampTrajet.DEPART) "le départ" else "la destination"
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PuceRaccourci(
            libelle = if (rechercheGpsEnCours) "GPS…" else "Ma position",
            description = "Utiliser ma position GPS pour $cible",
            icone = Icons.Default.LocationOn,
            fond = Washi.mizuPale,
            encre = Washi.mizuFonce,
            actif = !rechercheGpsEnCours,
            enChargement = rechercheGpsEnCours,
            onClick = onMaPosition,
        )
        if (domicileDisponible) {
            PuceRaccourci(
                libelle = "Domicile",
                description = "Utiliser le domicile pour $cible",
                icone = Icons.Default.Home,
                fond = Washi.matchaPale,
                encre = Washi.matchaFonce,
                actif = true,
                enChargement = false,
                onClick = onDomicile,
            )
        }
    }
}

@Composable
private fun PuceRaccourci(
    libelle: String,
    description: String,
    icone: ImageVector,
    fond: Color,
    encre: Color,
    actif: Boolean,
    enChargement: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = actif,
        shape = RoundedCornerShape(50),
        color = fond,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = description },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (enChargement) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = encre,
                    strokeCap = StrokeCap.Round,
                )
            } else {
                Icon(icone, contentDescription = null, tint = encre, modifier = Modifier.size(18.dp))
            }
            Text(
                libelle,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Washi.sumi,
            )
        }
    }
}

@Composable
private fun PanneauResultatsRecherche(
    etatRecherche: EtatRechercheAdresse,
    champActif: ChampTrajet,
    onSelectionner: (LieuOsm) -> Unit,
    onReessayer: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        when (etatRecherche) {
            EtatRechercheAdresse.Inactive -> Unit
            EtatRechercheAdresse.Chargement -> {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Washi.ume,
                        trackColor = Washi.sakuraPale,
                        strokeCap = StrokeCap.Round,
                    )
                    Text(
                        "Recherche d'adresses pour ${champActif.libelle.lowercase(Locale.FRANCE)}…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Washi.sumiDoux,
                    )
                }
            }
            EtatRechercheAdresse.Vide -> {
                Text(
                    "Aucune adresse trouvée. Essaie un autre nom de rue ou touche directement la carte.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Washi.sumiDoux,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
            is EtatRechercheAdresse.Erreur -> {
                Row(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        etatRecherche.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Washi.sumi,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onReessayer) {
                        Text("Réessayer")
                    }
                }
            }
            is EtatRechercheAdresse.Resultats -> {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    etatRecherche.lieux.forEachIndexed { idx, lieu ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onSelectionner(lieu) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.Place,
                                contentDescription = null,
                                tint = Washi.mizuFonce,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    lieu.libelle,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (lieu.detail.isNotBlank()) {
                                    Text(
                                        lieu.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Washi.sumiDoux,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        if (idx < etatRecherche.lieux.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}
