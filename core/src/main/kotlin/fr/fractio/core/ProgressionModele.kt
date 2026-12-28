package fr.fractio.core

/** Dynamique récente de l'entraînement d'après le journal et les vitesses. */
enum class TendanceCharge(val libelle: String) {
    DEMARRAGE("Premiers pas"),
    REPRISE_DOUCE("Reprise douce"),
    STABLE("Rythme régulier"),
    MONTEE("En plein élan"),
}

/** Synthèse évolutive calculée automatiquement sur plages glissantes de 10 jours. */
data class ProfilProgression(
    val niveauEstime: Niveau,
    val tendance: TendanceCharge,
    val coefficientCharge: Double,
    val sorties10Jours: Int,
    val minutes10Jours: Int,
    val km10Jours: Double?,
    val dureeMaxSecondes: Int,
    val tauxReussitePourcent: Int,
    val vitesseMoyenneKmh: Double?,
    val gainVitessePourcent: Int?,
    val joursDepuisDerniere: Int?,
    val raison: String,
    val etiquetteCharge: String?,
)

/** Séance recommandée pour aujourd'hui, éventuellement adaptée au volume/rythme du coureur. */
data class SeanceRecommandee(
    val seance: Seance,
    val seanceOriginale: Seance,
    val titre: String,
    val contexte: String,
    val badgeAdaptation: String?,
    val planIdAssocie: String? = null,
) {
    val estAdaptee: Boolean get() = seance.dureeTotaleSecondes != seanceOriginale.dureeTotaleSecondes ||
        seance.nombreEtapesJouees != seanceOriginale.nombreEtapesJouees
}

/** Recommandations complètes (séance du jour + catalogue trié par pertinence). */
data class Recommandation(
    val profil: ProfilProgression,
    val seanceDuJour: SeanceRecommandee,
    val plansTries: List<PlanEntrainement>,
    val circuitsTries: List<Circuit>,
)

/**
 * Indexe les sorties terminées du journal pour savoir si une séance de programme ou de circuit
 * a déjà été effectuée : correspondance par identifiant en priorité (`seanceOriginaleId` /
 * `seanceId`), avec repli sur le nom uniquement pour les anciennes sorties sans identifiant.
 */
class SuiviJournal(journal: List<Sortie>) {
    private val idsTermines: Set<String>
    private val nomsHistoriquesTermines: Set<String>

    init {
        val ids = HashSet<String>()
        val noms = HashSet<String>()
        for (sortie in journal) {
            if (!sortie.terminee) continue
            val aUnId = sortie.seanceId != null || sortie.seanceOriginaleId != null
            if (aUnId) {
                sortie.seanceId?.let {
                    ids.add(it)
                    ids.add(AnalyseurProgression.idSeanceOriginale(it))
                }
                sortie.seanceOriginaleId?.let { ids.add(it) }
            } else {
                noms.add(sortie.nomSeance)
            }
        }
        idsTermines = ids
        nomsHistoriquesTermines = noms
    }

    fun estFaiteParJournal(seance: Seance): Boolean =
        (seance.id in idsTermines) || (seance.nom in nomsHistoriquesTermines)

    fun estFaite(seance: Seance, cochees: Set<String>, decochees: Set<String>): Boolean =
        (seance.id in cochees) || (estFaiteParJournal(seance) && seance.id !in decochees)
}
