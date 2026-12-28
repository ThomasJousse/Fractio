package fr.fractio.donnees

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Une séance : le contenu (parties, étapes, blocs) est stocké en JSON. */
@Entity(tableName = "seances")
data class SeanceEntite(
    @PrimaryKey val id: String,
    val nom: String,
    val contenu: String,
    /** Ordre d'affichage : date de création. */
    val ordre: Long,
)

/** Une ligne du journal. */
@Entity(tableName = "sorties")
data class SortieEntite(
    @PrimaryKey val id: String,
    val debutEpochMs: Long,
    val nomSeance: String,
    val terminee: Boolean,
    val etapeAtteinte: String?,
    val dureeSecondes: Int,
    val distanceMetres: Int? = null,
    val statsJson: String? = null,
    val seanceId: String? = null,
    val seanceOriginaleId: String? = null,
)

@Dao
interface SeanceDao {
    @Query("SELECT * FROM seances ORDER BY ordre")
    fun toutes(): Flow<List<SeanceEntite>>

    @Query("SELECT * FROM seances ORDER BY ordre")
    suspend fun liste(): List<SeanceEntite>

    @Query("SELECT * FROM seances WHERE id = :id")
    suspend fun parId(id: String): SeanceEntite?

    @Query("SELECT * FROM seances WHERE id = :id")
    fun suivre(id: String): Flow<SeanceEntite?>

    @Upsert
    suspend fun enregistrer(seance: SeanceEntite)

    @Query("DELETE FROM seances WHERE id = :id")
    suspend fun supprimer(id: String)
}

@Dao
interface SortieDao {
    @Query("SELECT * FROM sorties ORDER BY debutEpochMs DESC")
    fun toutes(): Flow<List<SortieEntite>>

    @Query("SELECT * FROM sorties ORDER BY debutEpochMs DESC")
    suspend fun liste(): List<SortieEntite>

    @Upsert
    suspend fun enregistrer(sortie: SortieEntite)

    @Query("DELETE FROM sorties WHERE id = :id")
    suspend fun supprimer(id: String)
}

@Database(entities = [SeanceEntite::class, SortieEntite::class], version = 4, exportSchema = true)
abstract class BaseFractio : RoomDatabase() {
    abstract fun seances(): SeanceDao
    abstract fun sorties(): SortieDao
}
