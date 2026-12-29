package fr.fractio.donnees

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import fr.fractio.core.BoucleFavorite
import fr.fractio.core.Catalogue
import fr.fractio.core.FichierSauvegarde
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.RessentiSortie
import fr.fractio.core.ResultatImport
import fr.fractio.core.Sauvegarde
import fr.fractio.core.Seance
import fr.fractio.core.Sortie
import fr.fractio.core.StatsSortie
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import java.util.concurrent.ConcurrentHashMap

/** Accès aux séances et au journal, avec flux partagés pour éviter les flashs entre onglets. */
class Depot(
    context: Context,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val base = Room.databaseBuilder(context, BaseFractio::class.java, "fractio.db")
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
        .build()
    private val seanceDao = base.seances()
    private val sortieDao = base.sorties()
    private val boucleDao = base.bouclesFavorites()
    private val prefsTemporaires = context.getSharedPreferences(PREFS_TEMPORAIRES, Context.MODE_PRIVATE)
    private val temporaires = ConcurrentHashMap<String, Seance>()

    /** Enregistre en mémoire et sur disque une séance adaptée à la volée pour survivre à une recréation du processus. */
    fun enregistrerTemporaire(seance: Seance) {
        temporaires[seance.id] = seance
        val json = Sauvegarde.jsonCompact.encodeToString(Seance.serializer(), seance)
        prefsTemporaires.edit {
            if (prefsTemporaires.all.size >= MAX_TEMPORAIRES && !prefsTemporaires.contains(seance.id)) {
                clear()
            }
            putString(seance.id, json)
        }
    }

    private fun lireTemporaire(id: String): Seance? {
        temporaires[id]?.let { return it }
        val brut = prefsTemporaires.getString(id, null) ?: return null
        return try {
            Sauvegarde.jsonCompact.decodeFromString(Seance.serializer(), brut).also { temporaires[id] = it }
        } catch (e: Exception) {
            Log.w(TAG, "Séance temporaire illisible ($id)", e)
            prefsTemporaires.edit { remove(id) }
            null
        }
    }

    val seances: SharedFlow<List<Seance>> = seanceDao.toutes()
        .map { liste -> liste.mapNotNull { it.versSeance() } }
        .shareIn(scope, SharingStarted.WhileSubscribed(30_000), replay = 1)

    val journal: SharedFlow<List<Sortie>> = sortieDao.toutes()
        .map { liste -> liste.map { it.versSortie() } }
        .shareIn(scope, SharingStarted.WhileSubscribed(30_000), replay = 1)

    val bouclesFavorites: SharedFlow<List<BoucleFavorite>> = boucleDao.toutes()
        .map { liste -> liste.mapNotNull { it.versBoucleFavorite() } }
        .shareIn(scope, SharingStarted.WhileSubscribed(30_000), replay = 1)

    fun suivreSeance(id: String): Flow<Seance?> = seanceDao.suivre(id).map { it?.versSeance() }

    suspend fun seance(id: String): Seance? =
        seanceDao.parId(id)?.versSeance() ?: lireTemporaire(id) ?: Catalogue.seanceParId(id)

    suspend fun enregistrer(seance: Seance) {
        val ordre = seanceDao.parId(seance.id)?.ordre ?: System.currentTimeMillis()
        seanceDao.enregistrer(seance.versEntite(ordre))
    }

    suspend fun supprimerSeance(id: String) = seanceDao.supprimer(id)

    suspend fun dupliquer(id: String): Seance? {
        val source = seance(id) ?: return null
        val noms = seanceDao.liste().map { it.nom }.toSet()
        var nom = "${source.nom} (copie)"
        var n = 2
        while (nom in noms) nom = "${source.nom} (copie $n)".also { n++ }
        val copie = source.dupliquer(nom)
        enregistrer(copie)
        return copie
    }

    /** Copie une séance du catalogue dans « Mes séances » pour la personnaliser. */
    suspend fun copierDepuisCatalogue(source: Seance): Seance {
        val noms = seanceDao.liste().map { it.nom.trim().lowercase() }.toSet()
        var nom = source.nom
        var n = 2
        while (nom.trim().lowercase() in noms) nom = "${source.nom} ($n)".also { n++ }
        val copie = source.dupliquer(nom)
        enregistrer(copie)
        return copie
    }

    suspend fun ajouterSortie(sortie: Sortie) = sortieDao.enregistrer(sortie.versEntite())

    suspend fun mettreAJourRessenti(id: String, ressenti: Int?, note: String?) = sortieDao.mettreAJourRessenti(
        id = id,
        ressenti = RessentiSortie.normaliserRpe(ressenti),
        note = RessentiSortie.normaliserNote(note),
    )

    suspend fun supprimerSortie(id: String) = sortieDao.supprimer(id)

    /** Retourne les tracés GPS des [limite] dernières sorties du journal disposant d'un tracé (réel ou guidé). */
    suspend fun tracesRecentesJournal(limite: Int = MAX_TRACES_RECENTES_JOURNAL): List<List<PointGps>> {
        if (limite <= 0) return emptyList()
        val traces = ArrayList<List<PointGps>>(limite)
        for (entite in sortieDao.liste()) {
            if (traces.size >= limite) break
            val stats = entite.versSortie().stats ?: continue
            val trace = when {
                stats.trace.size >= 2 -> stats.trace
                stats.traceAllures.size >= 2 -> stats.traceAllures.map { it.point }
                (stats.parcoursGuide?.points?.size ?: 0) >= 2 -> stats.parcoursGuide!!.points
                else -> emptyList()
            }
            if (trace.size >= 2) traces += trace
        }
        return traces
    }

    suspend fun enregistrerBoucleFavorite(boucle: BoucleFavorite) = boucleDao.enregistrer(boucle.versEntite())

    suspend fun supprimerBoucleFavorite(id: String) = boucleDao.supprimer(id)

    /** Ferme la base Room (utilisé lors de la destruction de l'application en test). */
    fun fermer() = base.close()

    suspend fun exporter(reglages: Reglages? = null): String = Sauvegarde.ecrire(
        FichierSauvegarde(
            exporteLeEpochMs = System.currentTimeMillis(),
            seances = seanceDao.liste().mapNotNull { it.versSeance() },
            journal = sortieDao.liste().map { it.versSortie() },
            seancesCochees = reglages?.seancesCochees?.value ?: emptySet(),
            seancesDecochees = reglages?.seancesDecochees?.value ?: emptySet(),
            profilVitesses = reglages?.profilVitesses?.value,
            domicile = reglages?.domicile?.value,
            calibrationAuto = reglages?.calibrationAuto?.value,
            bouclesFavorites = boucleDao.liste().mapNotNull { it.versBoucleFavorite() },
        ),
    )

    /** Importe un fichier de sauvegarde ; lève IllegalArgumentException si le fichier n'est pas valable. */
    suspend fun importer(texte: String, reglages: Reglages? = null): ResultatImport {
        val fichier = Sauvegarde.lire(texte)
        val resultat = base.withTransaction {
            val fusion = Sauvegarde.fusionner(
                seanceDao.liste().mapNotNull { it.versSeance() },
                sortieDao.liste().map { it.versSortie() },
                fichier,
                seancesCocheesExistantes = reglages?.seancesCochees?.value ?: emptySet(),
                seancesDecocheesExistantes = reglages?.seancesDecochees?.value ?: emptySet(),
                bouclesFavoritesExistantes = boucleDao.liste().mapNotNull { it.versBoucleFavorite() },
            )
            fusion.seancesAEnregistrer.forEach { enregistrer(it) }
            fusion.sortiesAjoutees.forEach { ajouterSortie(it) }
            fusion.bouclesFavoritesAjoutees.forEach { enregistrerBoucleFavorite(it) }
            fusion
        }
        reglages?.appliquerProgressionProgramme(resultat.seancesCochees, resultat.seancesDecochees)
        resultat.profilVitesses?.let { reglages?.appliquerProfilVitesses(it) }
        resultat.domicile?.let { reglages?.enregistrerDomicile(it) }
        resultat.calibrationAuto?.let { reglages?.changerCalibrationAuto(it) }
        return resultat
    }

    private fun SeanceEntite.versSeance(): Seance? = try {
        Sauvegarde.jsonCompact.decodeFromString(Seance.serializer(), contenu)
    } catch (e: Exception) {
        Log.w(TAG, "Séance illisible ($id)", e)
        null
    }

    private fun Seance.versEntite(ordre: Long) = SeanceEntite(
        id = id,
        nom = nom,
        contenu = Sauvegarde.jsonCompact.encodeToString(Seance.serializer(), this),
        ordre = ordre,
    )

    private fun SortieEntite.versSortie() = Sortie(
        id = id,
        debutEpochMs = debutEpochMs,
        nomSeance = nomSeance,
        terminee = terminee,
        etapeAtteinte = etapeAtteinte,
        dureeSecondes = dureeSecondes,
        distanceMetres = distanceMetres,
        stats = statsJson?.let {
            try {
                Sauvegarde.jsonCompact.decodeFromString(StatsSortie.serializer(), it)
            } catch (e: Exception) {
                Log.w(TAG, "Statistiques de sortie illisibles ($id)", e)
                null
            }
        },
        seanceId = seanceId,
        seanceOriginaleId = seanceOriginaleId,
        ressenti = RessentiSortie.normaliserRpe(ressenti),
        note = RessentiSortie.normaliserNote(note),
    )

    private fun Sortie.versEntite() = SortieEntite(
        id = id,
        debutEpochMs = debutEpochMs,
        nomSeance = nomSeance,
        terminee = terminee,
        etapeAtteinte = etapeAtteinte,
        dureeSecondes = dureeSecondes,
        distanceMetres = distanceMetres,
        statsJson = stats?.let { Sauvegarde.jsonCompact.encodeToString(StatsSortie.serializer(), it) },
        seanceId = seanceId,
        seanceOriginaleId = seanceOriginaleId,
        ressenti = RessentiSortie.normaliserRpe(ressenti),
        note = RessentiSortie.normaliserNote(note),
    )

    private fun BoucleFavoriteEntite.versBoucleFavorite(): BoucleFavorite? = try {
        val parcours = Sauvegarde.jsonCompact.decodeFromString(ParcoursBoucle.serializer(), parcoursJson)
        BoucleFavorite(id = id, nom = nom, creeLeEpochMs = creeLeEpochMs, parcours = parcours)
    } catch (e: Exception) {
        Log.w(TAG, "Boucle favorite illisible ($id)", e)
        null
    }

    private fun BoucleFavorite.versEntite() = BoucleFavoriteEntite(
        id = id,
        nom = nom,
        creeLeEpochMs = creeLeEpochMs,
        distanceMetres = parcours.distanceTotaleMetres,
        parcoursJson = Sauvegarde.jsonCompact.encodeToString(ParcoursBoucle.serializer(), parcours),
    )

    companion object {
        private const val TAG = "FractioDepot"
        private const val PREFS_TEMPORAIRES = "seances_temporaires"
        private const val MAX_TEMPORAIRES = 20
        const val MAX_TRACES_RECENTES_JOURNAL = 5

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sorties ADD COLUMN distanceMetres INTEGER")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sorties ADD COLUMN statsJson TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sorties ADD COLUMN seanceId TEXT")
                db.execSQL("ALTER TABLE sorties ADD COLUMN seanceOriginaleId TEXT")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `boucles_favorites` (
                        `id` TEXT NOT NULL,
                        `nom` TEXT NOT NULL,
                        `creeLeEpochMs` INTEGER NOT NULL,
                        `distanceMetres` INTEGER NOT NULL,
                        `parcoursJson` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sorties ADD COLUMN ressenti INTEGER")
                db.execSQL("ALTER TABLE sorties ADD COLUMN note TEXT")
            }
        }
    }
}
