package fr.fractio.core

internal fun Catalogue.planFractionneDoux(): PlanEntrainement {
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
