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

    val circuits: List<Circuit> = listOf(
        // ─── Très débutant ───────────────────────────────────────────────────
        circuit(
            id = "cat-circuit-decouverte-30-90",
            nom = "Circuit Découverte 30/90",
            niveau = Niveau.TRES_DEBUTANT,
            categorie = CategorieCircuit.ALTERNANCE,
            resume = "6 × (30 s Footing / 1 min 30 Marche)",
            description = "Idéal pour une toute première sortie : effort très bref et récupération confortable en marchant.",
            echauffement = listOf(etape("ech", 5 * 60, Allure.MARCHE)),
            corps = listOf(
                bloc(
                    "corps-1",
                    repetitions = 6,
                    etape("c1", 30, Allure.FOOTING),
                    etape("c2", 90, Allure.MARCHE),
                ),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-express-15",
            nom = "Circuit Express 15 min",
            niveau = Niveau.TRES_DEBUTANT,
            categorie = CategorieCircuit.ALTERNANCE,
            resume = "5 × (45 s Footing / 1 min 15 Marche)",
            description = "Format court de 16 min au total, facile à glisser dans une journée chargée.",
            echauffement = listOf(etape("ech", 3 * 60, Allure.MARCHE)),
            corps = listOf(
                bloc(
                    "corps-1",
                    repetitions = 5,
                    etape("c1", 45, Allure.FOOTING),
                    etape("c2", 75, Allure.MARCHE),
                ),
            ),
            retourAuCalme = listOf(etape("ret", 3 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-marche-relances",
            nom = "Marche tonique & relances",
            niveau = Niveau.TRES_DEBUTANT,
            categorie = CategorieCircuit.VARIATIONS,
            resume = "6 × (20 s Footing / 2 min 10 Marche)",
            description = "Presque uniquement de la marche dynamique avec 6 très courtes relances pour réveiller le cardio.",
            echauffement = listOf(etape("ech", 5 * 60, Allure.MARCHE)),
            corps = listOf(
                bloc(
                    "corps-1",
                    repetitions = 6,
                    etape("c1", 20, Allure.FOOTING),
                    etape("c2", 130, Allure.MARCHE),
                ),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-1-1",
            nom = "Circuit 1 min / 1 min",
            niveau = Niveau.TRES_DEBUTANT,
            categorie = CategorieCircuit.ALTERNANCE,
            resume = "8 × (1 min Footing / 1 min Marche)",
            description = "L'alternance équilibrée par excellence pour installer un souffle calme et régulier.",
            echauffement = listOf(etape("ech", 5 * 60, Allure.MARCHE)),
            corps = listOf(
                bloc(
                    "corps-1",
                    repetitions = 8,
                    etape("c1", 60, Allure.FOOTING),
                    etape("c2", 60, Allure.MARCHE),
                ),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-escalier-doux",
            nom = "Escalier tout doux",
            niveau = Niveau.TRES_DEBUTANT,
            categorie = CategorieCircuit.ALTERNANCE,
            resume = "1 min · 2 min · 3 min · 2 min · 1 min Footing",
            description = "Une petite pyramide très progressive entrecoupée de marche pour casser la monotonie.",
            echauffement = listOf(etape("ech", 5 * 60, Allure.MARCHE)),
            corps = listOf(
                etape("c1", 60, Allure.FOOTING),
                etape("c2", 90, Allure.MARCHE),
                etape("c3", 120, Allure.FOOTING),
                etape("c4", 90, Allure.MARCHE),
                etape("c5", 180, Allure.FOOTING),
                etape("c6", 120, Allure.MARCHE),
                etape("c7", 120, Allure.FOOTING),
                etape("c8", 90, Allure.MARCHE),
                etape("c9", 60, Allure.FOOTING),
            ),
            retourAuCalme = listOf(etape("ret", 3 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-2-1",
            nom = "Circuit 2 min / 1 min",
            niveau = Niveau.TRES_DEBUTANT,
            categorie = CategorieCircuit.ALTERNANCE,
            resume = "6 × (2 min Footing / 1 min Marche)",
            description = "Un bon palier pour courir deux fois plus longtemps qu'on ne marche, tout en restant à l'aise.",
            echauffement = listOf(etape("ech", 5 * 60, Allure.MARCHE)),
            corps = listOf(
                bloc(
                    "corps-1",
                    repetitions = 6,
                    etape("c1", 120, Allure.FOOTING),
                    etape("c2", 60, Allure.MARCHE),
                ),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-continu-15",
            nom = "Footing continu 15 min",
            niveau = Niveau.TRES_DEBUTANT,
            categorie = CategorieCircuit.ENDURANCE,
            resume = "15 min de Footing en continu",
            description = "Premier quart d'heure sans pause, à une allure où l'on pourrait tenir une conversation.",
            echauffement = listOf(etape("ech", 5 * 60, Allure.MARCHE)),
            corps = listOf(etape("c1", 15 * 60, Allure.FOOTING)),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),

        // ─── Débutant ────────────────────────────────────────────────────────
        circuit(
            id = "cat-circuit-30-30-debutant",
            nom = "Circuit 30/30 débutant",
            niveau = Niveau.DEBUTANT,
            categorie = CategorieCircuit.FRACTIONNE_DOUX,
            resume = "10 × (30 s Vite / 30 s Marche)",
            description = "Court, ludique et rythmé : le fractionné le plus accessible pour découvrir les accélérations.",
            echauffement = listOf(etape("ech", 8 * 60, Allure.FOOTING)),
            corps = listOf(
                bloc(
                    "corps-1",
                    repetitions = 10,
                    etape("c1", 30, Allure.VITE),
                    etape("c2", 30, Allure.MARCHE),
                ),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-45-45",
            nom = "Circuit 45/45 dynamique",
            niveau = Niveau.DEBUTANT,
            categorie = CategorieCircuit.FRACTIONNE_DOUX,
            resume = "8 × (45 s Vite / 45 s Marche)",
            description = "Un cran au-dessus du 30/30, parfait pour travailler la régularité de la foulée.",
            echauffement = listOf(etape("ech", 8 * 60, Allure.FOOTING)),
            corps = listOf(
                bloc(
                    "corps-1",
                    repetitions = 8,
                    etape("c1", 45, Allure.VITE),
                    etape("c2", 45, Allure.MARCHE),
                ),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-6x1-1",
            nom = "Fractionné 6 × 1 min",
            niveau = Niveau.DEBUTANT,
            categorie = CategorieCircuit.FRACTIONNE_DOUX,
            resume = "6 × (1 min Vite / 1 min Marche)",
            description = "Un grand classique de débutant confirmé : 12 minutes de travail rythmées au cœur de la séance.",
            echauffement = listOf(etape("ech", 10 * 60, Allure.FOOTING)),
            corps = listOf(
                bloc(
                    "corps-1",
                    repetitions = 6,
                    etape("c1", 60, Allure.VITE),
                    etape("c2", 60, Allure.MARCHE),
                ),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-mini-pyramide",
            nom = "Mini-pyramide débutant",
            niveau = Niveau.DEBUTANT,
            categorie = CategorieCircuit.FRACTIONNE_DOUX,
            resume = "30 s · 1 min · 2 min · 1 min · 30 s",
            description = "Des durées qui montent puis redescendent : séance très vivante où l'on ne voit pas le temps passer.",
            echauffement = listOf(etape("ech", 8 * 60, Allure.FOOTING)),
            corps = listOf(
                etape("c1", 30, Allure.VITE),
                etape("c2", 60, Allure.MARCHE),
                etape("c3", 60, Allure.VITE),
                etape("c4", 60, Allure.MARCHE),
                etape("c5", 120, Allure.TEMPO),
                etape("c6", 90, Allure.MARCHE),
                etape("c7", 60, Allure.VITE),
                etape("c8", 60, Allure.MARCHE),
                etape("c9", 30, Allure.VITE),
                etape("c10", 60, Allure.MARCHE),
                etape("c11", 120, Allure.TEMPO),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-fartlek-parc",
            nom = "Fartlek du parc",
            niveau = Niveau.DEBUTANT,
            categorie = CategorieCircuit.VARIATIONS,
            resume = "4 × (2 min Tempo / 2 min Footing)",
            description = "Jeu d'allures sans jamais s'arrêter de courir : 2 min soutenues puis 2 min relâchées.",
            echauffement = listOf(etape("ech", 8 * 60, Allure.FOOTING)),
            corps = listOf(
                bloc(
                    "corps-1",
                    repetitions = 4,
                    etape("c1", 120, Allure.TEMPO),
                    etape("c2", 120, Allure.FOOTING),
                ),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-tempo-progressif",
            nom = "Tempo en deux blocs",
            niveau = Niveau.DEBUTANT,
            categorie = CategorieCircuit.VARIATIONS,
            resume = "5 min Footing · 5 min Tempo · 2 min Marche · 5 min Tempo",
            description = "Apprendre à tenir une allure soutenue mais maîtrisée sur deux séquences de 5 minutes.",
            echauffement = listOf(etape("ech", 8 * 60, Allure.FOOTING)),
            corps = listOf(
                etape("c1", 5 * 60, Allure.FOOTING),
                etape("c2", 5 * 60, Allure.TEMPO),
                etape("c3", 2 * 60, Allure.MARCHE),
                etape("c4", 5 * 60, Allure.TEMPO),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-endurance-30",
            nom = "Endurance fondamentale 30 min",
            niveau = Niveau.DEBUTANT,
            categorie = CategorieCircuit.ENDURANCE,
            resume = "30 min de Footing en continu",
            description = "La sortie socle pour construire l'endurance sans fatigue excessive : respiration calme du début à la fin.",
            echauffement = listOf(etape("ech", 5 * 60, Allure.MARCHE)),
            corps = listOf(etape("c1", 30 * 60, Allure.FOOTING)),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),

        // ─── Intermédiaire ───────────────────────────────────────────────────
        circuit(
            id = "cat-circuit-10x1-45",
            nom = "Fractionné 10 × 1 min / 45 s",
            niveau = Niveau.INTERMEDIAIRE,
            categorie = CategorieCircuit.FRACTIONNE_DOUX,
            resume = "10 × (1 min Vite / 45 s Footing)",
            description = "Un fractionné rythmique avec récupération active en footing léger pour développer ta VMA.",
            echauffement = listOf(etape("ech", 10 * 60, Allure.FOOTING)),
            corps = listOf(
                bloc(
                    "corps-1",
                    repetitions = 10,
                    etape("c1", 60, Allure.VITE),
                    etape("c2", 45, Allure.FOOTING),
                ),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-pyramide-12321",
            nom = "Pyramide 1-2-3-2-1 min",
            niveau = Niveau.INTERMEDIAIRE,
            categorie = CategorieCircuit.FRACTIONNE_DOUX,
            resume = "1 min · 2 min · 3 min · 2 min · 1 min",
            description = "Séance phare d'allure variée : Vite sur les courtes, Tempo sur le sommet de 3 minutes.",
            echauffement = listOf(etape("ech", 10 * 60, Allure.FOOTING)),
            corps = listOf(
                etape("c1", 60, Allure.VITE),
                etape("c2", 60, Allure.FOOTING),
                etape("c3", 120, Allure.VITE),
                etape("c4", 90, Allure.FOOTING),
                etape("c5", 180, Allure.TEMPO),
                etape("c6", 90, Allure.FOOTING),
                etape("c7", 120, Allure.VITE),
                etape("c8", 60, Allure.FOOTING),
                etape("c9", 60, Allure.VITE),
            ),
            retourAuCalme = listOf(etape("ret", 6 * 60, Allure.FOOTING)),
        ),
        circuit(
            id = "cat-circuit-seuil-2x8",
            nom = "Seuil 2 × 8 min Tempo",
            niveau = Niveau.INTERMEDIAIRE,
            categorie = CategorieCircuit.VARIATIONS,
            resume = "2 × (8 min Tempo / 3 min Footing)",
            description = "Repousse ton seuil d'endurance active avec deux blocs réguliers à allure soutenue.",
            echauffement = listOf(etape("ech", 10 * 60, Allure.FOOTING)),
            corps = listOf(
                bloc(
                    "corps-1",
                    repetitions = 2,
                    etape("c1", 8 * 60, Allure.TEMPO),
                    etape("c2", 3 * 60, Allure.FOOTING),
                ),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
        circuit(
            id = "cat-circuit-endurance-45",
            nom = "Endurance 45 min",
            niveau = Niveau.INTERMEDIAIRE,
            categorie = CategorieCircuit.ENDURANCE,
            resume = "45 min de Footing régulier",
            description = "Sortie longue fondamentale pour consolider le foncier et préparer un 10 km.",
            echauffement = listOf(etape("ech", 5 * 60, Allure.MARCHE)),
            corps = listOf(etape("c1", 45 * 60, Allure.FOOTING)),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),

        // ─── Confirmé ────────────────────────────────────────────────────────
        circuit(
            id = "cat-circuit-vma-2x8-30-30",
            nom = "VMA 2 × (8 × 30/30)",
            niveau = Niveau.CONFIRME,
            categorie = CategorieCircuit.FRACTIONNE_DOUX,
            resume = "2 séries de 8 × (30 s Vite / 30 s Footing)",
            description = "Deux blocs de VMA courte séparés par 3 min de récupération en footing pour un gros travail cardio.",
            echauffement = listOf(etape("ech", 12 * 60, Allure.FOOTING)),
            corps = listOf(
                bloc("corps-1", 8, etape("a1", 30, Allure.VITE), etape("r1", 30, Allure.FOOTING)),
                etape("recup", 3 * 60, Allure.FOOTING),
                bloc("corps-2", 8, etape("a2", 30, Allure.VITE), etape("r2", 30, Allure.FOOTING)),
            ),
            retourAuCalme = listOf(etape("ret", 6 * 60, Allure.FOOTING)),
        ),
        circuit(
            id = "cat-circuit-seuil-3x8",
            nom = "Seuil 3 × 8 min Tempo",
            niveau = Niveau.CONFIRME,
            categorie = CategorieCircuit.VARIATIONS,
            resume = "3 × (8 min Tempo / 2 min 30 Footing)",
            description = "Séance de référence 10 km : 24 minutes cumulées à allure seuil soutenue.",
            echauffement = listOf(etape("ech", 12 * 60, Allure.FOOTING)),
            corps = listOf(
                bloc("corps-1", 3, etape("c1", 8 * 60, Allure.TEMPO), etape("c2", 150, Allure.FOOTING)),
            ),
            retourAuCalme = listOf(etape("ret", 6 * 60, Allure.FOOTING)),
        ),
        circuit(
            id = "cat-circuit-fartlek-progressif",
            nom = "Fartlek progressif 45 min",
            niveau = Niveau.CONFIRME,
            categorie = CategorieCircuit.VARIATIONS,
            resume = "4 × (3 min Tempo / 1 min Vite / 2 min Footing)",
            description = "Enchaînement exigeant avec relance en fin de bloc Tempo pour habituer les jambes à finir fort.",
            echauffement = listOf(etape("ech", 12 * 60, Allure.FOOTING)),
            corps = listOf(
                bloc(
                    "corps-1",
                    repetitions = 4,
                    etape("c1", 3 * 60, Allure.TEMPO),
                    etape("c2", 60, Allure.VITE),
                    etape("c3", 2 * 60, Allure.FOOTING),
                ),
            ),
            retourAuCalme = listOf(etape("ret", 8 * 60, Allure.FOOTING)),
        ),
        circuit(
            id = "cat-circuit-sortie-longue-60",
            nom = "Sortie longue 60 min",
            niveau = Niveau.CONFIRME,
            categorie = CategorieCircuit.ENDURANCE,
            resume = "50 min Footing + 10 min Tempo final",
            description = "Une heure complète dont 10 minutes en finition Tempo pour travailler la résistance musculaire.",
            echauffement = listOf(etape("ech", 5 * 60, Allure.FOOTING)),
            corps = listOf(
                etape("c1", 45 * 60, Allure.FOOTING),
                etape("c2", 10 * 60, Allure.TEMPO),
            ),
            retourAuCalme = listOf(etape("ret", 5 * 60, Allure.MARCHE)),
        ),
    )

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
    // Programmes progressifs
    // ─────────────────────────────────────────────────────────────────────────

    private fun planPremiersPas(): PlanEntrainement {
        val pid = "cat-plan-premiers-pas"
        fun s(sem: Int, num: Int, titre: String, resume: String, conseil: String, corps: List<Element>): SeancePlan {
            val sid = "$pid-s$sem-$num"
            return SeancePlan(
                numero = num,
                titre = titre,
                resume = resume,
                conseil = conseil,
                seance = Seance(
                    id = sid,
                    nom = "Premiers pas · S$sem·$num",
                    echauffement = listOf(etape("$sid-ech", 5 * 60, Allure.MARCHE)),
                    corps = corps,
                    retourAuCalme = listOf(etape("$sid-ret", 5 * 60, Allure.MARCHE)),
                ),
            )
        }

        return PlanEntrainement(
            id = pid,
            nom = "Premiers pas : 0 → 15 min",
            niveau = Niveau.TRES_DEBUTANT,
            objectif = "Courir 15 minutes d'affilée sans s'essouffler",
            description = "Pensé pour démarrer de zéro ou reprendre après une longue pause. Chaque séance commence et finit par 5 min de marche.",
            frequence = "4 semaines · 3 séances / sem.",
            semaines = listOf(
                SemainePlan(
                    numero = 1,
                    titre = "Apprivoiser la foulée",
                    conseil = "Cours volontairement très lentement : l'objectif est d'habituer les jambes et le souffle.",
                    seances = listOf(
                        s(
                            1, 1, "Découverte douce",
                            "6 × (30 s Footing / 1 min 30 Marche)",
                            "Reste détendu sur les épaules, pas besoin d'aller vite.",
                            listOf(bloc("$pid-s1-1-b", 6, etape("$pid-s1-1-a", 30, Allure.FOOTING), etape("$pid-s1-1-r", 90, Allure.MARCHE))),
                        ),
                        s(
                            1, 2, "Une répétition de plus",
                            "7 × (30 s Footing / 1 min 30 Marche)",
                            "Profite pleinement des 1 min 30 de marche pour faire redescendre le souffle.",
                            listOf(bloc("$pid-s1-2-b", 7, etape("$pid-s1-2-a", 30, Allure.FOOTING), etape("$pid-s1-2-r", 90, Allure.MARCHE))),
                        ),
                        s(
                            1, 3, "Cap des 45 secondes",
                            "6 × (45 s Footing / 1 min 30 Marche)",
                            "Garde la même allure très douce sur les 15 secondes supplémentaires.",
                            listOf(bloc("$pid-s1-3-b", 6, etape("$pid-s1-3-a", 45, Allure.FOOTING), etape("$pid-s1-3-r", 90, Allure.MARCHE))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 2,
                    titre = "Tenir la minute",
                    conseil = "Tu dois pouvoir prononcer une courte phrase pendant les temps de footing.",
                    seances = listOf(
                        s(
                            2, 1, "Premières minutes",
                            "6 × (1 min Footing / 1 min 30 Marche)",
                            "Petite foulée rasante, sans taper fort au sol.",
                            listOf(bloc("$pid-s2-1-b", 6, etape("$pid-s2-1-a", 60, Allure.FOOTING), etape("$pid-s2-1-r", 90, Allure.MARCHE))),
                        ),
                        s(
                            2, 2, "Consolider la minute",
                            "7 × (1 min Footing / 1 min 30 Marche)",
                            "La régularité paie : reste à la même allure de la 1re à la 7e répétition.",
                            listOf(bloc("$pid-s2-2-b", 7, etape("$pid-s2-2-a", 60, Allure.FOOTING), etape("$pid-s2-2-r", 90, Allure.MARCHE))),
                        ),
                        s(
                            2, 3, "Équilibre 1 min 30 / 1 min 30",
                            "6 × (1 min 30 Footing / 1 min 30 Marche)",
                            "Autant de course que de marche : un vrai cap symbolique.",
                            listOf(bloc("$pid-s2-3-b", 6, etape("$pid-s2-3-a", 90, Allure.FOOTING), etape("$pid-s2-3-r", 90, Allure.MARCHE))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 3,
                    titre = "Allonger en douceur",
                    conseil = "Laisse toujours au moins un jour de repos entre deux sorties.",
                    seances = listOf(
                        s(
                            3, 1, "Blocs de 2 minutes",
                            "5 × (2 min Footing / 1 min 30 Marche)",
                            "Trouve un rythme confortable dès les 30 premières secondes.",
                            listOf(bloc("$pid-s3-1-b", 5, etape("$pid-s3-1-a", 120, Allure.FOOTING), etape("$pid-s3-1-r", 90, Allure.MARCHE))),
                        ),
                        s(
                            3, 2, "Blocs de 3 minutes",
                            "4 × (3 min Footing / 1 min 30 Marche)",
                            "Si le souffle monte trop vite, ralentis simplement la foulée.",
                            listOf(bloc("$pid-s3-2-b", 4, etape("$pid-s3-2-a", 180, Allure.FOOTING), etape("$pid-s3-2-r", 90, Allure.MARCHE))),
                        ),
                        s(
                            3, 3, "Trois fois 5 minutes",
                            "3 × (5 min Footing / 2 min Marche)",
                            "15 minutes de course cumulées : l'annonce de mi-étape t'aide à doser.",
                            listOf(bloc("$pid-s3-3-b", 3, etape("$pid-s3-3-a", 300, Allure.FOOTING), etape("$pid-s3-3-r", 120, Allure.MARCHE))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 4,
                    titre = "Cap des 15 minutes",
                    conseil = "Tu es prêt : pars prudemment, les 3 premières minutes servent toujours à se caler.",
                    seances = listOf(
                        s(
                            4, 1, "Deux fois 7 minutes",
                            "2 × (7 min Footing / 2 min Marche)",
                            "Reste bien relâché sur le deuxième bloc de 7 minutes.",
                            listOf(bloc("$pid-s4-1-b", 2, etape("$pid-s4-1-a", 420, Allure.FOOTING), etape("$pid-s4-1-r", 120, Allure.MARCHE))),
                        ),
                        s(
                            4, 2, "Dix minutes puis cinq",
                            "10 min Footing · 2 min Marche · 5 min Footing",
                            "Premier bloc de 10 minutes en continu, puis 5 minutes en contrôle.",
                            listOf(
                                etape("$pid-s4-2-1", 600, Allure.FOOTING),
                                etape("$pid-s4-2-2", 120, Allure.MARCHE),
                                etape("$pid-s4-2-3", 300, Allure.FOOTING),
                            ),
                        ),
                        s(
                            4, 3, "Défi 15 min en continu",
                            "15 min Footing sans pause",
                            "Départ très calme : savoure l'annonce de mi-étape, tu vas au bout.",
                            listOf(etape("$pid-s4-3-1", 15 * 60, Allure.FOOTING)),
                        ),
                    ),
                ),
            ),
        )
    }

    private fun planMarcheActive(): PlanEntrainement {
        val pid = "cat-plan-reprise-douce"
        fun s(sem: Int, num: Int, titre: String, resume: String, conseil: String, corps: List<Element>): SeancePlan {
            val sid = "$pid-s$sem-$num"
            return SeancePlan(
                numero = num,
                titre = titre,
                resume = resume,
                conseil = conseil,
                seance = Seance(
                    id = sid,
                    nom = "Reprise douce · S$sem·$num",
                    echauffement = listOf(etape("$sid-ech", 5 * 60, Allure.MARCHE)),
                    corps = corps,
                    retourAuCalme = listOf(etape("$sid-ret", 5 * 60, Allure.MARCHE)),
                ),
            )
        }

        return PlanEntrainement(
            id = pid,
            nom = "Marche active & réveil cardio",
            niveau = Niveau.TRES_DEBUTANT,
            objectif = "Prendre le rythme de 3 sorties de 20–25 min sans fatigue",
            description = "Un programme très accessible, idéal pour relancer la machine en douceur ou installer une routine régulière de 20 minutes.",
            frequence = "3 semaines · 3 séances / sem.",
            semaines = listOf(
                SemainePlan(
                    numero = 1,
                    titre = "Mise en route",
                    conseil = "Marche d'un bon pas, bras relâchés : la marche active fait déjà travailler le cardio.",
                    seances = listOf(
                        s(
                            1, 1, "Quatre petites relances",
                            "4 × (30 s Footing / 2 min Marche)",
                            "20 minutes tout rond, juste pour réveiller les appuis.",
                            listOf(bloc("$pid-s1-1-b", 4, etape("$pid-s1-1-a", 30, Allure.FOOTING), etape("$pid-s1-1-r", 120, Allure.MARCHE))),
                        ),
                        s(
                            1, 2, "Cinq relances calmes",
                            "5 × (30 s Footing / 2 min Marche)",
                            "Garde la respiration fluide sur chaque passage en footing.",
                            listOf(bloc("$pid-s1-2-b", 5, etape("$pid-s1-2-a", 30, Allure.FOOTING), etape("$pid-s1-2-r", 120, Allure.MARCHE))),
                        ),
                        s(
                            1, 3, "Six relances",
                            "6 × (30 s Footing / 1 min 45 Marche)",
                            "Récupération légèrement plus courte, même aisance.",
                            listOf(bloc("$pid-s1-3-b", 6, etape("$pid-s1-3-a", 30, Allure.FOOTING), etape("$pid-s1-3-r", 105, Allure.MARCHE))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 2,
                    titre = "Trouver son souffle",
                    conseil = "Si une sortie paraît un peu dure, n'hésite pas à la refaire une fois avant de passer à la suivante.",
                    seances = listOf(
                        s(
                            2, 1, "Passer à 45 secondes",
                            "5 × (45 s Footing / 1 min 45 Marche)",
                            "Foulée légère et régulière, sans forcer.",
                            listOf(bloc("$pid-s2-1-b", 5, etape("$pid-s2-1-a", 45, Allure.FOOTING), etape("$pid-s2-1-r", 105, Allure.MARCHE))),
                        ),
                        s(
                            2, 2, "Six fois 45 secondes",
                            "6 × (45 s Footing / 1 min 30 Marche)",
                            "Bien garder les épaules basses pendant le footing.",
                            listOf(bloc("$pid-s2-2-b", 6, etape("$pid-s2-2-a", 45, Allure.FOOTING), etape("$pid-s2-2-r", 90, Allure.MARCHE))),
                        ),
                        s(
                            2, 3, "Cinq fois 1 minute",
                            "5 × (1 min Footing / 1 min 30 Marche)",
                            "Tu atteins la minute complète, tranquillement.",
                            listOf(bloc("$pid-s2-3-b", 5, etape("$pid-s2-3-a", 60, Allure.FOOTING), etape("$pid-s2-3-r", 90, Allure.MARCHE))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 3,
                    titre = "Rythme régulier",
                    conseil = "À la fin de cette semaine, tu pourras enchaîner sur « Premiers pas » ou les circuits Très débutant.",
                    seances = listOf(
                        s(
                            3, 1, "Six fois 1 minute",
                            "6 × (1 min Footing / 1 min 15 Marche)",
                            "Enchaînement fluide et régulier.",
                            listOf(bloc("$pid-s3-1-b", 6, etape("$pid-s3-1-a", 60, Allure.FOOTING), etape("$pid-s3-1-r", 75, Allure.MARCHE))),
                        ),
                        s(
                            3, 2, "Cinq fois 1 min 30",
                            "5 × (1 min 30 Footing / 1 min 15 Marche)",
                            "Le temps de course dépasse maintenant le temps de marche.",
                            listOf(bloc("$pid-s3-2-b", 5, etape("$pid-s3-2-a", 90, Allure.FOOTING), etape("$pid-s3-2-r", 75, Allure.MARCHE))),
                        ),
                        s(
                            3, 3, "Quatre fois 2 minutes",
                            "4 × (2 min Footing / 1 min 30 Marche)",
                            "Belle sortie finale de 24 minutes pour valider l'habitude.",
                            listOf(bloc("$pid-s3-3-b", 4, etape("$pid-s3-3-a", 120, Allure.FOOTING), etape("$pid-s3-3-r", 90, Allure.MARCHE))),
                        ),
                    ),
                ),
            ),
        )
    }

    private fun planObjectif30Min(): PlanEntrainement {
        val pid = "cat-plan-objectif-30"
        fun s(sem: Int, num: Int, titre: String, resume: String, conseil: String, corps: List<Element>): SeancePlan {
            val sid = "$pid-s$sem-$num"
            return SeancePlan(
                numero = num,
                titre = titre,
                resume = resume,
                conseil = conseil,
                seance = Seance(
                    id = sid,
                    nom = "Objectif 30 min · S$sem·$num",
                    echauffement = listOf(etape("$sid-ech", 5 * 60, Allure.MARCHE)),
                    corps = corps,
                    retourAuCalme = listOf(etape("$sid-ret", 5 * 60, Allure.MARCHE)),
                ),
            )
        }

        return PlanEntrainement(
            id = pid,
            nom = "Objectif 30 minutes",
            niveau = Niveau.DEBUTANT,
            objectif = "Courir 30 minutes en continu en aisance respiratoire",
            description = "Le grand classique sur 6 semaines. Parfait si tu peux déjà courir quelques minutes ou après « Premiers pas ».",
            frequence = "6 semaines · 3 séances / sem.",
            semaines = listOf(
                SemainePlan(
                    numero = 1,
                    titre = "Bases d'alternance",
                    conseil = "Toutes les portions de footing se courent en aisance : jamais d'essoufflement brutal.",
                    seances = listOf(
                        s(
                            1, 1, "Six fois 2 minutes",
                            "6 × (2 min Footing / 1 min Marche)",
                            "Prends tes marques : 12 minutes courues au total.",
                            listOf(bloc("$pid-s1-1-b", 6, etape("$pid-s1-1-a", 120, Allure.FOOTING), etape("$pid-s1-1-r", 60, Allure.MARCHE))),
                        ),
                        s(
                            1, 2, "Cinq fois 3 minutes",
                            "5 × (3 min Footing / 1 min 30 Marche)",
                            "L'annonce de mi-étape tombe à 1 min 30 : idéal pour rester calé.",
                            listOf(bloc("$pid-s1-2-b", 5, etape("$pid-s1-2-a", 180, Allure.FOOTING), etape("$pid-s1-2-r", 90, Allure.MARCHE))),
                        ),
                        s(
                            1, 3, "Six fois 2 min 30",
                            "6 × (2 min 30 Footing / 1 min Marche)",
                            "Récupération plus courte : garde une foulée économe.",
                            listOf(bloc("$pid-s1-3-b", 6, etape("$pid-s1-3-a", 150, Allure.FOOTING), etape("$pid-s1-3-r", 60, Allure.MARCHE))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 2,
                    titre = "Blocs de 4 à 6 minutes",
                    conseil = "Pense à bien boire dans la journée et à espacer tes sorties d'au moins 48 h.",
                    seances = listOf(
                        s(
                            2, 1, "Quatre fois 4 minutes",
                            "4 × (4 min Footing / 1 min 30 Marche)",
                            "16 minutes de course : laisse le rythme se poser tout seul.",
                            listOf(bloc("$pid-s2-1-b", 4, etape("$pid-s2-1-a", 240, Allure.FOOTING), etape("$pid-s2-1-r", 90, Allure.MARCHE))),
                        ),
                        s(
                            2, 2, "Quatre fois 5 minutes",
                            "4 × (5 min Footing / 1 min 30 Marche)",
                            "20 minutes de course cumulées, bien réparties.",
                            listOf(bloc("$pid-s2-2-b", 4, etape("$pid-s2-2-a", 300, Allure.FOOTING), etape("$pid-s2-2-r", 90, Allure.MARCHE))),
                        ),
                        s(
                            2, 3, "Trois fois 6 minutes",
                            "3 × (6 min Footing / 2 min Marche)",
                            "Trois beaux blocs pour habituer le corps à courir plus longtemps.",
                            listOf(bloc("$pid-s2-3-b", 3, etape("$pid-s2-3-a", 360, Allure.FOOTING), etape("$pid-s2-3-r", 120, Allure.MARCHE))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 3,
                    titre = "Passer les 10 minutes",
                    conseil = "Les 5 premières minutes semblent souvent les plus lourdes : ensuite le second souffle arrive.",
                    seances = listOf(
                        s(
                            3, 1, "Trois fois 7 minutes",
                            "3 × (7 min Footing / 2 min Marche)",
                            "Reste calme dans les 2 premières minutes de chaque bloc.",
                            listOf(bloc("$pid-s3-1-b", 3, etape("$pid-s3-1-a", 420, Allure.FOOTING), etape("$pid-s3-1-r", 120, Allure.MARCHE))),
                        ),
                        s(
                            3, 2, "Trois fois 8 minutes",
                            "3 × (8 min Footing / 2 min Marche)",
                            "24 minutes de course cumulées : gros jalon d'endurance.",
                            listOf(bloc("$pid-s3-2-b", 3, etape("$pid-s3-2-a", 480, Allure.FOOTING), etape("$pid-s3-2-r", 120, Allure.MARCHE))),
                        ),
                        s(
                            3, 3, "Deux fois 10 minutes",
                            "2 × (10 min Footing / 2 min Marche)",
                            "Le cap des 10 minutes d'affilée, deux fois avec 2 min de marche.",
                            listOf(bloc("$pid-s3-3-b", 2, etape("$pid-s3-3-a", 600, Allure.FOOTING), etape("$pid-s3-3-r", 120, Allure.MARCHE))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 4,
                    titre = "Enchaîner plus long",
                    conseil = "L'endurance se construit en allant doucement : résiste à l'envie d'accélérer.",
                    seances = listOf(
                        s(
                            4, 1, "Deux fois 12 minutes",
                            "2 × (12 min Footing / 2 min Marche)",
                            "Régularité absolue sur les deux moitiés.",
                            listOf(bloc("$pid-s4-1-b", 2, etape("$pid-s4-1-a", 720, Allure.FOOTING), etape("$pid-s4-1-r", 120, Allure.MARCHE))),
                        ),
                        s(
                            4, 2, "Douze puis dix minutes",
                            "12 min Footing · 2 min Marche · 10 min Footing",
                            "Sortie un peu plus légère pour bien assimiler.",
                            listOf(
                                etape("$pid-s4-2-1", 720, Allure.FOOTING),
                                etape("$pid-s4-2-2", 120, Allure.MARCHE),
                                etape("$pid-s4-2-3", 600, Allure.FOOTING),
                            ),
                        ),
                        s(
                            4, 3, "Quinze puis dix minutes",
                            "15 min Footing · 2 min Marche · 10 min Footing",
                            "Tu atteins 25 minutes courues dont un quart d'heure d'un bloc.",
                            listOf(
                                etape("$pid-s4-3-1", 900, Allure.FOOTING),
                                etape("$pid-s4-3-2", 120, Allure.MARCHE),
                                etape("$pid-s4-3-3", 600, Allure.FOOTING),
                            ),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 5,
                    titre = "Dernière ligne droite",
                    conseil = "Tu es tout près du but : écoute ton corps et garde une allure très souple.",
                    seances = listOf(
                        s(
                            5, 1, "Deux fois 14 minutes",
                            "2 × (14 min Footing / 2 min Marche)",
                            "28 minutes de course au total, en deux moitiés égales.",
                            listOf(bloc("$pid-s5-1-b", 2, etape("$pid-s5-1-a", 840, Allure.FOOTING), etape("$pid-s5-1-r", 120, Allure.MARCHE))),
                        ),
                        s(
                            5, 2, "Dix-huit puis huit minutes",
                            "18 min Footing · 2 min Marche · 8 min Footing",
                            "On allonge le premier bloc en douceur.",
                            listOf(
                                etape("$pid-s5-2-1", 1080, Allure.FOOTING),
                                etape("$pid-s5-2-2", 120, Allure.MARCHE),
                                etape("$pid-s5-2-3", 480, Allure.FOOTING),
                            ),
                        ),
                        s(
                            5, 3, "Vingt-deux puis six minutes",
                            "22 min Footing · 2 min Marche · 6 min Footing",
                            "Dernière répétition générale avant la semaine finale.",
                            listOf(
                                etape("$pid-s5-3-1", 1320, Allure.FOOTING),
                                etape("$pid-s5-3-2", 120, Allure.MARCHE),
                                etape("$pid-s5-3-3", 360, Allure.FOOTING),
                            ),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 6,
                    titre = "Cap des 30 minutes",
                    conseil = "Une séance d'affûtage cool au milieu de semaine, puis le grand jour des 30 minutes !",
                    seances = listOf(
                        s(
                            6, 1, "Vingt-cinq minutes en continu",
                            "25 min Footing sans pause",
                            "Reste tranquille au départ pour finir fort dans la tête.",
                            listOf(etape("$pid-s6-1-1", 25 * 60, Allure.FOOTING)),
                        ),
                        s(
                            6, 2, "Relâchement 20 minutes",
                            "20 min Footing très cool",
                            "Sortie plaisir pour arriver frais sur la dernière séance.",
                            listOf(etape("$pid-s6-2-1", 20 * 60, Allure.FOOTING)),
                        ),
                        s(
                            6, 3, "Défi 30 min en continu",
                            "30 min Footing sans pause",
                            "Pars doucement, profite de l'annonce à 15 min : l'objectif est dans la poche !",
                            listOf(etape("$pid-s6-3-1", 30 * 60, Allure.FOOTING)),
                        ),
                    ),
                ),
            ),
        )
    }

    private fun planFractionneDoux(): PlanEntrainement {
        val pid = "cat-plan-fractionne-doux"
        fun s(
            sem: Int,
            num: Int,
            titre: String,
            resume: String,
            conseil: String,
            echauffement: List<Element>,
            corps: List<Element>,
        ): SeancePlan {
            val sid = "$pid-s$sem-$num"
            return SeancePlan(
                numero = num,
                titre = titre,
                resume = resume,
                conseil = conseil,
                seance = Seance(
                    id = sid,
                    nom = "Fractionné doux · S$sem·$num",
                    echauffement = echauffement,
                    corps = corps,
                    retourAuCalme = listOf(etape("$sid-ret", 5 * 60, Allure.MARCHE)),
                ),
            )
        }

        return PlanEntrainement(
            id = pid,
            nom = "Découvrir le fractionné doux",
            niveau = Niveau.DEBUTANT,
            objectif = "Apprivoiser les allures Tempo et Vite sans se griller",
            description = "Pour ceux qui courent déjà 20 à 30 min et veulent mettre du rythme dans leurs sorties, en alternant une séance d'endurance au milieu de chaque semaine.",
            frequence = "4 semaines · 3 séances / sem.",
            semaines = listOf(
                SemainePlan(
                    numero = 1,
                    titre = "Éveiller les jambes",
                    conseil = "On commence par l'allure Tempo (dynamique mais contrôlée), pas à fond.",
                    seances = listOf(
                        s(
                            1, 1, "Relances Tempo 30 s",
                            "6 × (30 s Tempo / 1 min Footing)",
                            "Accélère légèrement et proprement, sans sprinter.",
                            listOf(etape("$pid-s1-1-ech", 8 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s1-1-b", 6, etape("$pid-s1-1-a", 30, Allure.TEMPO), etape("$pid-s1-1-r", 60, Allure.FOOTING))),
                        ),
                        s(
                            1, 2, "Endurance cool",
                            "22 min Footing en continu",
                            "Séance de récupération active : allure 100 % confortable.",
                            listOf(etape("$pid-s1-2-ech", 5 * 60, Allure.MARCHE)),
                            listOf(etape("$pid-s1-2-c", 22 * 60, Allure.FOOTING)),
                        ),
                        s(
                            1, 3, "Huit relances Tempo",
                            "8 × (30 s Tempo / 1 min Marche)",
                            "Profite de la minute de marche pour repartir propre à chaque répétition.",
                            listOf(etape("$pid-s1-3-ech", 8 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s1-3-b", 8, etape("$pid-s1-3-a", 30, Allure.TEMPO), etape("$pid-s1-3-r", 60, Allure.MARCHE))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 2,
                    titre = "Premiers 30 s Vite & Tempo",
                    conseil = "L'allure Vite doit rester tenable de la 1re jusqu'à la dernière répétition.",
                    seances = listOf(
                        s(
                            2, 1, "Huit fois 30 s / 45 s",
                            "8 × (30 s Vite / 45 s Marche)",
                            "Découverte de l'allure Vite avec 45 s de récupération.",
                            listOf(etape("$pid-s2-1-ech", 8 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s2-1-b", 8, etape("$pid-s2-1-a", 30, Allure.VITE), etape("$pid-s2-1-r", 45, Allure.MARCHE))),
                        ),
                        s(
                            2, 2, "Endurance fondamentale",
                            "25 min Footing en continu",
                            "On entretient la base aérobie tout en douceur.",
                            listOf(etape("$pid-s2-2-ech", 5 * 60, Allure.MARCHE)),
                            listOf(etape("$pid-s2-2-c", 25 * 60, Allure.FOOTING)),
                        ),
                        s(
                            2, 3, "Trois blocs Tempo",
                            "3 × (3 min Tempo / 2 min Footing)",
                            "Allure régulière et soutenue sur 3 minutes, sans crispation.",
                            listOf(etape("$pid-s2-3-ech", 8 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s2-3-b", 3, etape("$pid-s2-3-a", 180, Allure.TEMPO), etape("$pid-s2-3-r", 120, Allure.FOOTING))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 3,
                    titre = "Jouer avec les allures",
                    conseil = "Écoute bien les sons d'allure et les 3 bips du décompte pour anticiper les relances.",
                    seances = listOf(
                        s(
                            3, 1, "Classique 10 × 30/30",
                            "10 × (30 s Vite / 30 s Marche)",
                            "Ne pars pas trop vite sur les 3 premières : garde du jus pour la fin.",
                            listOf(etape("$pid-s3-1-ech", 10 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s3-1-b", 10, etape("$pid-s3-1-a", 30, Allure.VITE), etape("$pid-s3-1-r", 30, Allure.MARCHE))),
                        ),
                        s(
                            3, 2, "Sortie longue cool",
                            "28 min Footing en continu",
                            "Reste très souple pour bien assimiler le 30/30.",
                            listOf(etape("$pid-s3-2-ech", 5 * 60, Allure.MARCHE)),
                            listOf(etape("$pid-s3-2-c", 28 * 60, Allure.FOOTING)),
                        ),
                        s(
                            3, 3, "Fartlek 4 × 2 min",
                            "4 × (2 min Tempo / 1 min 30 Footing)",
                            "Transitions propres entre Tempo et Footing sans marcher.",
                            listOf(etape("$pid-s3-3-ech", 8 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s3-3-b", 4, etape("$pid-s3-3-a", 120, Allure.TEMPO), etape("$pid-s3-3-r", 90, Allure.FOOTING))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 4,
                    titre = "Premières séries d'une minute",
                    conseil = "Bravo ! À l'issue de cette semaine, tu maîtrises les bases du fractionné.",
                    seances = listOf(
                        s(
                            4, 1, "Six fois 1 min (récup. 1 min 30)",
                            "6 × (1 min Vite / 1 min 30 Marche)",
                            "Apprends à doser une minute complète à allure Vite.",
                            listOf(etape("$pid-s4-1-ech", 10 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s4-1-b", 6, etape("$pid-s4-1-a", 60, Allure.VITE), etape("$pid-s4-1-r", 90, Allure.MARCHE))),
                        ),
                        s(
                            4, 2, "Endurance 25 minutes",
                            "25 min Footing en continu",
                            "Jambes légères avant la séance finale.",
                            listOf(etape("$pid-s4-2-ech", 5 * 60, Allure.MARCHE)),
                            listOf(etape("$pid-s4-2-c", 25 * 60, Allure.FOOTING)),
                        ),
                        s(
                            4, 3, "Défi 6 × 1 min / 1 min",
                            "6 × (1 min Vite / 1 min Marche)",
                            "Régularité du premier au sixième passage : belle séance complète !",
                            listOf(etape("$pid-s4-3-ech", 10 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s4-3-b", 6, etape("$pid-s4-3-a", 60, Allure.VITE), etape("$pid-s4-3-r", 60, Allure.MARCHE))),
                        ),
                    ),
                ),
            ),
        )
    }

    private fun planObjectif45Min(): PlanEntrainement {
        val pid = "cat-plan-objectif-45"
        fun s(sem: Int, num: Int, titre: String, resume: String, conseil: String, ech: List<Element>, corps: List<Element>): SeancePlan {
            val sid = "$pid-s$sem-$num"
            return SeancePlan(
                numero = num,
                titre = titre,
                resume = resume,
                conseil = conseil,
                seance = Seance(
                    id = sid,
                    nom = "Objectif 45 min · S$sem·$num",
                    echauffement = ech,
                    corps = corps,
                    retourAuCalme = listOf(etape("$sid-ret", 5 * 60, Allure.MARCHE)),
                ),
            )
        }

        return PlanEntrainement(
            id = pid,
            nom = "Objectif 45 min / 10 km",
            niveau = Niveau.INTERMEDIAIRE,
            objectif = "Courir 45 à 50 minutes à l'aise et structurer sa semaine",
            description = "Pensé pour passer un cap après les 30 minutes : 1 séance de rythme, 1 séance Tempo et 1 sortie longue par semaine.",
            frequence = "4 semaines · 3 séances / sem.",
            semaines = listOf(
                SemainePlan(
                    numero = 1,
                    titre = "Installer le volume",
                    conseil = "Garde la sortie longue 100 % en aisance : c'est elle qui te fait progresser.",
                    seances = listOf(
                        s(
                            1, 1, "Relances 8 × 1 min",
                            "8 × (1 min Vite / 1 min Footing)",
                            "Récupération active en footing très léger plutôt qu'en marchant.",
                            listOf(etape("$pid-s1-1-ech", 10 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s1-1-b", 8, etape("$pid-s1-1-a", 60, Allure.VITE), etape("$pid-s1-1-r", 60, Allure.FOOTING))),
                        ),
                        s(
                            1, 2, "Tempo 2 × 6 min",
                            "2 × (6 min Tempo / 2 min Footing)",
                            "Allure soutenue mais régulière sur les deux blocs.",
                            listOf(etape("$pid-s1-2-ech", 10 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s1-2-b", 2, etape("$pid-s1-2-a", 360, Allure.TEMPO), etape("$pid-s1-2-r", 120, Allure.FOOTING))),
                        ),
                        s(
                            1, 3, "Sortie longue 35 min",
                            "35 min Footing continu",
                            "Allure confortable du début à la fin.",
                            listOf(etape("$pid-s1-3-ech", 5 * 60, Allure.MARCHE)),
                            listOf(etape("$pid-s1-3-c", 35 * 60, Allure.FOOTING)),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 2,
                    titre = "Allonger le Tempo",
                    conseil = "Reste fluide sur les appuis lors des passages en allure Tempo.",
                    seances = listOf(
                        s(
                            2, 1, "Dix fois 45/45 actif",
                            "10 × (45 s Vite / 45 s Footing)",
                            "Rythme vif et constant sur les 10 répétitions.",
                            listOf(etape("$pid-s2-1-ech", 10 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s2-1-b", 10, etape("$pid-s2-1-a", 45, Allure.VITE), etape("$pid-s2-1-r", 45, Allure.FOOTING))),
                        ),
                        s(
                            2, 2, "Tempo 2 × 8 min",
                            "2 × (8 min Tempo / 2 min 30 Footing)",
                            "Ne pars pas trop vite sur les 2 premières minutes de chaque bloc.",
                            listOf(etape("$pid-s2-2-ech", 10 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s2-2-b", 2, etape("$pid-s2-2-a", 480, Allure.TEMPO), etape("$pid-s2-2-r", 150, Allure.FOOTING))),
                        ),
                        s(
                            2, 3, "Sortie longue 40 min",
                            "40 min Footing continu",
                            "Tu franchis les 40 minutes en contrôle total.",
                            listOf(etape("$pid-s2-3-ech", 5 * 60, Allure.MARCHE)),
                            listOf(etape("$pid-s2-3-c", 40 * 60, Allure.FOOTING)),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 3,
                    titre = "Monter en puissance",
                    conseil = "C'est la semaine la plus dense du cycle : dors bien et bois suffisamment.",
                    seances = listOf(
                        s(
                            3, 1, "Blocs de 2 min Vite",
                            "5 × (2 min Vite / 1 min 30 Footing)",
                            "Apprends à doser une accélération de 2 minutes complètes.",
                            listOf(etape("$pid-s3-1-ech", 10 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s3-1-b", 5, etape("$pid-s3-1-a", 120, Allure.VITE), etape("$pid-s3-1-r", 90, Allure.FOOTING))),
                        ),
                        s(
                            3, 2, "Seuil continu 15 min",
                            "15 min Tempo continu",
                            "Un quart d'heure régulier : laisse l'annonce de mi-étape te guider.",
                            listOf(etape("$pid-s3-2-ech", 10 * 60, Allure.FOOTING)),
                            listOf(etape("$pid-s3-2-c", 15 * 60, Allure.TEMPO)),
                        ),
                        s(
                            3, 3, "Sortie longue 45 min",
                            "45 min Footing continu",
                            "Objectif 45 minutes atteint pour la première fois !",
                            listOf(etape("$pid-s3-3-ech", 5 * 60, Allure.MARCHE)),
                            listOf(etape("$pid-s3-3-c", 45 * 60, Allure.FOOTING)),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 4,
                    titre = "Consolider & savourer",
                    conseil = "Semaine d'assimilation avant le défi final de 50 minutes.",
                    seances = listOf(
                        s(
                            4, 1, "Rappel 8 × 30/30",
                            "8 × (30 s Vite / 30 s Footing)",
                            "Séance courte et tonique pour garder de la fraîcheur.",
                            listOf(etape("$pid-s4-1-ech", 10 * 60, Allure.FOOTING)),
                            listOf(bloc("$pid-s4-1-b", 8, etape("$pid-s4-1-a", 30, Allure.VITE), etape("$pid-s4-1-r", 30, Allure.FOOTING))),
                        ),
                        s(
                            4, 2, "Footing relâché 30 min",
                            "30 min Footing très cool",
                            "Jambes légères pour préparer la grande sortie.",
                            listOf(etape("$pid-s4-2-ech", 5 * 60, Allure.MARCHE)),
                            listOf(etape("$pid-s4-2-c", 30 * 60, Allure.FOOTING)),
                        ),
                        s(
                            4, 3, "Défi 50 min (finish Tempo)",
                            "40 min Footing + 10 min Tempo",
                            "Départ calme puis finish soutenu : tu valides le cap des 10 km !",
                            listOf(etape("$pid-s4-3-ech", 5 * 60, Allure.MARCHE)),
                            listOf(etape("$pid-s4-3-1", 40 * 60, Allure.FOOTING), etape("$pid-s4-3-2", 10 * 60, Allure.TEMPO)),
                        ),
                    ),
                ),
            ),
        )
    }

    private fun planVitesse5Km(): PlanEntrainement {
        val pid = "cat-plan-vitesse-5k"
        fun s(sem: Int, num: Int, titre: String, resume: String, conseil: String, corps: List<Element>): SeancePlan {
            val sid = "$pid-s$sem-$num"
            return SeancePlan(
                numero = num,
                titre = titre,
                resume = resume,
                conseil = conseil,
                seance = Seance(
                    id = sid,
                    nom = "Vitesse 5 km · S$sem·$num",
                    echauffement = listOf(etape("$sid-ech", 10 * 60, Allure.FOOTING)),
                    corps = corps,
                    retourAuCalme = listOf(etape("$sid-ret", 5 * 60, Allure.FOOTING)),
                ),
            )
        }

        return PlanEntrainement(
            id = pid,
            nom = "Gagner en vitesse (5 km)",
            niveau = Niveau.INTERMEDIAIRE,
            objectif = "Améliorer son chrono et son aisance à haute allure",
            description = "Un cycle dynamique de 4 semaines mêlant VMA, allure spécifique Tempo/Vite et récupération active.",
            frequence = "4 semaines · 3 séances / sem.",
            semaines = listOf(
                SemainePlan(
                    numero = 1,
                    titre = "Relances courtes",
                    conseil = "Travaille la fréquence de pas plutôt que d'allonger démesurément la foulée.",
                    seances = listOf(
                        s(
                            1, 1, "Douze fois 30/30",
                            "12 × (30 s Vite / 30 s Footing)",
                            "Reste relâché dans les bras et le visage.",
                            listOf(bloc("$pid-s1-1-b", 12, etape("$pid-s1-1-a", 30, Allure.VITE), etape("$pid-s1-1-r", 30, Allure.FOOTING))),
                        ),
                        s(
                            1, 2, "Endurance 30 min",
                            "30 min Footing souple",
                            "Indispensable entre deux séances rapides.",
                            listOf(etape("$pid-s1-2-c", 30 * 60, Allure.FOOTING)),
                        ),
                        s(
                            1, 3, "Quatre fois 4 min Tempo",
                            "4 × (4 min Tempo / 2 min Footing)",
                            "Allure soutenue et très régulière.",
                            listOf(bloc("$pid-s1-3-b", 4, etape("$pid-s1-3-a", 240, Allure.TEMPO), etape("$pid-s1-3-r", 120, Allure.FOOTING))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 2,
                    titre = "Allure spécifique",
                    conseil = "Reste maître de ta respiration pendant les blocs de 1 min 30.",
                    seances = listOf(
                        s(
                            2, 1, "Huit fois 1 min 30 Vite",
                            "8 × (1 min 30 Vite / 1 min Footing)",
                            "Ne pars pas en sprint sur les 2 premières répétitions.",
                            listOf(bloc("$pid-s2-1-b", 8, etape("$pid-s2-1-a", 90, Allure.VITE), etape("$pid-s2-1-r", 60, Allure.FOOTING))),
                        ),
                        s(
                            2, 2, "Endurance 35 min",
                            "35 min Footing cool",
                            "Récupération active tout en souplesse.",
                            listOf(etape("$pid-s2-2-c", 35 * 60, Allure.FOOTING)),
                        ),
                        s(
                            2, 3, "Pyramide rapide",
                            "1 min · 2 min · 3 min · 2 min · 1 min",
                            "Accélère proprement sur la redescente.",
                            listOf(
                                etape("$pid-s2-3-1", 60, Allure.VITE),
                                etape("$pid-s2-3-2", 60, Allure.FOOTING),
                                etape("$pid-s2-3-3", 120, Allure.VITE),
                                etape("$pid-s2-3-4", 90, Allure.FOOTING),
                                etape("$pid-s2-3-5", 180, Allure.TEMPO),
                                etape("$pid-s2-3-6", 90, Allure.FOOTING),
                                etape("$pid-s2-3-7", 120, Allure.VITE),
                                etape("$pid-s2-3-8", 60, Allure.FOOTING),
                                etape("$pid-s2-3-9", 60, Allure.VITE),
                            ),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 3,
                    titre = "Pic d'intensité",
                    conseil = "Reste attentif aux signaux de fatigue et privilégie la qualité.",
                    seances = listOf(
                        s(
                            3, 1, "Six fois 2 min Vite",
                            "6 × (2 min Vite / 1 min 15 Footing)",
                            "Gros travail de résistance à haute vitesse.",
                            listOf(bloc("$pid-s3-1-b", 6, etape("$pid-s3-1-a", 120, Allure.VITE), etape("$pid-s3-1-r", 75, Allure.FOOTING))),
                        ),
                        s(
                            3, 2, "Endurance 35 min",
                            "35 min Footing calme",
                            "Bien récupérer pour la séance seuil.",
                            listOf(etape("$pid-s3-2-c", 35 * 60, Allure.FOOTING)),
                        ),
                        s(
                            3, 3, "Trois fois 6 min Tempo",
                            "3 × (6 min Tempo / 2 min Footing)",
                            "Tenu et régulier sur les 18 minutes de Tempo.",
                            listOf(bloc("$pid-s3-3-b", 3, etape("$pid-s3-3-a", 360, Allure.TEMPO), etape("$pid-s3-3-r", 120, Allure.FOOTING))),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 4,
                    titre = "Affûtage & test",
                    conseil = "Volume réduit pour arriver frais sur le chrono final.",
                    seances = listOf(
                        s(
                            4, 1, "Six relances 30 s",
                            "6 × (30 s Vite / 1 min Footing)",
                            "Juste de quoi garder de la tonicité sans fatigue.",
                            listOf(bloc("$pid-s4-1-b", 6, etape("$pid-s4-1-a", 30, Allure.VITE), etape("$pid-s4-1-r", 60, Allure.FOOTING))),
                        ),
                        s(
                            4, 2, "Footing léger 20 min",
                            "20 min Footing très cool",
                            "Détente musculaire complète.",
                            listOf(etape("$pid-s4-2-c", 20 * 60, Allure.FOOTING)),
                        ),
                        s(
                            4, 3, "Test 20 min soutenu",
                            "15 min Tempo + 5 min Vite",
                            "Départ maîtrisé, puis lâche tout sur les 5 dernières minutes !",
                            listOf(etape("$pid-s4-3-1", 15 * 60, Allure.TEMPO), etape("$pid-s4-3-2", 5 * 60, Allure.VITE)),
                        ),
                    ),
                ),
            ),
        )
    }

    private fun planConfirmeVma(): PlanEntrainement {
        val pid = "cat-plan-confirme-vma"
        fun s(sem: Int, num: Int, titre: String, resume: String, conseil: String, corps: List<Element>): SeancePlan {
            val sid = "$pid-s$sem-$num"
            return SeancePlan(
                numero = num,
                titre = titre,
                resume = resume,
                conseil = conseil,
                seance = Seance(
                    id = sid,
                    nom = "Confirmé VMA · S$sem·$num",
                    echauffement = listOf(etape("$sid-ech", 12 * 60, Allure.FOOTING)),
                    corps = corps,
                    retourAuCalme = listOf(etape("$sid-ret", 6 * 60, Allure.FOOTING)),
                ),
            )
        }

        return PlanEntrainement(
            id = pid,
            nom = "Endurance & VMA avancée",
            niveau = Niveau.CONFIRME,
            objectif = "Soutenir 4 sorties/semaine entre VMA, seuil et sorties longues",
            description = "Pour les coureurs déjà réguliers à 45 min+ qui cherchent un vrai cycle structuré de performance.",
            frequence = "4 semaines · 4 séances / sem.",
            semaines = listOf(
                SemainePlan(
                    numero = 1,
                    titre = "Fondations rapides",
                    conseil = "Respecte bien les deux séances en endurance fondamentale pour encaisser le volume.",
                    seances = listOf(
                        s(
                            1, 1, "VMA 2 × (8 × 30/30)",
                            "2 séries de 8 × (30 s Vite / 30 s Footing)",
                            "3 min de footing léger entre les deux séries.",
                            listOf(
                                bloc("$pid-s1-1-b1", 8, etape("$pid-s1-1-a1", 30, Allure.VITE), etape("$pid-s1-1-r1", 30, Allure.FOOTING)),
                                etape("$pid-s1-1-rec", 180, Allure.FOOTING),
                                bloc("$pid-s1-1-b2", 8, etape("$pid-s1-1-a2", 30, Allure.VITE), etape("$pid-s1-1-r2", 30, Allure.FOOTING)),
                            ),
                        ),
                        s(
                            1, 2, "Endurance 35 min",
                            "35 min Footing régulier",
                            "Récupération active sans forcer.",
                            listOf(etape("$pid-s1-2-c", 35 * 60, Allure.FOOTING)),
                        ),
                        s(
                            1, 3, "Seuil 3 × 7 min Tempo",
                            "3 × (7 min Tempo / 2 min Footing)",
                            "Reste calé à ton allure seuil sans dériver.",
                            listOf(bloc("$pid-s1-3-b", 3, etape("$pid-s1-3-a", 420, Allure.TEMPO), etape("$pid-s1-3-r", 120, Allure.FOOTING))),
                        ),
                        s(
                            1, 4, "Sortie longue 50 min",
                            "50 min Footing continu",
                            "Foncier pur en aisance respiratoire.",
                            listOf(etape("$pid-s1-4-c", 50 * 60, Allure.FOOTING)),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 2,
                    titre = "VMA moyenne & seuil",
                    conseil = "Contrôle bien les premières répétitions de 1 min 30.",
                    seances = listOf(
                        s(
                            2, 1, "Dix fois 1 min 30 Vite",
                            "10 × (1 min 30 Vite / 1 min Footing)",
                            "15 minutes cumulées d'effort intense : belle régularité.",
                            listOf(bloc("$pid-s2-1-b", 10, etape("$pid-s2-1-a", 90, Allure.VITE), etape("$pid-s2-1-r", 60, Allure.FOOTING))),
                        ),
                        s(
                            2, 2, "Endurance 40 min",
                            "40 min Footing souple",
                            "Foulée relâchée.",
                            listOf(etape("$pid-s2-2-c", 40 * 60, Allure.FOOTING)),
                        ),
                        s(
                            2, 3, "Seuil 2 × 12 min Tempo",
                            "2 × (12 min Tempo / 3 min Footing)",
                            "24 minutes au seuil : grosse séance 10 km.",
                            listOf(bloc("$pid-s2-3-b", 2, etape("$pid-s2-3-a", 720, Allure.TEMPO), etape("$pid-s2-3-r", 180, Allure.FOOTING))),
                        ),
                        s(
                            2, 4, "Sortie longue 55 min",
                            "45 min Footing + 10 min Tempo",
                            "Finition rythmée sur jambes fatiguées.",
                            listOf(etape("$pid-s2-4-1", 45 * 60, Allure.FOOTING), etape("$pid-s2-4-2", 10 * 60, Allure.TEMPO)),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 3,
                    titre = "Semaine pic",
                    conseil = "Point culminant du cycle : privilégie le sommeil et l'hydratation.",
                    seances = listOf(
                        s(
                            3, 1, "Huit fois 2 min Vite",
                            "8 × (2 min Vite / 1 min 15 Footing)",
                            "Allure engagée mais tenue jusqu'au 8e passage.",
                            listOf(bloc("$pid-s3-1-b", 8, etape("$pid-s3-1-a", 120, Allure.VITE), etape("$pid-s3-1-r", 75, Allure.FOOTING))),
                        ),
                        s(
                            3, 2, "Endurance 40 min",
                            "40 min Footing cool",
                            "Assimilation pure.",
                            listOf(etape("$pid-s3-2-c", 40 * 60, Allure.FOOTING)),
                        ),
                        s(
                            3, 3, "Fartlek 5 × (3 min + 1 min)",
                            "5 × (3 min Tempo / 1 min Vite / 2 min Footing)",
                            "Relance franche sur chaque minute Vite.",
                            listOf(bloc("$pid-s3-3-b", 5, etape("$pid-s3-3-a", 180, Allure.TEMPO), etape("$pid-s3-3-v", 60, Allure.VITE), etape("$pid-s3-3-r", 120, Allure.FOOTING))),
                        ),
                        s(
                            3, 4, "Sortie longue 60 min",
                            "60 min Footing continu",
                            "Une heure pleine en endurance fondamentale.",
                            listOf(etape("$pid-s3-4-c", 60 * 60, Allure.FOOTING)),
                        ),
                    ),
                ),
                SemainePlan(
                    numero = 4,
                    titre = "Assimilation & test",
                    conseil = "Charge allégée pour récolter les gains du mois.",
                    seances = listOf(
                        s(
                            4, 1, "Relances 8 × 20 s Sprint",
                            "8 × (20 s Sprint / 1 min 40 Footing)",
                            "Vitesse pure et fraîcheur neuromusculaire.",
                            listOf(bloc("$pid-s4-1-b", 8, etape("$pid-s4-1-a", 20, Allure.SPRINT), etape("$pid-s4-1-r", 100, Allure.FOOTING))),
                        ),
                        s(
                            4, 2, "Footing léger 30 min",
                            "30 min Footing cool",
                            "Zéro tension.",
                            listOf(etape("$pid-s4-2-c", 30 * 60, Allure.FOOTING)),
                        ),
                        s(
                            4, 3, "Rappel Tempo 2 × 5 min",
                            "2 × (5 min Tempo / 2 min Footing)",
                            "Mise en rythme sans fatigue.",
                            listOf(bloc("$pid-s4-3-b", 2, etape("$pid-s4-3-a", 300, Allure.TEMPO), etape("$pid-s4-3-r", 120, Allure.FOOTING))),
                        ),
                        s(
                            4, 4, "Défi 30 min au seuil",
                            "25 min Tempo + 5 min Vite",
                            "Donne la mesure de ta progression sur 30 minutes engagées !",
                            listOf(etape("$pid-s4-4-1", 25 * 60, Allure.TEMPO), etape("$pid-s4-4-2", 5 * 60, Allure.VITE)),
                        ),
                    ),
                ),
            ),
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Petits constructeurs déterministes (identifiants stables)
    // ─────────────────────────────────────────────────────────────────────────

    private fun etape(id: String, dureeSecondes: Int, allure: Allure) =
        Etape(id = id, dureeSecondes = dureeSecondes, allure = allure)

    private fun bloc(id: String, repetitions: Int, vararg etapes: Etape) =
        Bloc(id = id, repetitions = repetitions, etapes = etapes.toList())

    private fun circuit(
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
