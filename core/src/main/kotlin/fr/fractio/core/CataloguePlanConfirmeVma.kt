package fr.fractio.core

internal fun Catalogue.planConfirmeVma(): PlanEntrainement {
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
