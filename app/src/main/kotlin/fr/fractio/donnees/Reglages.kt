package fr.fractio.donnees

import android.content.Context
import androidx.core.content.edit
import fr.fractio.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Préférence d'apparence de l'application. */
enum class ModeTheme(val libelle: String) {
    SYSTEME("Système"),
    CLAIR("Clair"),
    SOMBRE("Sombre"),
}

/** Réglages de l'appli, et sortie en cours (pour reprendre si Android relance le service). */
class Reglages(context: Context) {
    private val prefs = context.getSharedPreferences("reglages", Context.MODE_PRIVATE)

    private val _modeTheme = MutableStateFlow(
        prefs.getString(CLE_THEME, null)?.let { nom -> ModeTheme.entries.firstOrNull { it.name == nom } }
            ?: ModeTheme.SYSTEME,
    )
    /** Thème choisi par l'utilisateur (Système, Clair ou Sombre). */
    val modeTheme: StateFlow<ModeTheme> = _modeTheme

    fun changerModeTheme(mode: ModeTheme) {
        _modeTheme.value = mode
        prefs.edit { putString(CLE_THEME, mode.name) }
    }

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

    private val _seancesCochees = MutableStateFlow(prefs.getStringSet(CLE_PROG_COCHEES, emptySet()).orEmpty().toSet())
    /** Séances de programme cochées manuellement. */
    val seancesCochees: StateFlow<Set<String>> = _seancesCochees

    private val _seancesDecochees = MutableStateFlow(prefs.getStringSet(CLE_PROG_DECOCHEES, emptySet()).orEmpty().toSet())
    /** Séances de programme présentes au journal mais décochées manuellement. */
    val seancesDecochees: StateFlow<Set<String>> = _seancesDecochees

    fun basculerSeanceProgramme(seanceId: String, faiteParJournal: Boolean) {
        val cochees = _seancesCochees.value.toMutableSet()
        val decochees = _seancesDecochees.value.toMutableSet()
        val actuellementFaite = (seanceId in cochees) || (faiteParJournal && seanceId !in decochees)
        if (actuellementFaite) {
            cochees.remove(seanceId)
            if (faiteParJournal) decochees.add(seanceId)
        } else {
            decochees.remove(seanceId)
            if (!faiteParJournal) cochees.add(seanceId)
        }
        _seancesCochees.value = cochees.toSet()
        _seancesDecochees.value = decochees.toSet()
        prefs.edit {
            putStringSet(CLE_PROG_COCHEES, cochees)
            putStringSet(CLE_PROG_DECOCHEES, decochees)
        }
    }

    /** Si l'utilisateur refait une séance qu'il avait décochée, elle repasse automatiquement en faite. */
    fun reinitialiserDecoche(seanceId: String) {
        if (seanceId !in _seancesDecochees.value) return
        val decochees = _seancesDecochees.value - seanceId
        _seancesDecochees.value = decochees
        prefs.edit { putStringSet(CLE_PROG_DECOCHEES, decochees) }
    }

    /** Enregistre les coches/décoches fusionnées après un import de sauvegarde. */
    fun appliquerProgressionProgramme(cochees: Set<String>, decochees: Set<String>) {
        _seancesCochees.value = cochees.toSet()
        _seancesDecochees.value = decochees.toSet()
        prefs.edit {
            putStringSet(CLE_PROG_COCHEES, cochees)
            putStringSet(CLE_PROG_DECOCHEES, decochees)
        }
    }

    companion object {
        const val VOLUME_MIN = 0.2f
        private const val CLE_THEME = "mode_theme"
        private const val CLE_VOLUME = "volume_annonces"
        private const val CLE_JETON = "jeton_github"
        private const val CLE_BATTERIE = "batterie_proposee"
        private const val CLE_SORTIE = "sortie_en_cours"
        private const val CLE_PROG_COCHEES = "programme_seances_cochees"
        private const val CLE_PROG_DECOCHEES = "programme_seances_decochees"
    }
}
