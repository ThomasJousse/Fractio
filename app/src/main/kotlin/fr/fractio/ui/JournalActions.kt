package fr.fractio.ui

import android.util.Log
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import fr.fractio.core.BouclesFavorites
import fr.fractio.core.Sortie
import fr.fractio.donnees.Depot
import fr.fractio.sante.ResultatSyncSanteConnect
import fr.fractio.sante.SyncSanteConnect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG_JOURNAL = "FractioJournal"

internal suspend fun envoyerSortieSanteConnect(
    syncSanteConnect: SyncSanteConnect,
    sortie: Sortie,
): EtatRetourSanteConnect = try {
    val resultat = withContext(Dispatchers.IO) {
        syncSanteConnect.envoyerSortie(sortie)
    }
    val ok = resultat is ResultatSyncSanteConnect.Envoye
    val texte = messageResultatSanteConnect(
        resultat = resultat,
        avaitDistance = (sortie.distanceMetres ?: 0) > 0,
    )
    EtatRetourSanteConnect(ok = ok, message = texte)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w(TAG_JOURNAL, "Échec de l'envoi vers Santé Connect (${e::class.simpleName})")
    EtatRetourSanteConnect(
        ok = false,
        message = "Impossible d'envoyer la sortie vers Santé Connect.",
    )
}

@Composable
internal fun DialoguesJournal(
    depot: Depot,
    scope: CoroutineScope,
    snackbar: SnackbarHostState,
    aEnregistrerBoucle: Sortie?,
    onFermerEnregistrerBoucle: () -> Unit,
    aModifierRessenti: Sortie?,
    onFermerModifierRessenti: () -> Unit,
    aSupprimer: Sortie?,
    onFermerSupprimer: () -> Unit,
) {
    aEnregistrerBoucle?.let { s ->
        val parcours = BouclesFavorites.parcoursDepuisSortie(s)
        if (parcours != null) {
            DialogueEnregistrerBoucle(
                nomInitial = BouclesFavorites.nomParDefaut(parcours, s.nomSeance),
                distanceMetres = parcours.distanceTotaleMetres,
                onConfirmer = { nom ->
                    val favorite = BouclesFavorites.depuisSortie(s, nom = nom, creeLeEpochMs = System.currentTimeMillis())
                    onFermerEnregistrerBoucle()
                    if (favorite != null) {
                        scope.launch {
                            try {
                                depot.enregistrerBoucleFavorite(favorite)
                                snackbar.showSnackbar("Boucle enregistrée hors-ligne.")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w(TAG_JOURNAL, "Échec de l'enregistrement de la boucle favorite", e)
                                snackbar.showSnackbar("Impossible d'enregistrer cette boucle.")
                            }
                        }
                    }
                },
                onFermer = onFermerEnregistrerBoucle,
            )
        } else {
            onFermerEnregistrerBoucle()
        }
    }

    aModifierRessenti?.let { s ->
        DialogueRessenti(
            sortie = s,
            onConfirmer = { ressenti, note ->
                onFermerModifierRessenti()
                scope.launch {
                    try {
                        depot.mettreAJourRessenti(s.id, ressenti, note)
                        snackbar.showSnackbar("Ressenti enregistré.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG_JOURNAL, "Échec de la mise à jour du ressenti", e)
                        snackbar.showSnackbar("Impossible d'enregistrer le ressenti.")
                    }
                }
            },
            onFermer = onFermerModifierRessenti,
        )
    }

    aSupprimer?.let { s ->
        AlertDialog(
            onDismissRequest = onFermerSupprimer,
            title = { Text("Supprimer cette sortie ?") },
            text = { Text("${s.nomSeance}, ${dateSortie(s.debutEpochMs)}") },
            confirmButton = {
                TextButton(onClick = {
                    onFermerSupprimer()
                    scope.launch {
                        try {
                            depot.supprimerSortie(s.id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG_JOURNAL, "Échec de la suppression de la sortie", e)
                            snackbar.showSnackbar("Impossible de supprimer cette sortie.")
                        }
                    }
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = onFermerSupprimer) { Text("Annuler") } },
        )
    }
}
