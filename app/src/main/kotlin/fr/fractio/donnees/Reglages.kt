package fr.fractio.donnees

import android.content.Context
import androidx.core.content.edit
import fr.fractio.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Réglages de l'appli, et sortie en cours (pour reprendre si Android relance le service). */
class Reglages(context: Context) {
    private val prefs = context.getSharedPreferences("reglages", Context.MODE_PRIVATE)

    private val _volume = MutableStateFlow(prefs.getFloat(CLE_VOLUME, 1f))
    /** Volume des annonces et des sons, de 0,2 à 1. */
    val volume: StateFlow<Float> = _volume

    fun changerVolume(v: Float) {
        val borne = v.coerceIn(VOLUME_MIN, 1f)
        _volume.value = borne
        prefs.edit { putFloat(CLE_VOLUME, borne) }
    }

    /** Jeton GitHub (lecture seule) pour lire les Releases du dépôt privé. */
    var jetonGithub: String
        get() = prefs.getString(CLE_JETON, null)?.takeIf { it.isNotBlank() } ?: BuildConfig.JETON_GITHUB
        set(v) = prefs.edit { putString(CLE_JETON, v.trim()) }

    val jetonSaisi: String get() = prefs.getString(CLE_JETON, "") ?: ""

    var batterieProposee: Boolean
        get() = prefs.getBoolean(CLE_BATTERIE, false)
        set(v) = prefs.edit { putBoolean(CLE_BATTERIE, v) }

    /** Sortie en cours, sérialisée par le service ; null s'il n'y en a pas. */
    var sortieEnCours: String?
        get() = prefs.getString(CLE_SORTIE, null)
        set(v) = prefs.edit(commit = true) { if (v == null) remove(CLE_SORTIE) else putString(CLE_SORTIE, v) }

    companion object {
        const val VOLUME_MIN = 0.2f
        private const val CLE_VOLUME = "volume_annonces"
        private const val CLE_JETON = "jeton_github"
        private const val CLE_BATTERIE = "batterie_proposee"
        private const val CLE_SORTIE = "sortie_en_cours"
    }
}
