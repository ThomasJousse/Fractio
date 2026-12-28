package fr.fractio.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Une ligne du journal : une séance effectivement courue. */
@Serializable
data class Sortie(
    val id: String = nouvelId(),
    /** Heure de début (appui sur Démarrer), en millisecondes depuis 1970. */
    val debutEpochMs: Long,
    val nomSeance: String,
    val terminee: Boolean,
    /** Pour une sortie arrêtée : l'étape atteinte, en clair. */
    val etapeAtteinte: String? = null,
    /** Durée réellement courue, compte à rebours exclu. */
    val dureeSecondes: Int,
    /** Distance réelle mesurée au GPS (en mètres), ou null si courue sans GPS. */
    val distanceMetres: Int? = null,
    /** Statistiques détaillées de la sortie (null pour les sorties enregistrées avant cette version). */
    val stats: StatsSortie? = null,
    /** Identifiant de la séance effectivement lancée (null pour les anciennes sorties). */
    val seanceId: String? = null,
    /** Identifiant de la séance d'origine si la séance lancée était adaptée automatiquement. */
    val seanceOriginaleId: String? = null,
    /** Ressenti d'effort perçu de 1 (Très facile) à 5 (Très dur), ou null si non renseigné. */
    val ressenti: Int? = null,
    /** Note courte libre sur la sortie (max 160 caractères), ou null si vide. */
    val note: String? = null,
)

/** Contenu du fichier `fractio-sauvegarde-AAAA-MM-JJ.json`. */
@Serializable
data class FichierSauvegarde(
    val format: String = FORMAT,
    val version: Int = 1,
    val exporteLeEpochMs: Long,
    val seances: List<Seance>,
    val journal: List<Sortie>,
    val seancesCochees: Set<String> = emptySet(),
    val seancesDecochees: Set<String> = emptySet(),
    val profilVitesses: ProfilVitesses? = null,
    val domicile: PointGps? = null,
    val calibrationAuto: Boolean? = null,
    val bouclesFavorites: List<BoucleFavorite> = emptyList(),
) {
    companion object {
        const val FORMAT = "fractio"
    }
}

object Sauvegarde {
    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    /** Format compact, pour le stockage interne. */
    val jsonCompact = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun nomFichier(annee: Int, mois: Int, jour: Int) = "fractio-sauvegarde-%04d-%02d-%02d.json".format(annee, mois, jour)

    fun ecrire(fichier: FichierSauvegarde): String = json.encodeToString(FichierSauvegarde.serializer(), fichier)

    /** Relit un fichier ; lève [IllegalArgumentException] avec un message clair s'il n'est pas valable. */
    fun lire(texte: String): FichierSauvegarde {
        val fichier = try {
            json.decodeFromString(FichierSauvegarde.serializer(), texte)
        } catch (e: Exception) {
            throw IllegalArgumentException("Ce fichier n'est pas une sauvegarde Fractio lisible.", e)
        }
        require(fichier.format == FichierSauvegarde.FORMAT) { "Ce fichier n'est pas une sauvegarde Fractio." }
        validerCoordonnees(fichier)
        return fichier
    }

    /**
     * Ce que l'import change : les séances de même nom sont remplacées (elles gardent leur
     * place), les autres ajoutées ; le journal est fusionné sans doublons.
     */
    fun fusionner(
        seancesExistantes: List<Seance>,
        journalExistant: List<Sortie>,
        importe: FichierSauvegarde,
        seancesCocheesExistantes: Set<String> = emptySet(),
        seancesDecocheesExistantes: Set<String> = emptySet(),
        bouclesFavoritesExistantes: List<BoucleFavorite> = emptyList(),
    ): ResultatImport {
        val parNom = seancesExistantes.associateBy { cleNom(it.nom) }
        val idsPris = seancesExistantes.map { it.id }.toMutableSet()
        val aEnregistrer = mutableListOf<Seance>()
        var remplacees = 0
        // Si le fichier contient deux séances du même nom, la dernière l'emporte.
        val importees = importe.seances.associateBy { cleNom(it.nom) }.values
        for (s in importees) {
            val existante = parNom[cleNom(s.nom)]
            val id = when {
                existante != null -> existante.id.also { remplacees++ }
                s.id !in idsPris -> s.id
                else -> nouvelId()
            }
            idsPris += id
            aEnregistrer += s.copy(id = id)
        }

        val idsJournal = journalExistant.map { it.id }.toMutableSet()
        val clesJournal = journalExistant.map { it.debutEpochMs to it.nomSeance }.toMutableSet()
        val sortiesAjoutees = mutableListOf<Sortie>()
        for (sortie in importe.journal) {
            val cle = sortie.debutEpochMs to sortie.nomSeance
            if (sortie.id in idsJournal || cle in clesJournal) continue
            idsJournal += sortie.id
            clesJournal += cle
            sortiesAjoutees += sortie.copy(
                stats = sortie.stats?.let(::nettoyerStats),
                ressenti = RessentiSortie.normaliserRpe(sortie.ressenti),
                note = RessentiSortie.normaliserNote(sortie.note),
            )
        }
        val idsBoucles = bouclesFavoritesExistantes.map { it.id }.toMutableSet()
        val clesBoucles = bouclesFavoritesExistantes
            .map { cleNom(it.nom) to it.parcours.distanceTotaleMetres }
            .toMutableSet()
        val bouclesAjoutees = mutableListOf<BoucleFavorite>()
        for (boucle in importe.bouclesFavorites) {
            val cle = cleNom(boucle.nom) to boucle.parcours.distanceTotaleMetres
            if (boucle.id in idsBoucles || cle in clesBoucles || boucle.parcours.points.size < 2) continue
            if (!estParcoursValide(boucle.parcours)) continue
            idsBoucles += boucle.id
            clesBoucles += cle
            bouclesAjoutees += boucle
        }
        val cochees = seancesCocheesExistantes + importe.seancesCochees
        val decochees = (seancesDecocheesExistantes + importe.seancesDecochees) - cochees
        return ResultatImport(
            seancesAEnregistrer = aEnregistrer,
            seancesRemplacees = remplacees,
            sortiesAjoutees = sortiesAjoutees,
            seancesCochees = cochees,
            seancesDecochees = decochees,
            profilVitesses = importe.profilVitesses,
            domicile = importe.domicile?.takeIf(FiltreDeplacementGps::estPointValide),
            calibrationAuto = importe.calibrationAuto,
            bouclesFavoritesAjoutees = bouclesAjoutees,
        )
    }

    private fun validerCoordonnees(fichier: FichierSauvegarde) {
        val dom = fichier.domicile
        require(dom == null || FiltreDeplacementGps.estPointValide(dom)) {
            "Ce fichier contient des coordonnées de domicile invalides."
        }
        require(fichier.bouclesFavorites.all { estParcoursValide(it.parcours) }) {
            "Ce fichier contient des coordonnées GPS invalides."
        }
        require(fichier.journal.all { sortie -> sortie.stats == null || estStatsValides(sortie.stats) }) {
            "Ce fichier contient des coordonnées GPS invalides."
        }
    }

    private fun estParcoursValide(parcours: ParcoursBoucle): Boolean =
        FiltreDeplacementGps.estPointValide(parcours.depart) &&
            parcours.points.all(FiltreDeplacementGps::estPointValide) &&
            parcours.instructions.all { FiltreDeplacementGps.estPointValide(it.point) }

    private fun estStatsValides(stats: StatsSortie): Boolean =
        stats.trace.all(FiltreDeplacementGps::estPointValide) &&
            stats.traceAllures.all { FiltreDeplacementGps.estPointValide(it.point) } &&
            (stats.parcoursGuide == null || estParcoursValide(stats.parcoursGuide))

    private fun nettoyerStats(stats: StatsSortie): StatsSortie = stats.copy(
        trace = stats.trace.filter(FiltreDeplacementGps::estPointValide),
        traceAllures = stats.traceAllures.filter { FiltreDeplacementGps.estPointValide(it.point) },
        parcoursGuide = stats.parcoursGuide?.takeIf(::estParcoursValide),
    )

    private fun cleNom(nom: String) = nom.trim().lowercase()
}

data class ResultatImport(
    val seancesAEnregistrer: List<Seance>,
    val seancesRemplacees: Int,
    val sortiesAjoutees: List<Sortie>,
    val seancesCochees: Set<String> = emptySet(),
    val seancesDecochees: Set<String> = emptySet(),
    val profilVitesses: ProfilVitesses? = null,
    val domicile: PointGps? = null,
    val calibrationAuto: Boolean? = null,
    val bouclesFavoritesAjoutees: List<BoucleFavorite> = emptyList(),
) {
    val seancesAjoutees: Int get() = seancesAEnregistrer.size - seancesRemplacees
}
