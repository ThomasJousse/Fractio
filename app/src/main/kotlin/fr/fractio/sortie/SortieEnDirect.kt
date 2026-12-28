package fr.fractio.sortie

import fr.fractio.core.EtapePlanifiee
import fr.fractio.core.EtatGuidage
import fr.fractio.core.Programme
import fr.fractio.sante.ResultatSyncSanteConnect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ce que le service de sortie montre à l'écran. Le service est la seule source :
 * l'écran ne fait que regarder.
 */
object SortieEnDirect {

    /** État discret de la synchronisation automatique vers Santé Connect sur l'écran de fin. */
    sealed interface EtatSyncFinSortie {
        data object NonApplicable : EtatSyncFinSortie
        data object EnCours : EtatSyncFinSortie
        data class Envoyee(val avecDistance: Boolean) : EtatSyncFinSortie
        data class Echec(val resultat: ResultatSyncSanteConnect?) : EtatSyncFinSortie
    }

    sealed interface Vue {
        data object Aucune : Vue

        data class Preparation(val nomSeance: String) : Vue

        data class EnCours(
            val nomSeance: String,
            val etat: Programme.Etat,
            val suivante: EtapePlanifiee?,
            val nombreEtapes: Int,
            val enAppel: Boolean,
            val guidage: EtatGuidage? = null,
        ) : Vue

        data class Finie(
            val nomSeance: String,
            val terminee: Boolean,
            val dureeSecondes: Int,
            val etapeAtteinte: String?,
            val distanceMetres: Int? = null,
            val sortieId: String? = null,
            val etatSanteConnect: EtatSyncFinSortie = EtatSyncFinSortie.NonApplicable,
            val dureePrevueSecondes: Int? = null,
        ) : Vue
    }

    private val _vue = MutableStateFlow<Vue>(Vue.Aucune)
    val vue: StateFlow<Vue> = _vue.asStateFlow()

    internal fun publier(vue: Vue) {
        _vue.value = vue
    }

    /** Met à jour l'état Santé Connect uniquement si l'écran de fin correspond encore à [sortieId]. */
    internal fun mettreAJourSanteConnect(sortieId: String, etat: EtatSyncFinSortie) {
        val courante = _vue.value
        if (courante is Vue.Finie && courante.sortieId == sortieId) {
            _vue.value = courante.copy(etatSanteConnect = etat)
        }
    }

    /** L'écran de fin a été vu : on revient à la liste. */
    fun acquitter() {
        if (_vue.value is Vue.Finie) _vue.value = Vue.Aucune
    }

    /** Une sortie validée exige au moins 1 seconde réellement courue (cohérent avec le Journal et Santé Connect). */
    internal fun peutValiderSortie(etat: Programme.Etat): Boolean = when (etat) {
        is Programme.Etat.CompteARebours -> false
        is Programme.Etat.EnCours -> etat.ecouleSeanceMs >= 1_000L
        is Programme.Etat.Terminee -> etat.dureeSecondes > 0
    }

    val active: Boolean get() = _vue.value.let { it is Vue.EnCours || it is Vue.Preparation }
}
