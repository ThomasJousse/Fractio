package fr.fractio.core

/** Niveau de difficulté des programmes et circuits, du tout débutant au confirmé. */
enum class Niveau(val libelle: String, val description: String) {
    TRES_DEBUTANT("Très débutant", "Reprise ou tout premiers pas, beaucoup de marche"),
    DEBUTANT("Débutant", "Progression douce jusqu'à 30 min en continu et premier fractionné"),
    INTERMEDIAIRE("Intermédiaire", "Sorties 35 à 50 min, seuil Tempo et fractionné structuré"),
    CONFIRME("Confirmé", "VMA soutenue, blocs au seuil et sorties longues 55 à 70 min"),
}

/** Famille d'un circuit à la carte. */
enum class CategorieCircuit(val libelle: String) {
    ALTERNANCE("Alternance"),
    ENDURANCE("Endurance douce"),
    FRACTIONNE_DOUX("Fractionné doux"),
    VARIATIONS("Fartlek & variations"),
}

/** Une séance au sein d'une semaine d'un programme progressif. */
data class SeancePlan(
    val numero: Int,
    val titre: String,
    val resume: String,
    val conseil: String,
    val seance: Seance,
)

/** Une semaine dans un programme d'entraînement. */
data class SemainePlan(
    val numero: Int,
    val titre: String,
    val conseil: String,
    val seances: List<SeancePlan>,
)

/** Un programme d'entraînement progressif sur plusieurs semaines. */
data class PlanEntrainement(
    val id: String,
    val nom: String,
    val niveau: Niveau,
    val objectif: String,
    val description: String,
    val frequence: String,
    val semaines: List<SemainePlan>,
) {
    val toutesLesSeances: List<SeancePlan> get() = semaines.flatMap { it.seances }
    val nombreSeances: Int get() = toutesLesSeances.size
}

/** Un circuit ou une séance autonome, jouable directement sans suivre un plan. */
data class Circuit(
    val id: String,
    val niveau: Niveau,
    val categorie: CategorieCircuit,
    val resume: String,
    val description: String,
    val seance: Seance,
)

/**
 * Catalogue intégré de programmes d'entraînement progressifs et de circuits à la carte.
 * Commence par les niveaux Très débutant et Débutant.
 */
object Catalogue {

    val plans: List<PlanEntrainement> = listOf(
        planPremiersPas(),
        planMarcheActive(),
        planObjectif30Min(),
        planFractionneDoux(),
        planObjectif45Min(),
        planVitesse5Km(),
        planConfirmeVma(),
    )

    val circuits: List<Circuit> = circuitsDebutant() + circuitsAvance()

    private val seancesParId: Map<String, Seance> by lazy {
        buildMap {
            for (plan in plans) {
                for (sp in plan.toutesLesSeances) put(sp.seance.id, sp.seance)
            }
            for (c in circuits) put(c.seance.id, c.seance)
        }
    }

    /** Retourne une séance du catalogue par son identifiant stable, ou null si inconnue. */
    fun seanceParId(id: String): Seance? = seancesParId[id]

    /** Retourne un programme par son identifiant, ou null. */
    fun planParId(id: String): PlanEntrainement? = plans.firstOrNull { it.id == id }

    // ─────────────────────────────────────────────────────────────────────────
    // Petits constructeurs déterministes (identifiants stables)
    // ─────────────────────────────────────────────────────────────────────────

    internal fun etape(id: String, dureeSecondes: Int, allure: Allure) =
        Etape(id = id, dureeSecondes = dureeSecondes, allure = allure)

    internal fun bloc(id: String, repetitions: Int, vararg etapes: Etape) =
        Bloc(id = id, repetitions = repetitions, etapes = etapes.toList())

    internal fun circuit(
        id: String,
        nom: String,
        niveau: Niveau,
        categorie: CategorieCircuit,
        resume: String,
        description: String,
        echauffement: List<Element>,
        corps: List<Element>,
        retourAuCalme: List<Element>,
    ): Circuit {
        fun prefixer(elements: List<Element>): List<Element> = elements.map { el ->
            when (el) {
                is Etape -> el.copy(id = "$id-${el.id}")
                is Bloc -> el.copy(
                    id = "$id-${el.id}",
                    etapes = el.etapes.map { it.copy(id = "$id-${el.id}-${it.id}") },
                )
            }
        }
        return Circuit(
            id = id,
            niveau = niveau,
            categorie = categorie,
            resume = resume,
            description = description,
            seance = Seance(
                id = id,
                nom = nom,
                echauffement = prefixer(echauffement),
                corps = prefixer(corps),
                retourAuCalme = prefixer(retourAuCalme),
            ),
        )
    }
}
