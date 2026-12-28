package fr.fractio.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SauvegardeTest {

    private val seance = Seance(
        nom = "Fractionné",
        echauffement = listOf(Etape(dureeSecondes = 600, allure = Allure.FOOTING)),
        corps = listOf(
            Bloc(
                repetitions = 6,
                etapes = listOf(Etape(dureeSecondes = 60, allure = Allure.VITE), Etape(dureeSecondes = 60, allure = Allure.MARCHE)),
            ),
        ),
    )

    private val sortie = Sortie(debutEpochMs = 1_765_000_000_000, nomSeance = "Fractionné", terminee = true, dureeSecondes = 1320)

    @Test
    fun `aller-retour json`() {
        val fichier = FichierSauvegarde(exporteLeEpochMs = 1L, seances = listOf(seance), journal = listOf(sortie))
        val texte = Sauvegarde.ecrire(fichier)
        assertTrue("\"type\": \"bloc\"" in texte)
        assertEquals(fichier, Sauvegarde.lire(texte))
    }

    @Test
    fun `fichier etranger refuse`() {
        assertFailsWith<IllegalArgumentException> { Sauvegarde.lire("{\"a\":1}") }
        assertFailsWith<IllegalArgumentException> {
            Sauvegarde.lire("""{"format":"autre","exporteLeEpochMs":1,"seances":[],"journal":[]}""")
        }
    }

    @Test
    fun `import remplace par nom et fusionne le journal`() {
        val existante = Seance(nom = "fractionné ", corps = listOf(Etape(dureeSecondes = 30, allure = Allure.SPRINT)))
        val autre = Seance(nom = "Footing", echauffement = listOf(Etape(dureeSecondes = 1800, allure = Allure.FOOTING)))
        val nouvelle = Seance(id = autre.id, nom = "Côtes", corps = listOf(Etape(dureeSecondes = 45, allure = Allure.SPRINT)))
        val fichier = FichierSauvegarde(
            exporteLeEpochMs = 1L,
            seances = listOf(seance, nouvelle),
            journal = listOf(sortie, sortie.copy(id = "copie-meme-cle"), sortie.copy(id = "autre", debutEpochMs = 5)),
        )
        val r = Sauvegarde.fusionner(listOf(existante, autre), listOf(sortie), fichier)

        assertEquals(1, r.seancesRemplacees)
        assertEquals(1, r.seancesAjoutees)
        val remplacee = r.seancesAEnregistrer.first { it.nom == "Fractionné" }
        assertEquals(existante.id, remplacee.id) // garde la place de l'ancienne
        assertEquals(seance.corps, remplacee.corps)
        val ajoutee = r.seancesAEnregistrer.first { it.nom == "Côtes" }
        assertTrue(ajoutee.id != autre.id) // l'identifiant pris par « Footing » n'est pas écrasé

        assertEquals(listOf("autre"), r.sortiesAjoutees.map { it.id })
    }

    @Test
    fun `nom du fichier`() {
        assertEquals("fractio-sauvegarde-2026-03-07.json", Sauvegarde.nomFichier(2026, 3, 7))
    }

    @Test
    fun `progression manuelle des programmes sauvegardee et retrocompatible`() {
        val ancienJson = """{"format":"fractio","version":1,"exporteLeEpochMs":1,"seances":[],"journal":[]}"""
        val relu = Sauvegarde.lire(ancienJson)
        assertEquals(emptySet(), relu.seancesCochees)
        assertEquals(emptySet(), relu.seancesDecochees)

        val avecCoches = FichierSauvegarde(
            exporteLeEpochMs = 2L,
            seances = emptyList(),
            journal = emptyList(),
            seancesCochees = setOf("cat-plan-premiers-pas-s1-1"),
            seancesDecochees = setOf("cat-plan-premiers-pas-s1-2"),
        )
        val texte = Sauvegarde.ecrire(avecCoches)
        assertEquals(avecCoches, Sauvegarde.lire(texte))

        val fusion = Sauvegarde.fusionner(
            seancesExistantes = emptyList(),
            journalExistant = emptyList(),
            importe = avecCoches,
            seancesCocheesExistantes = setOf("cat-plan-premiers-pas-s1-2"),
            seancesDecocheesExistantes = setOf("cat-plan-premiers-pas-s1-3"),
        )
        assertEquals(setOf("cat-plan-premiers-pas-s1-1", "cat-plan-premiers-pas-s1-2"), fusion.seancesCochees)
        assertEquals(setOf("cat-plan-premiers-pas-s1-3"), fusion.seancesDecochees)
    }

    @Test
    fun `domicile calibrationAuto et ids de seance sauvegardes et retrocompatibles`() {
        val ancienJson = """{"format":"fractio","version":1,"exporteLeEpochMs":1,"seances":[],"journal":[{"id":"j1","debutEpochMs":10,"nomSeance":"Footing","terminee":true,"dureeSecondes":600}]}"""
        val reluAncien = Sauvegarde.lire(ancienJson)
        assertEquals(null, reluAncien.domicile)
        assertEquals(null, reluAncien.calibrationAuto)
        assertEquals(null, reluAncien.journal.single().seanceId)
        assertEquals(null, reluAncien.journal.single().seanceOriginaleId)

        val sortieAvecIds = sortie.copy(
            seanceId = "adapt-cat-plan-premiers-pas-s1-1-115",
            seanceOriginaleId = "cat-plan-premiers-pas-s1-1",
        )
        val complet = FichierSauvegarde(
            exporteLeEpochMs = 3L,
            seances = listOf(seance),
            journal = listOf(sortieAvecIds),
            domicile = PointGps(48.8566, 2.3522),
            calibrationAuto = false,
        )
        val relu = Sauvegarde.lire(Sauvegarde.ecrire(complet))
        assertEquals(complet, relu)

        val fusion = Sauvegarde.fusionner(emptyList(), emptyList(), relu)
        assertEquals(PointGps(48.8566, 2.3522), fusion.domicile)
        assertEquals(false, fusion.calibrationAuto)
        assertEquals("adapt-cat-plan-premiers-pas-s1-1-115", fusion.sortiesAjoutees.single().seanceId)
        assertEquals("cat-plan-premiers-pas-s1-1", fusion.sortiesAjoutees.single().seanceOriginaleId)
    }

    @Test
    fun `ressenti et note sauvegardes normalises et retrocompatibles`() {
        val ancienJson = """{"format":"fractio","version":1,"exporteLeEpochMs":1,"seances":[],"journal":[{"id":"j1","debutEpochMs":10,"nomSeance":"Footing","terminee":true,"dureeSecondes":600}]}"""
        val reluAncien = Sauvegarde.lire(ancienJson)
        assertEquals(null, reluAncien.journal.single().ressenti)
        assertEquals(null, reluAncien.journal.single().note)

        val avecRessenti = sortie.copy(ressenti = 4, note = "Jambes lourdes mais bonne fin")
        val complet = FichierSauvegarde(exporteLeEpochMs = 4L, seances = listOf(seance), journal = listOf(avecRessenti))
        val relu = Sauvegarde.lire(Sauvegarde.ecrire(complet))
        assertEquals(4, relu.journal.single().ressenti)
        assertEquals("Jambes lourdes mais bonne fin", relu.journal.single().note)

        val invalide = sortie.copy(id = "invalide", debutEpochMs = 20L, ressenti = 9, note = "  " + "x".repeat(200))
        val fusion = Sauvegarde.fusionner(emptyList(), emptyList(), FichierSauvegarde(exporteLeEpochMs = 5L, seances = emptyList(), journal = listOf(invalide)))
        assertEquals(null, fusion.sortiesAjoutees.single().ressenti)
        assertEquals(RessentiSortie.NOTE_MAX_CARACTERES, fusion.sortiesAjoutees.single().note?.length)
    }

    @Test
    fun `coordonnees gps importees validees dans les bornes WGS84 finies`() {
        val borneMin = PointGps(-90.0, -180.0)
        val borneMax = PointGps(90.0, 180.0)
        val parcoursValide = ParcoursBoucle(
            depart = borneMin,
            points = listOf(borneMin, borneMax),
            instructions = listOf(InstructionGps(DirectionVirage.DEPART, "", borneMin, 0.0)),
            distanceTotaleMetres = 1000,
        )
        val valide = FichierSauvegarde(
            exporteLeEpochMs = 6L,
            seances = emptyList(),
            journal = listOf(
                sortie.copy(
                    id = "gps-ok",
                    stats = StatsSortie(
                        dureePrevueSecondes = 1320,
                        etapesTerminees = 1,
                        etapesTotales = 1,
                        trace = listOf(borneMin, borneMax),
                        traceAllures = listOf(PointTraceAllure(borneMin, Allure.FOOTING)),
                        parcoursGuide = parcoursValide,
                    ),
                ),
            ),
            domicile = borneMax,
            bouclesFavorites = listOf(BoucleFavorite(id = "bf-ok", nom = "Bornes", creeLeEpochMs = 6L, parcours = parcoursValide)),
        )
        assertEquals(valide, Sauvegarde.lire(Sauvegarde.ecrire(valide)))

        val domicilesInvalides = listOf(
            """{"lat":90.1,"lon":2.3}""",
            """{"lat":-91.0,"lon":2.3}""",
            """{"lat":48.8,"lon":180.1}""",
            """{"lat":48.8,"lon":-181.0}""",
            """{"lat":1e400,"lon":2.3}""",
            """{"lat":NaN,"lon":2.3}""",
            """{"lat":48.8,"lon":Infinity}""",
        )
        for (dom in domicilesInvalides) {
            val json = """{"format":"fractio","version":1,"exporteLeEpochMs":1,"seances":[],"journal":[],"domicile":$dom}"""
            assertFailsWith<IllegalArgumentException>("Doit rejeter domicile=$dom") {
                Sauvegarde.lire(json)
            }
        }

        val badPoint = PointGps(Double.NaN, 2.35)
        val parcoursDepartInvalide = parcoursValide.copy(depart = PointGps(95.0, 2.35))
        val parcoursPointInvalide = parcoursValide.copy(points = listOf(borneMin, badPoint))
        val parcoursInstrInvalide = parcoursValide.copy(
            instructions = listOf(InstructionGps(DirectionVirage.DROITE, "Rue", PointGps(48.8, 190.0), 10.0)),
        )
        val bouclesInvalides = listOf(
            BoucleFavorite("b1", "Bad1", 1L, parcoursDepartInvalide),
            BoucleFavorite("b2", "Bad2", 1L, parcoursPointInvalide),
            BoucleFavorite("b3", "Bad3", 1L, parcoursInstrInvalide),
        )
        for (boucleBad in bouclesInvalides) {
            val r = Sauvegarde.fusionner(
                emptyList(),
                emptyList(),
                FichierSauvegarde(exporteLeEpochMs = 7L, seances = emptyList(), journal = emptyList(), bouclesFavorites = listOf(boucleBad)),
            )
            assertTrue(r.bouclesFavoritesAjoutees.isEmpty())
        }
        val fusionDirecte = Sauvegarde.fusionner(
            emptyList(),
            emptyList(),
            FichierSauvegarde(
                exporteLeEpochMs = 7L,
                seances = emptyList(),
                journal = listOf(
                    sortie.copy(
                        id = "s-filtre",
                        stats = StatsSortie(
                            dureePrevueSecondes = 100,
                            etapesTerminees = 1,
                            etapesTotales = 1,
                            trace = listOf(borneMin, PointGps(95.0, 0.0)),
                            traceAllures = listOf(
                                PointTraceAllure(borneMax, Allure.FOOTING),
                                PointTraceAllure(PointGps(Double.POSITIVE_INFINITY, 0.0), Allure.VITE),
                            ),
                            parcoursGuide = parcoursInstrInvalide,
                        ),
                    ),
                ),
                domicile = PointGps(48.8, 181.0),
                bouclesFavorites = listOf(BoucleFavorite("b-bad", "Invalide", 1L, parcoursDepartInvalide)),
            ),
        )
        assertEquals(null, fusionDirecte.domicile)
        assertTrue(fusionDirecte.bouclesFavoritesAjoutees.isEmpty())
        val statsFiltrees = fusionDirecte.sortiesAjoutees.single().stats!!
        assertEquals(listOf(borneMin), statsFiltrees.trace)
        assertEquals(listOf(PointTraceAllure(borneMax, Allure.FOOTING)), statsFiltrees.traceAllures)
        assertEquals(null, statsFiltrees.parcoursGuide)

        // Et côté JSON, les coordonnées hors bornes finies sont refusées dès lire().
        val jsonTraceInvalide = Sauvegarde.ecrire(
            FichierSauvegarde(
                exporteLeEpochMs = 8L,
                seances = emptyList(),
                journal = listOf(
                    sortie.copy(
                        id = "s-json-bad",
                        stats = StatsSortie(100, 1, 1, trace = listOf(PointGps(91.0, 2.3))),
                    ),
                ),
            ),
        )
        assertFailsWith<IllegalArgumentException> { Sauvegarde.lire(jsonTraceInvalide) }
        val jsonBoucleInvalide = Sauvegarde.ecrire(
            FichierSauvegarde(
                exporteLeEpochMs = 9L,
                seances = emptyList(),
                journal = emptyList(),
                bouclesFavorites = listOf(BoucleFavorite("b-json-bad", "Bad", 1L, parcoursInstrInvalide)),
            ),
        )
        assertFailsWith<IllegalArgumentException> { Sauvegarde.lire(jsonBoucleInvalide) }
        val jsonTraceAllureInvalide = Sauvegarde.ecrire(
            FichierSauvegarde(
                exporteLeEpochMs = 10L,
                seances = emptyList(),
                journal = listOf(
                    sortie.copy(
                        id = "s-json-bad-allure",
                        stats = StatsSortie(100, 1, 1, traceAllures = listOf(PointTraceAllure(PointGps(48.8, -200.0), Allure.VITE))),
                    ),
                ),
            ),
        )
        assertFailsWith<IllegalArgumentException> { Sauvegarde.lire(jsonTraceAllureInvalide) }
        val jsonGuideInvalide = Sauvegarde.ecrire(
            FichierSauvegarde(
                exporteLeEpochMs = 11L,
                seances = emptyList(),
                journal = listOf(
                    sortie.copy(
                        id = "s-json-bad-guide",
                        stats = StatsSortie(100, 1, 1, parcoursGuide = parcoursDepartInvalide),
                    ),
                ),
            ),
        )
        assertFailsWith<IllegalArgumentException> { Sauvegarde.lire(jsonGuideInvalide) }
    }

    @Test
    fun `sons wav valides`() {
        for (a in Allure.entries) {
            val wav = Sons.wavAllure(a)
            assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
            assertTrue(wav.size > 44 + 1000)
            assertEquals(Sons.tailleWavOctets(Sons.notes(a)), wav.size.toLong())
        }
        assertEquals(Sons.tailleWavOctets(Sons.notesBip), Sons.wavBip().size.toLong())
        // Du plus grave au plus aigu
        val hauteurs = Allure.entries.map { Sons.notes(it).first().hz }
        assertEquals(hauteurs.sorted(), hauteurs)
        assertTrue(Sons.notesBip.first().hz > hauteurs.last())
    }
}
