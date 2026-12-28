package fr.fractio.core

internal fun Catalogue.planObjectif30Min(): PlanEntrainement {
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
