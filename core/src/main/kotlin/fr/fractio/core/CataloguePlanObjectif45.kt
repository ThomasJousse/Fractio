package fr.fractio.core

internal fun Catalogue.planObjectif45Min(): PlanEntrainement {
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
