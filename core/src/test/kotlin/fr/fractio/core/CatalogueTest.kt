package fr.fractio.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CatalogueTest {

    @Test
    fun `tous les niveaux debutants sont couverts`() {
        for (niveau in Niveau.entries) {
            assertTrue(Catalogue.plans.any { it.niveau == niveau }, "Aucun plan pour $niveau")
            assertTrue(Catalogue.circuits.any { it.niveau == niveau }, "Aucun circuit pour $niveau")
        }
        assertTrue(Catalogue.plans.size >= 7)
        assertTrue(Catalogue.circuits.size >= 22)
    }

    @Test
    fun `identifiants et noms uniques, recherche par id`() {
        val toutes = Catalogue.plans.flatMap { it.toutesLesSeances.map { s -> s.seance } } +
            Catalogue.circuits.map { it.seance }

        val ids = toutes.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "Identifiants de séances en double")

        val noms = toutes.map { it.nom.trim().lowercase() }
        assertEquals(noms.size, noms.toSet().size, "Noms de séances en double")

        val planIds = Catalogue.plans.map { it.id }
        assertEquals(planIds.size, planIds.toSet().size, "Identifiants de plans en double")

        for (s in toutes) {
            assertEquals(s, Catalogue.seanceParId(s.id))
        }
        for (p in Catalogue.plans) {
            assertEquals(p, Catalogue.planParId(p.id))
        }
        assertNull(Catalogue.seanceParId("inconnu"))
        assertNull(Catalogue.planParId("inconnu"))
    }

    @Test
    fun `chaque seance du catalogue est jouable et coherente`() {
        fun verifier(seance: Seance, niveau: Niveau) {
            assertTrue(seance.estJouable, "${seance.nom} n'est pas jouable")
            assertTrue(seance.echauffement.isNotEmpty(), "${seance.nom} sans échauffement")
            assertTrue(seance.corps.isNotEmpty(), "${seance.nom} sans corps")
            assertTrue(seance.retourAuCalme.isNotEmpty(), "${seance.nom} sans retour au calme")

            // Identifiants internes uniques dans la séance
            val idsElements = TypePartie.entries.flatMap { seance.partie(it) }.flatMap { el ->
                when (el) {
                    is Etape -> listOf(el.id)
                    is Bloc -> listOf(el.id) + el.etapes.map { it.id }
                }
            }
            assertEquals(idsElements.size, idsElements.toSet().size, "IDs internes en double dans ${seance.nom}")

            val etapes = seance.miseAPlat()
            assertEquals(seance.dureeTotaleSecondes, etapes.last().finSecondes)
            assertTrue(seance.dureeTotaleSecondes in 15 * 60..80 * 60, "Durée inattendue pour ${seance.nom} : ${seance.dureeTotaleSecondes}s")

            // Allures adaptées au niveau
            if (niveau != Niveau.CONFIRME) {
                assertTrue(etapes.none { it.allure == Allure.SPRINT }, "Pas de sprint avant Confirmé (${seance.nom})")
            }
            if (niveau == Niveau.TRES_DEBUTANT) {
                assertTrue(
                    etapes.all { it.allure == Allure.MARCHE || it.allure == Allure.FOOTING },
                    "Uniquement Marche/Footing en très débutant (${seance.nom})",
                )
            }

            // Le moteur génère un programme valide sans erreur
            val prog = Programme(etapes)
            assertNotNull(prog.signaux.firstOrNull())
            assertEquals(prog.signaux.sortedBy { it.instantMs }, prog.signaux)
        }

        for (plan in Catalogue.plans) {
            assertTrue(plan.semaines.isNotEmpty())
            assertEquals((1..plan.semaines.size).toList(), plan.semaines.map { it.numero })
            for (sem in plan.semaines) {
                assertTrue(sem.seances.isNotEmpty())
                for (sp in sem.seances) verifier(sp.seance, plan.niveau)
            }
        }
        for (c in Catalogue.circuits) {
            verifier(c.seance, c.niveau)
        }
    }

    @Test
    fun `progression du plan premiers pas jusqu'a 15 min en continu`() {
        val plan = Catalogue.planParId("cat-plan-premiers-pas")!!
        assertEquals(4, plan.semaines.size)
        assertEquals(12, plan.nombreSeances)
        val derniere = plan.toutesLesSeances.last().seance
        assertEquals(25 * 60, derniere.dureeTotaleSecondes)
        val corps = derniere.corps.single() as Etape
        assertEquals(15 * 60, corps.dureeSecondes)
        assertEquals(Allure.FOOTING, corps.allure)
    }

    @Test
    fun `progression du plan objectif 30 min jusqu'a 30 min en continu`() {
        val plan = Catalogue.planParId("cat-plan-objectif-30")!!
        assertEquals(6, plan.semaines.size)
        assertEquals(18, plan.nombreSeances)
        val derniere = plan.toutesLesSeances.last().seance
        assertEquals(40 * 60, derniere.dureeTotaleSecondes)
        val corps = derniere.corps.single() as Etape
        assertEquals(30 * 60, corps.dureeSecondes)
        assertEquals(Allure.FOOTING, corps.allure)
    }
}
