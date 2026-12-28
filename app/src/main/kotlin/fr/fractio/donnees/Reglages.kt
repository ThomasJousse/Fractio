package fr.fractio.donnees

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import fr.fractio.BuildConfig
import fr.fractio.core.Allure
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.ProfilVitesses
import fr.fractio.core.Sauvegarde
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Préférence d'apparence de l'application. */
enum class ModeTheme(val libelle: String) {
    SYSTEME("Système"),
    CLAIR("Clair"),
    SOMBRE("Sombre"),
}

/** Réglages de l'appli, et sortie en cours (pour reprendre si Android relance le service). */
class Reglages internal constructor(
    context: Context,
    private val chiffreur: ChiffreurSecrets,
) {
    constructor(context: Context) : this(context, ChiffreurKeystore())

    private val prefs = context.getSharedPreferences("reglages", Context.MODE_PRIVATE)

    init {
        // Ancien jeton GitHub inutile depuis le passage en dépôt public : nettoyage automatique.
        if (prefs.contains(CLE_JETON)) prefs.edit { remove(CLE_JETON) }
        migrerSecretSiNecessaire(CLE_ORS)
    }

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

    var batterieProposee: Boolean
        get() = prefs.getBoolean(CLE_BATTERIE, false)
        set(v) = prefs.edit { putBoolean(CLE_BATTERIE, v) }

    /** Sortie en cours, sérialisée par le service ; null s'il n'y en a pas. */
    var sortieEnCours: String?
        get() = prefs.getString(CLE_SORTIE, null)
        set(v) = prefs.edit(commit = true) { if (v == null) remove(CLE_SORTIE) else putString(CLE_SORTIE, v) }

    /** Sauvegarde asynchrone d'un point de reprise en cours de sortie (évite de bloquer le thread principal). */
    fun sauverSortieEnCoursAsync(valeur: String?) {
        prefs.edit { if (valeur == null) remove(CLE_SORTIE) else putString(CLE_SORTIE, valeur) }
    }

    /** Parcours GPS en attente pendant la demande d'autorisations ou le démarrage du service. */
    var parcoursADemarrer: ParcoursBoucle?
        get() {
            val brut = prefs.getString(CLE_PARCOURS_A_DEMARRER, null) ?: return null
            return try {
                Sauvegarde.jsonCompact.decodeFromString(ParcoursBoucle.serializer(), brut)
            } catch (e: Exception) {
                Log.w(TAG, "Parcours en attente illisible", e)
                prefs.edit { remove(CLE_PARCOURS_A_DEMARRER) }
                null
            }
        }
        set(v) = prefs.edit(commit = true) {
            if (v == null) {
                remove(CLE_PARCOURS_A_DEMARRER)
            } else {
                putString(CLE_PARCOURS_A_DEMARRER, Sauvegarde.jsonCompact.encodeToString(ParcoursBoucle.serializer(), v))
            }
        }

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

    // ─── GPS & Boucles ───────────────────────────────────────────────────────

    private val _profilVitesses = MutableStateFlow(lireProfilVitesses())
    /** Vitesses estimées par allure (en km/h) pour calculer la distance des boucles. */
    val profilVitesses: StateFlow<ProfilVitesses> = _profilVitesses

    fun changerVitesse(allure: Allure, kmh: Double) {
        appliquerProfilVitesses(_profilVitesses.value.avecVitesse(allure, kmh))
    }

    fun appliquerProfilVitesses(profil: ProfilVitesses) {
        _profilVitesses.value = profil
        prefs.edit {
            putString(CLE_VITESSES, Sauvegarde.jsonCompact.encodeToString(ProfilVitesses.serializer(), profil))
        }
    }

    fun calibrerVitesses(observeesKmh: Map<Allure, Double>) {
        if (!calibrationAuto.value || observeesKmh.isEmpty()) return
        appliquerProfilVitesses(_profilVitesses.value.calibrer(observeesKmh))
    }

    private fun lireProfilVitesses(): ProfilVitesses {
        val brut = prefs.getString(CLE_VITESSES, null) ?: return ProfilVitesses()
        return try {
            Sauvegarde.jsonCompact.decodeFromString(ProfilVitesses.serializer(), brut)
        } catch (e: Exception) {
            Log.w(TAG, "Profil de vitesses illisible, retour aux valeurs par défaut.", e)
            ProfilVitesses()
        }
    }

    private val _calibrationAuto = MutableStateFlow(prefs.getBoolean(CLE_CALIBRATION_AUTO, true))
    /** Vrai si les vitesses par allure s'affinent automatiquement d'après les sorties GPS. */
    val calibrationAuto: StateFlow<Boolean> = _calibrationAuto

    fun changerCalibrationAuto(actif: Boolean) {
        _calibrationAuto.value = actif
        prefs.edit { putBoolean(CLE_CALIBRATION_AUTO, actif) }
    }

    private val _domicile = MutableStateFlow(lireDomicile())
    /** Point de départ/arrivée de secours enregistré dans Réglages. */
    val domicile: StateFlow<PointGps?> = _domicile

    fun enregistrerDomicile(point: PointGps?) {
        _domicile.value = point
        prefs.edit {
            if (point == null) {
                remove(CLE_DOMICILE)
            } else {
                putString(CLE_DOMICILE, Sauvegarde.jsonCompact.encodeToString(PointGps.serializer(), point))
            }
        }
    }

    private fun lireDomicile(): PointGps? {
        val brut = prefs.getString(CLE_DOMICILE, null) ?: return null
        return try {
            Sauvegarde.jsonCompact.decodeFromString(PointGps.serializer(), brut)
        } catch (e: Exception) {
            Log.w(TAG, "Coordonnées du domicile illisibles.", e)
            null
        }
    }

    /** Clé API gratuite OpenRouteService (optionnelle : sans clé, le routage OSM gratuit est utilisé). */
    var cleOrs: String
        get() = lireSecret(CLE_ORS).takeIf { it.isNotBlank() } ?: BuildConfig.CLE_ORS
        set(v) = ecrireSecret(CLE_ORS, v)

    val cleOrsSaisie: String get() = lireSecret(CLE_ORS)

    private fun migrerSecretSiNecessaire(cle: String) {
        val brut = prefs.getString(cle, null) ?: return
        val nettoye = brut.trim()
        if (nettoye.isEmpty()) {
            prefs.edit { remove(cle) }
            return
        }
        if (chiffreur.estChiffre(nettoye)) return
        try {
            val chiffre = chiffreur.chiffrer(nettoye)
            prefs.edit { putString(cle, chiffre) }
        } catch (e: Exception) {
            Log.w(TAG, "Migration chiffrée impossible pour $cle.", e)
        }
    }

    private fun lireSecret(cle: String): String {
        val brut = prefs.getString(cle, null) ?: return ""
        val nettoye = brut.trim()
        if (nettoye.isEmpty()) return ""
        if (chiffreur.estChiffre(nettoye)) {
            return chiffreur.dechiffrer(nettoye).orEmpty()
        }
        migrerSecretSiNecessaire(cle)
        return nettoye
    }

    private fun ecrireSecret(cle: String, valeur: String) {
        val nettoye = valeur.trim()
        if (nettoye.isEmpty()) {
            prefs.edit { remove(cle) }
            return
        }
        val chiffre = try {
            chiffreur.chiffrer(nettoye)
        } catch (e: Exception) {
            Log.e(TAG, "Chiffrement impossible pour $cle.", e)
            throw IllegalStateException("Chiffrement sécurisé indisponible sur cet appareil.", e)
        }
        prefs.edit { putString(cle, chiffre) }
    }

    /** Index de cap utilisé pour varier automatiquement l'orientation des boucles. */
    var indexCapBoucle: Int
        get() = prefs.getInt(CLE_INDEX_CAP, 0)
        set(v) = prefs.edit { putInt(CLE_INDEX_CAP, v) }

    // ─── Santé Connect (réglage strictement local à l'appareil) ──────────────

    private val _syncSanteConnectActive = MutableStateFlow(prefs.getBoolean(CLE_SYNC_SANTE_CONNECT, false))
    /** Vrai si les sorties terminées sont envoyées automatiquement vers Santé Connect (non inclus dans les sauvegardes JSON). */
    val syncSanteConnectActive: StateFlow<Boolean> = _syncSanteConnectActive

    fun changerSyncSanteConnectActive(actif: Boolean) {
        _syncSanteConnectActive.value = actif
        prefs.edit { putBoolean(CLE_SYNC_SANTE_CONNECT, actif) }
    }

    companion object {
        private const val TAG = "FractioReglages"
        const val VOLUME_MIN = 0.2f
        private const val CLE_THEME = "mode_theme"
        private const val CLE_VOLUME = "volume_annonces"
        private const val CLE_JETON = "jeton_github"
        private const val CLE_BATTERIE = "batterie_proposee"
        private const val CLE_SORTIE = "sortie_en_cours"
        private const val CLE_PARCOURS_A_DEMARRER = "parcours_a_demarrer"
        private const val CLE_PROG_COCHEES = "programme_seances_cochees"
        private const val CLE_PROG_DECOCHEES = "programme_seances_decochees"
        private const val CLE_VITESSES = "gps_profil_vitesses"
        private const val CLE_CALIBRATION_AUTO = "gps_calibration_auto"
        private const val CLE_DOMICILE = "gps_domicile"
        private const val CLE_ORS = "gps_cle_ors"
        private const val CLE_INDEX_CAP = "gps_index_cap"
        private const val CLE_SYNC_SANTE_CONNECT = "sante_connect_sync_active"
    }
}
