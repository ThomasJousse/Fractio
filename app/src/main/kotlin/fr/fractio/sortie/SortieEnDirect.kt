package fr.fractio.sortie

import fr.fractio.core.EtapePlanifiee
import fr.fractio.core.EtatGuidage
import fr.fractio.core.Programme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ce que le service de sortie montre à l'écran. Le service est la seule source :
 * l'écran ne fait que regarder.
 */
object SortieEnDirect {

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
        ) : Vue
    }

    private val _vue = MutableStateFlow<Vue>(Vue.Aucune)
    val vue: StateFlow<Vue> = _vue.asStateFlow()

    internal fun publier(vue: Vue) {
        _vue.value = vue
    }

    /** L'écran de fin a été vu : on revient à la liste. */
    fun acquitter() {
        if (_vue.value is Vue.Finie) _vue.value = Vue.Aucune
    }

    val active: Boolean get() = _vue.value.let { it is Vue.EnCours || it is Vue.Preparation }
}
