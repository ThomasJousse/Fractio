package fr.fractio.core

internal fun Catalogue.planVitesse5Km(): PlanEntrainement {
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
