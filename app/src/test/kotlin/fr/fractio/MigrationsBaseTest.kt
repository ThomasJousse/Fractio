package fr.fractio

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.donnees.BaseFractio
import fr.fractio.donnees.BoucleFavoriteEntite
import fr.fractio.donnees.Depot
import fr.fractio.donnees.SortieEntite
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Vérifie que les migrations Room v1 → v2 → v3 → v4 → v5 → v6 préservent les données existantes et le schéma attendu. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationsBaseTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `migration 1 vers 4 preserve seances et sorties existantes`() = runBlocking {
        val nomBase = "test_migration_1_3.db"
        context.deleteDatabase(nomBase)

        creerBaseVersion1(nomBase)

        val base = ouvrirBaseMigree(nomBase)
        try {
            val seances = base.seances().liste()
            assertEquals(1, seances.size)
            assertEquals("s-1", seances[0].id)
            assertEquals("Fractionné 30/30", seances[0].nom)
            assertEquals("""{"id":"s-1","nom":"Fractionné 30/30"}""", seances[0].contenu)
            assertEquals(1_700_000_000_000L, seances[0].ordre)

            val sorties = base.sorties().liste()
            assertEquals(2, sorties.size)

            val terminee = sorties.first { it.id == "o-1" }
            assertEquals(1_700_000_200_000L, terminee.debutEpochMs)
            assertEquals("Fractionné 30/30", terminee.nomSeance)
            assertTrue(terminee.terminee)
            assertNull(terminee.etapeAtteinte)
            assertEquals(1200, terminee.dureeSecondes)
            assertNull(terminee.distanceMetres)
            assertNull(terminee.statsJson)
            assertNull(terminee.seanceId)
            assertNull(terminee.seanceOriginaleId)
            assertNull(terminee.ressenti)
            assertNull(terminee.note)

            val arretee = sorties.first { it.id == "o-2" }
            assertEquals(1_700_000_100_000L, arretee.debutEpochMs)
            assertEquals("Footing doux", arretee.nomSeance)
            assertFalse(arretee.terminee)
            assertEquals("Corps · étape 2 sur 4", arretee.etapeAtteinte)
            assertEquals(420, arretee.dureeSecondes)
            assertNull(arretee.distanceMetres)
            assertNull(arretee.statsJson)
            assertNull(arretee.seanceId)
            assertNull(arretee.seanceOriginaleId)

            // Vérifie que les nouvelles colonnes v2, v3 et v4 sont utilisables après migration
            val nouvelleSortie = SortieEntite(
                id = "o-3",
                debutEpochMs = 1_700_000_300_000L,
                nomSeance = "Sortie longue",
                terminee = true,
                etapeAtteinte = null,
                dureeSecondes = 2400,
                distanceMetres = 6500,
                statsJson = """{"dureePrevueSecondes":2400,"etapesTerminees":3,"etapesTotales":3}""",
                seanceId = "adapt-cat-plan-objectif-30-s1-1-115",
                seanceOriginaleId = "cat-plan-objectif-30-s1-1",
            )
            base.sorties().enregistrer(nouvelleSortie)

            val apresAjout = base.sorties().liste()
            assertEquals(3, apresAjout.size)
            assertEquals(nouvelleSortie, apresAjout.first { it.id == "o-3" })
        } finally {
            base.close()
            context.deleteDatabase(nomBase)
        }
    }

    @Test
    fun `migration 2 vers 3 preserve distanceMetres et ajoute statsJson`() = runBlocking {
        val nomBase = "test_migration_2_3.db"
        context.deleteDatabase(nomBase)

        creerBaseVersion2(nomBase)

        val base = ouvrirBaseMigree(nomBase)
        try {
            val sorties = base.sorties().liste()
            assertEquals(2, sorties.size)

            val avecDistance = sorties.first { it.id == "o-v2-gps" }
            assertEquals(5240, avecDistance.distanceMetres)
            assertNull(avecDistance.statsJson)
            assertTrue(avecDistance.terminee)

            val sansDistance = sorties.first { it.id == "o-v2-chrono" }
            assertNull(sansDistance.distanceMetres)
            assertNull(sansDistance.statsJson)
            assertFalse(sansDistance.terminee)
            assertEquals("Échauffement · étape 1 sur 2", sansDistance.etapeAtteinte)

            val avecStats = SortieEntite(
                id = "o-v3",
                debutEpochMs = 1_700_000_500_000L,
                nomSeance = "Boucle 5 km",
                terminee = true,
                etapeAtteinte = null,
                dureeSecondes = 1800,
                distanceMetres = 5020,
                statsJson = """{"dureePrevueSecondes":1800,"etapesTerminees":2,"etapesTotales":2}""",
            )
            base.sorties().enregistrer(avecStats)

            assertEquals(avecStats, base.sorties().liste().first { it.id == "o-v3" })
        } finally {
            base.close()
            context.deleteDatabase(nomBase)
        }
    }

    @Test
    fun `migration 3 vers 4 preserve statsJson et ajoute seanceId et seanceOriginaleId`() = runBlocking {
        val nomBase = "test_migration_3_4.db"
        context.deleteDatabase(nomBase)

        creerBaseVersion3(nomBase)

        val base = ouvrirBaseMigree(nomBase)
        try {
            val sorties = base.sorties().liste()
            assertEquals(1, sorties.size)

            val existante = sorties.single()
            assertEquals("o-v3-existante", existante.id)
            assertEquals(5100, existante.distanceMetres)
            assertEquals("""{"dureePrevueSecondes":1800,"etapesTerminees":2,"etapesTotales":2}""", existante.statsJson)
            assertNull(existante.seanceId)
            assertNull(existante.seanceOriginaleId)

            val nouvelle = SortieEntite(
                id = "o-v4",
                debutEpochMs = 1_700_000_600_000L,
                nomSeance = "Séance 1",
                terminee = true,
                etapeAtteinte = null,
                dureeSecondes = 1500,
                distanceMetres = 3400,
                statsJson = null,
                seanceId = "adapt-cat-plan-premiers-pas-s1-1-115",
                seanceOriginaleId = "cat-plan-premiers-pas-s1-1",
            )
            base.sorties().enregistrer(nouvelle)
            assertEquals(nouvelle, base.sorties().liste().first { it.id == "o-v4" })
        } finally {
            base.close()
            context.deleteDatabase(nomBase)
        }
    }

    @Test
    fun `migration 4 vers 5 preserve seances et sorties et ajoute boucles_favorites`() = runBlocking {
        val nomBase = "test_migration_4_5.db"
        context.deleteDatabase(nomBase)

        creerBaseVersion4(nomBase)

        val base = ouvrirBaseMigree(nomBase)
        try {
            val sorties = base.sorties().liste()
            assertEquals(1, sorties.size)
            assertEquals("o-v4-existante", sorties.single().id)
            assertEquals("cat-plan-objectif-30-s1-1", sorties.single().seanceOriginaleId)
            assertTrue(base.bouclesFavorites().liste().isEmpty())

            val boucle = BoucleFavoriteEntite(
                id = "bf-1",
                nom = "Tour du lac",
                creeLeEpochMs = 1_766_000_000_000L,
                distanceMetres = 5200,
                parcoursJson = """{"depart":{"lat":48.8566,"lon":2.3522},"points":[{"lat":48.8566,"lon":2.3522},{"lat":48.86,"lon":2.36}],"instructions":[],"distanceTotaleMetres":5200,"source":"OpenStreetMap"}""",
            )
            base.bouclesFavorites().enregistrer(boucle)
            assertEquals(boucle, base.bouclesFavorites().parId("bf-1"))
        } finally {
            base.close()
            context.deleteDatabase(nomBase)
        }
    }

    @Test
    fun `migration 5 vers 6 preserve sorties et boucles_favorites et ajoute ressenti et note`() = runBlocking {
        val nomBase = "test_migration_5_6.db"
        context.deleteDatabase(nomBase)

        creerBaseVersion5(nomBase)

        val base = ouvrirBaseMigree(nomBase)
        try {
            val existante = base.sorties().liste().single()
            assertEquals("o-v5-existante", existante.id)
            assertEquals(5000, existante.distanceMetres)
            assertNull(existante.ressenti)
            assertNull(existante.note)
            assertEquals(1, base.bouclesFavorites().liste().size)

            base.sorties().mettreAJourRessenti("o-v5-existante", 4, "Bon rythme malgré le vent")
            val miseAJour = base.sorties().liste().single()
            assertEquals(4, miseAJour.ressenti)
            assertEquals("Bon rythme malgré le vent", miseAJour.note)
            assertEquals(5000, miseAJour.distanceMetres)
        } finally {
            base.close()
            context.deleteDatabase(nomBase)
        }
    }

    private fun ouvrirBaseMigree(nomBase: String): BaseFractio =
        Room.databaseBuilder(context, BaseFractio::class.java, nomBase)
            .addMigrations(
                Depot.MIGRATION_1_2,
                Depot.MIGRATION_2_3,
                Depot.MIGRATION_3_4,
                Depot.MIGRATION_4_5,
                Depot.MIGRATION_5_6,
            )
            .allowMainThreadQueries()
            .build()

    private fun creerBaseVersion1(nomBase: String) {
        val helper = object : SQLiteOpenHelper(context, nomBase, null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `seances` (
                        `id` TEXT NOT NULL,
                        `nom` TEXT NOT NULL,
                        `contenu` TEXT NOT NULL,
                        `ordre` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sorties` (
                        `id` TEXT NOT NULL,
                        `debutEpochMs` INTEGER NOT NULL,
                        `nomSeance` TEXT NOT NULL,
                        `terminee` INTEGER NOT NULL,
                        `etapeAtteinte` TEXT,
                        `dureeSecondes` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "INSERT INTO seances (id, nom, contenu, ordre) VALUES (?, ?, ?, ?)",
                    arrayOf<Any?>("s-1", "Fractionné 30/30", """{"id":"s-1","nom":"Fractionné 30/30"}""", 1_700_000_000_000L),
                )
                db.execSQL(
                    "INSERT INTO sorties (id, debutEpochMs, nomSeance, terminee, etapeAtteinte, dureeSecondes) VALUES (?, ?, ?, ?, ?, ?)",
                    arrayOf<Any?>("o-1", 1_700_000_200_000L, "Fractionné 30/30", 1, null, 1200),
                )
                db.execSQL(
                    "INSERT INTO sorties (id, debutEpochMs, nomSeance, terminee, etapeAtteinte, dureeSecondes) VALUES (?, ?, ?, ?, ?, ?)",
                    arrayOf<Any?>("o-2", 1_700_000_100_000L, "Footing doux", 0, "Corps · étape 2 sur 4", 420),
                )
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        helper.writableDatabase.close()
        helper.close()
    }

    private fun creerBaseVersion2(nomBase: String) {
        val helper = object : SQLiteOpenHelper(context, nomBase, null, 2) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `seances` (
                        `id` TEXT NOT NULL,
                        `nom` TEXT NOT NULL,
                        `contenu` TEXT NOT NULL,
                        `ordre` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sorties` (
                        `id` TEXT NOT NULL,
                        `debutEpochMs` INTEGER NOT NULL,
                        `nomSeance` TEXT NOT NULL,
                        `terminee` INTEGER NOT NULL,
                        `etapeAtteinte` TEXT,
                        `dureeSecondes` INTEGER NOT NULL,
                        `distanceMetres` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "INSERT INTO sorties (id, debutEpochMs, nomSeance, terminee, etapeAtteinte, dureeSecondes, distanceMetres) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any?>("o-v2-gps", 1_700_000_400_000L, "Sortie GPS", 1, null, 1900, 5240),
                )
                db.execSQL(
                    "INSERT INTO sorties (id, debutEpochMs, nomSeance, terminee, etapeAtteinte, dureeSecondes, distanceMetres) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any?>("o-v2-chrono", 1_700_000_350_000L, "Sortie chrono", 0, "Échauffement · étape 1 sur 2", 300, null),
                )
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        helper.writableDatabase.close()
        helper.close()
    }

    private fun creerBaseVersion3(nomBase: String) {
        val helper = object : SQLiteOpenHelper(context, nomBase, null, 3) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `seances` (
                        `id` TEXT NOT NULL,
                        `nom` TEXT NOT NULL,
                        `contenu` TEXT NOT NULL,
                        `ordre` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sorties` (
                        `id` TEXT NOT NULL,
                        `debutEpochMs` INTEGER NOT NULL,
                        `nomSeance` TEXT NOT NULL,
                        `terminee` INTEGER NOT NULL,
                        `etapeAtteinte` TEXT,
                        `dureeSecondes` INTEGER NOT NULL,
                        `distanceMetres` INTEGER,
                        `statsJson` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "INSERT INTO sorties (id, debutEpochMs, nomSeance, terminee, etapeAtteinte, dureeSecondes, distanceMetres, statsJson) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any?>(
                        "o-v3-existante",
                        1_700_000_500_000L,
                        "Boucle 5 km",
                        1,
                        null,
                        1800,
                        5100,
                        """{"dureePrevueSecondes":1800,"etapesTerminees":2,"etapesTotales":2}""",
                    ),
                )
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        helper.writableDatabase.close()
        helper.close()
    }

    private fun creerBaseVersion4(nomBase: String) {
        val helper = object : SQLiteOpenHelper(context, nomBase, null, 4) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `seances` (
                        `id` TEXT NOT NULL,
                        `nom` TEXT NOT NULL,
                        `contenu` TEXT NOT NULL,
                        `ordre` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sorties` (
                        `id` TEXT NOT NULL,
                        `debutEpochMs` INTEGER NOT NULL,
                        `nomSeance` TEXT NOT NULL,
                        `terminee` INTEGER NOT NULL,
                        `etapeAtteinte` TEXT,
                        `dureeSecondes` INTEGER NOT NULL,
                        `distanceMetres` INTEGER,
                        `statsJson` TEXT,
                        `seanceId` TEXT,
                        `seanceOriginaleId` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "INSERT INTO sorties (id, debutEpochMs, nomSeance, terminee, etapeAtteinte, dureeSecondes, distanceMetres, statsJson, seanceId, seanceOriginaleId) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any?>(
                        "o-v4-existante",
                        1_700_000_700_000L,
                        "Séance 2",
                        1,
                        null,
                        1800,
                        4800,
                        null,
                        "adapt-cat-plan-objectif-30-s1-1-115",
                        "cat-plan-objectif-30-s1-1",
                    ),
                )
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        helper.writableDatabase.close()
        helper.close()
    }

    private fun creerBaseVersion5(nomBase: String) {
        val helper = object : SQLiteOpenHelper(context, nomBase, null, 5) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `seances` (
                        `id` TEXT NOT NULL,
                        `nom` TEXT NOT NULL,
                        `contenu` TEXT NOT NULL,
                        `ordre` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sorties` (
                        `id` TEXT NOT NULL,
                        `debutEpochMs` INTEGER NOT NULL,
                        `nomSeance` TEXT NOT NULL,
                        `terminee` INTEGER NOT NULL,
                        `etapeAtteinte` TEXT,
                        `dureeSecondes` INTEGER NOT NULL,
                        `distanceMetres` INTEGER,
                        `statsJson` TEXT,
                        `seanceId` TEXT,
                        `seanceOriginaleId` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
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
                db.execSQL(
                    "INSERT INTO sorties (id, debutEpochMs, nomSeance, terminee, etapeAtteinte, dureeSecondes, distanceMetres, statsJson, seanceId, seanceOriginaleId) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any?>(
                        "o-v5-existante",
                        1_700_000_800_000L,
                        "Footing 5 km",
                        1,
                        null,
                        1800,
                        5000,
                        null,
                        "s-1",
                        "s-1",
                    ),
                )
                db.execSQL(
                    "INSERT INTO boucles_favorites (id, nom, creeLeEpochMs, distanceMetres, parcoursJson) VALUES (?, ?, ?, ?, ?)",
                    arrayOf<Any?>(
                        "bf-v5",
                        "Parc",
                        1_700_000_800_000L,
                        5000,
                        """{"depart":{"lat":48.8566,"lon":2.3522},"points":[{"lat":48.8566,"lon":2.3522},{"lat":48.86,"lon":2.36}],"instructions":[],"distanceTotaleMetres":5000,"source":"OpenStreetMap"}""",
                    ),
                )
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        helper.writableDatabase.close()
        helper.close()
    }
}
