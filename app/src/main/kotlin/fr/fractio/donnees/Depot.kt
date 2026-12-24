package fr.fractio.donnees

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import fr.fractio.core.Catalogue
import fr.fractio.core.FichierSauvegarde
import fr.fractio.core.ResultatImport
import fr.fractio.core.Sauvegarde
import fr.fractio.core.Seance
import fr.fractio.core.Sortie
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Accès aux séances et au journal. */
class Depot(context: Context) {
    private val base = Room.databaseBuilder(context, BaseFractio::class.java, "fractio.db").build()
    private val seanceDao = base.seances()
    private val sortieDao = base.sorties()

    val seances: Flow<List<Seance>> = seanceDao.toutes().map { liste -> liste.mapNotNull { it.versSeance() } }

    val journal: Flow<List<Sortie>> = sortieDao.toutes().map { liste -> liste.map { it.versSortie() } }

    fun suivreSeance(id: String): Flow<Seance?> = seanceDao.suivre(id).map { it?.versSeance() }

    suspend fun seance(id: String): Seance? = seanceDao.parId(id)?.versSeance() ?: Catalogue.seanceParId(id)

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

    suspend fun exporter(): String = Sauvegarde.ecrire(
        FichierSauvegarde(
            exporteLeEpochMs = System.currentTimeMillis(),
            seances = seanceDao.liste().mapNotNull { it.versSeance() },
            journal = sortieDao.liste().map { it.versSortie() },
        ),
    )

    /** Importe un fichier de sauvegarde ; lève IllegalArgumentException si le fichier n'est pas valable. */
    suspend fun importer(texte: String): ResultatImport {
        val fichier = Sauvegarde.lire(texte)
        return base.withTransaction {
            val resultat = Sauvegarde.fusionner(
                seanceDao.liste().mapNotNull { it.versSeance() },
                sortieDao.liste().map { it.versSortie() },
                fichier,
            )
            resultat.seancesAEnregistrer.forEach { enregistrer(it) }
            resultat.sortiesAjoutees.forEach { ajouterSortie(it) }
            resultat
        }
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

    private fun SortieEntite.versSortie() = Sortie(id, debutEpochMs, nomSeance, terminee, etapeAtteinte, dureeSecondes)

    private fun Sortie.versEntite() = SortieEntite(id, debutEpochMs, nomSeance, terminee, etapeAtteinte, dureeSecondes)
}
