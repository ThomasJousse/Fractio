package fr.fractio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.fractio.gps.LieuOsm
import fr.fractio.gps.RouteurBoucle
import java.util.Locale

/**
 * Panneau de saisie du trajet GPS : sélecteur de mode (« Départ → Arrivée » / « Point par point »),
 * champs de recherche OSM, raccourcis Ma position / Domicile, actions point par point et
 * liste d'autocomplétion (4 états).
 */
@Composable
internal fun PanneauSaisieTrajet(
    etat: EtatTrajetGps,
    onChangerMode: (ModeSaisieTrajet) -> Unit,
    onSelectionnerChamp: (ChampTrajet) -> Unit,
    onModifierTexte: (ChampTrajet, String) -> Unit,
    onModifierTexteAjoutPoint: (String) -> Unit,
    onEffacerTexteAjoutPoint: () -> Unit,
    onEffacerChamp: (ChampTrajet) -> Unit,
    onInverser: () -> Unit,
    onMaPosition: () -> Unit,
    onDomicile: () -> Unit,
    onAnnulerDernierPoint: () -> Unit,
    onEffacerPoints: () -> Unit,
    onBasculerFermerEnBoucle: () -> Unit,
    onSelectionnerLieu: (LieuOsm) -> Unit,
    onRelancerRecherche: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SelecteurModeSaisieTrajet(
            modeActif = etat.modeSaisie,
            onChoisir = onChangerMode,
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            if (etat.estModePointParPoint) {
                ContenuSaisiePointParPoint(
                    etat = etat,
                    onModifierTexteAjoutPoint = onModifierTexteAjoutPoint,
                    onEffacerTexteAjoutPoint = onEffacerTexteAjoutPoint,
                    onRelancerRecherche = onRelancerRecherche,
                    onMaPosition = onMaPosition,
                    onDomicile = onDomicile,
                    onAnnulerDernierPoint = onAnnulerDernierPoint,
                    onEffacerPoints = onEffacerPoints,
                    onBasculerFermerEnBoucle = onBasculerFermerEnBoucle,
                )
            } else {
                ContenuSaisieDepartDestination(
                    etat = etat,
                    onSelectionnerChamp = onSelectionnerChamp,
                    onModifierTexte = onModifierTexte,
                    onEffacerChamp = onEffacerChamp,
                    onInverser = onInverser,
                    onMaPosition = onMaPosition,
                    onDomicile = onDomicile,
                    onRelancerRecherche = onRelancerRecherche,
                )
            }
        }

        if (etat.etatRecherche !is EtatRechercheAdresse.Inactive) {
            PanneauResultatsRecherche(
                etatRecherche = etat.etatRecherche,
                cibleRecherche = if (etat.estModePointParPoint) {
                    "ajouter un point"
                } else {
                    etat.champActif.libelle.lowercase(Locale.FRANCE)
                },
                onSelectionner = onSelectionnerLieu,
                onReessayer = onRelancerRecherche,
            )
        }
    }
}

@Composable
private fun SelecteurModeSaisieTrajet(
    modeActif: ModeSaisieTrajet,
    onChoisir: (ModeSaisieTrajet) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (mode in ModeSaisieTrajet.entries) {
                val estSelectionne = mode == modeActif
                Surface(
                    onClick = { onChoisir(mode) },
                    shape = RoundedCornerShape(50),
                    color = if (estSelectionne) Washi.sumi else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics { selected = estSelectionne },
                ) {
                    Box(
                        Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            mode.libelle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (estSelectionne) FontWeight.Bold else FontWeight.Medium,
                            color = if (estSelectionne) Washi.papier else Washi.sumi,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContenuSaisieDepartDestination(
    etat: EtatTrajetGps,
    onSelectionnerChamp: (ChampTrajet) -> Unit,
    onModifierTexte: (ChampTrajet, String) -> Unit,
    onEffacerChamp: (ChampTrajet) -> Unit,
    onInverser: () -> Unit,
    onMaPosition: () -> Unit,
    onDomicile: () -> Unit,
    onRelancerRecherche: () -> Unit,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContenuSaisiePointParPoint(
    etat: EtatTrajetGps,
    onModifierTexteAjoutPoint: (String) -> Unit,
    onEffacerTexteAjoutPoint: () -> Unit,
    onRelancerRecherche: () -> Unit,
    onMaPosition: () -> Unit,
    onDomicile: () -> Unit,
    onAnnulerDernierPoint: () -> Unit,
    onEffacerPoints: () -> Unit,
    onBasculerFermerEnBoucle: () -> Unit,
) {
    val nbPoints = etat.pointsParcours.size
    val maxPoints = RouteurBoucle.MAX_POINTS_ROUTAGE
    val compteurTexte = when {
        etat.limitePointsAtteinte -> "Limite atteinte : $nbPoints / $maxPoints points"
        nbPoints == 0 -> "Aucun point posé (max $maxPoints)"
        nbPoints == 1 -> "1 point posé (max $maxPoints)"
        else -> "$nbPoints points posés (max $maxPoints)"
    }

    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            compteurTexte,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (etat.limitePointsAtteinte) Washi.sangoFonce else Washi.sumi,
        )

        OutlinedTextField(
            value = etat.texteAjoutPoint,
            onValueChange = onModifierTexteAjoutPoint,
            enabled = !etat.limitePointsAtteinte,
            singleLine = true,
            label = { Text("Ajouter un point") },
            placeholder = {
                Text(
                    "Chercher une adresse ou toucher la carte…",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Default.Place,
                    contentDescription = null,
                    tint = Washi.mizuFonce,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = if (etat.texteAjoutPoint.isNotEmpty()) {
                {
                    IconButton(
                        onClick = onEffacerTexteAjoutPoint,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Effacer la recherche de point",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onRelancerRecherche() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Washi.mizuFonce,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PuceRaccourci(
                libelle = if (etat.rechercheGpsEnCours) "GPS…" else "Ma position",
                description = "Ajouter ma position GPS au parcours",
                icone = Icons.Default.LocationOn,
                fond = Washi.mizuPale,
                encre = Washi.mizuFonce,
                actif = !etat.rechercheGpsEnCours && !etat.limitePointsAtteinte,
                enChargement = etat.rechercheGpsEnCours,
                onClick = onMaPosition,
            )
            if (etat.domicile != null) {
                PuceRaccourci(
                    libelle = "Domicile",
                    description = "Ajouter le domicile au parcours",
                    icone = Icons.Default.Home,
                    fond = Washi.matchaPale,
                    encre = Washi.matchaFonce,
                    actif = !etat.limitePointsAtteinte,
                    enChargement = false,
                    onClick = onDomicile,
                )
            }
            FilterChip(
                selected = etat.fermerEnBoucle,
                onClick = onBasculerFermerEnBoucle,
                label = {
                    Text(
                        "Fermer en boucle",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (etat.fermerEnBoucle) FontWeight.Bold else FontWeight.Medium,
                    )
                },
                leadingIcon = {
                    Icon(
                        if (etat.fermerEnBoucle) Icons.Default.Check else Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Washi.matchaPale,
                    selectedLabelColor = Washi.sumi,
                    selectedLeadingIconColor = Washi.matchaFonce,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics {
                        contentDescription = if (etat.fermerEnBoucle) {
                            "Désactiver la fermeture en boucle"
                        } else {
                            "Fermer le parcours en boucle"
                        }
                    },
            )
            PuceActionPoint(
                libelle = "Annuler le dernier",
                description = "Annuler le dernier point posé",
                icone = Icons.AutoMirrored.Filled.ArrowBack,
                actif = etat.peutAnnulerDernierPoint,
                onClick = onAnnulerDernierPoint,
            )
            PuceActionPoint(
                libelle = "Effacer",
                description = "Effacer tous les points du parcours",
                icone = Icons.Default.Delete,
                actif = etat.peutEffacerPoints,
                onClick = onEffacerPoints,
            )
        }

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

@Composable
private fun PuceActionPoint(
    libelle: String,
    description: String,
    icone: ImageVector,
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
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                icone,
                contentDescription = null,
                tint = if (actif) Washi.sumi else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(16.dp),
            )
            Text(
                libelle,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (actif) Washi.sumi else MaterialTheme.colorScheme.outline,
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
    cibleRecherche: String,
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
                        "Recherche d'adresses pour $cibleRecherche…",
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
