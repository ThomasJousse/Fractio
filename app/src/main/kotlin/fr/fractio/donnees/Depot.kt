package fr.fractio.donnees

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import fr.fractio.core.Catalogue
import fr.fractio.core.FichierSauvegarde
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
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
        .build()
    private val seanceDao = base.seances()
    private val sortieDao = base.sorties()
    private val temporaires = ConcurrentHashMap<String, Seance>()

    /** Enregistre en mémoire une séance adaptée à la volée pour pouvoir la lancer sans encombrer Room. */
    fun enregistrerTemporaire(seance: Seance) {
        temporaires[seance.id] = seance
    }

    val seances: SharedFlow<List<Seance>> = seanceDao.toutes()
        .map { liste -> liste.mapNotNull { it.versSeance() } }
        .shareIn(scope, SharingStarted.WhileSubscribed(30_000), replay = 1)

    val journal: SharedFlow<List<Sortie>> = sortieDao.toutes()
        .map { liste -> liste.map { it.versSortie() } }
        .shareIn(scope, SharingStarted.WhileSubscribed(30_000), replay = 1)

    fun suivreSeance(id: String): Flow<Seance?> = seanceDao.suivre(id).map { it?.versSeance() }

    suspend fun seance(id: String): Seance? =
        seanceDao.parId(id)?.versSeance() ?: temporaires[id] ?: Catalogue.seanceParId(id)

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

    suspend fun supprimerSortie(id: String) = sortieDao.supprimer(id)

    suspend fun exporter(reglages: Reglages? = null): String = Sauvegarde.ecrire(
        FichierSauvegarde(
            exporteLeEpochMs = System.currentTimeMillis(),
            seances = seanceDao.liste().mapNotNull { it.versSeance() },
            journal = sortieDao.liste().map { it.versSortie() },
            seancesCochees = reglages?.seancesCochees?.value ?: emptySet(),
            seancesDecochees = reglages?.seancesDecochees?.value ?: emptySet(),
            profilVitesses = reglages?.profilVitesses?.value,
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
            )
            fusion.seancesAEnregistrer.forEach { enregistrer(it) }
            fusion.sortiesAjoutees.forEach { ajouterSortie(it) }
            fusion
        }
        reglages?.appliquerProgressionProgramme(resultat.seancesCochees, resultat.seancesDecochees)
        resultat.profilVitesses?.let { reglages?.appliquerProfilVitesses(it) }
        return resultat
    }

    private fun SeanceEntite.versSeance(): Seance? = try {
        Sauvegarde.jsonCompact.decodeFromString(Seance.serializer(), contenu)
    } catch (e: Exception) {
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
            } catch (_: Exception) {
                null
            }
        },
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
    )

    companion object {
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
    }
}
