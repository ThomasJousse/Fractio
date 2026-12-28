package fr.fractio.core

internal fun Catalogue.planPremiersPas(): PlanEntrainement {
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

internal fun Catalogue.planMarcheActive(): PlanEntrainement {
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
