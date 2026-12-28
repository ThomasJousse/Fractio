package fr.fractio.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ProgressionTest {

    private val jourMs = 86_400_000L
    private val maintenant = 1_767_000_000_000L

    private fun sortie(
        joursAvant: Int,
        nom: String = "Sortie",
        dureeMin: Int = 25,
        terminee: Boolean = true,
        distanceMetres: Int? = null,
        ressenti: Int? = null,
        note: String? = null,
    ) = Sortie(
        debutEpochMs = maintenant - joursAvant * jourMs,
        nomSeance = nom,
        terminee = terminee,
        dureeSecondes = dureeMin * 60,
        distanceMetres = distanceMetres,
        ressenti = ressenti,
        note = note,
    )

    @Test
    fun `journal vide reste en demarrage tres debutant`() {
        val p = AnalyseurProgression.analyser(emptyList(), ProfilVitesses(), maintenant)
        assertEquals(Niveau.TRES_DEBUTANT, p.niveauEstime)
        assertEquals(TendanceCharge.DEMARRAGE, p.tendance)
        assertEquals(1.0, p.coefficientCharge)
    }

    @Test
    fun `volume eleve et meilleurs temps montent le niveau et renforcent les seances`() {
        // 6 sorties terminées en 10 jours (~4,2 sorties/sem.), durées 35 min, vitesse en nette hausse (+12 %)
        val journal = listOf(
            sortie(1, "Endurance", dureeMin = 35, distanceMetres = 5600), // 9,6 km/h
            sortie(3, "Fractionné", dureeMin = 35, distanceMetres = 5500), // 9,4 km/h
            sortie(5, "Endurance", dureeMin = 35, distanceMetres = 5000), // 8,6 km/h
            sortie(7, "Endurance", dureeMin = 32, distanceMetres = 4500), // 8,4 km/h
            sortie(9, "Endurance", dureeMin = 30, distanceMetres = 4200), // 8,4 km/h
            sortie(10, "Endurance", dureeMin = 30, distanceMetres = 4150), // 8,3 km/h
        )
        val vitesses = ProfilVitesses().avecVitesse(Allure.FOOTING, 9.4)
        val p = AnalyseurProgression.analyser(journal, vitesses, maintenant)

        assertEquals(Niveau.INTERMEDIAIRE, p.niveauEstime)
        assertEquals(TendanceCharge.MONTEE, p.tendance)
        assertTrue(p.coefficientCharge >= 1.15, "Coeff attendu >= 1.15, obtenu ${p.coefficientCharge}")
        assertTrue((p.gainVitessePourcent ?: 0) >= 8)

        // L'adaptation d'une séance augmente bien les répétitions et la durée
        val base = Catalogue.circuits.first { it.id == "cat-circuit-6x1-1" }.seance
        val adaptee = AnalyseurProgression.adapterSeance(base, p.coefficientCharge)
        assertTrue(adaptee.dureeTotaleSecondes > base.dureeTotaleSecondes)
        val blocBase = base.corps.single() as Bloc
        val blocAdapte = adaptee.corps.single() as Bloc
        assertTrue(blocAdapte.repetitions > blocBase.repetitions)
    }

    @Test
    fun `pause longue ou arrets repetes declenchent la reprise douce`() {
        val apresPause = listOf(
            sortie(20, "Endurance", dureeMin = 35),
            sortie(23, "Endurance", dureeMin = 35),
            sortie(26, "Endurance", dureeMin = 35),
            sortie(29, "Endurance", dureeMin = 35),
            sortie(32, "Endurance", dureeMin = 35),
        )
        val p = AnalyseurProgression.analyser(apresPause, ProfilVitesses(), maintenant)
        assertEquals(TendanceCharge.REPRISE_DOUCE, p.tendance)
        assertEquals(0.85, p.coefficientCharge)

        val base = Catalogue.circuits.first { it.id == "cat-circuit-endurance-30" }.seance
        val allegee = AnalyseurProgression.adapterSeance(base, p.coefficientCharge)
        assertTrue(allegee.dureeTotaleSecondes < base.dureeTotaleSecondes)
    }

    @Test
    fun `recommandation propose recuperation apres sortie intense recente`() {
        val journal = listOf(
            sortie(1, "Fractionné 6 × 1 min", dureeMin = 27),
            sortie(3, "Endurance fondamentale 30 min", dureeMin = 40),
            sortie(6, "Endurance fondamentale 30 min", dureeMin = 40),
        )
        val rec = AnalyseurProgression.recommander(journal, ProfilVitesses(), emptySet(), emptySet(), maintenant)
        assertEquals("Récupération douce", rec.seanceDuJour.badgeAdaptation)
        assertNotEquals("Fractionné 6 × 1 min", rec.seanceDuJour.seance.nom)
    }

    @Test
    fun `coureur confirme atteint le niveau confirme`() {
        val journal = (1..12).map { i ->
            sortie(i * 2, "Sortie $i", dureeMin = if (i % 3 == 0) 55 else 40, distanceMetres = if (i % 3 == 0) 9800 else 7200)
        }
        val vitesses = ProfilVitesses().avecVitesse(Allure.FOOTING, 10.8)
        val rec = AnalyseurProgression.recommander(journal, vitesses, emptySet(), emptySet(), maintenant)
        assertEquals(Niveau.CONFIRME, rec.profil.niveauEstime)
        assertEquals(Niveau.CONFIRME, rec.plansTries.first().niveau)
    }

    @Test
    fun `analyse glissante compare la plage de 10 jours a la plage precedente de 10 jours`() {
        // Plage courante [J-10, J] : 3 sorties (90 min, 15,0 km à 10,0 km/h)
        // Plage précédente [J-20, J-10[ : 3 sorties (90 min, 13,2 km à 8,8 km/h → +14 % de vitesse)
        val journal = listOf(
            sortie(1, "Sortie A", dureeMin = 30, distanceMetres = 5000),
            sortie(5, "Sortie B", dureeMin = 30, distanceMetres = 5000),
            sortie(9, "Sortie C", dureeMin = 30, distanceMetres = 5000),
            sortie(12, "Sortie D", dureeMin = 30, distanceMetres = 4400),
            sortie(15, "Sortie E", dureeMin = 30, distanceMetres = 4400),
            sortie(19, "Sortie F", dureeMin = 30, distanceMetres = 4400),
        )
        val p = AnalyseurProgression.analyser(journal, ProfilVitesses(), maintenant)
        assertEquals(3, p.sorties10Jours)
        assertEquals(90, p.minutes10Jours)
        assertEquals(15.0, p.km10Jours)
        assertEquals(14, p.gainVitessePourcent)
        assertEquals(TendanceCharge.MONTEE, p.tendance)
        assertEquals(1.15, p.coefficientCharge)
    }

    @Test
    fun `absence de sortie sur la plage de 10 jours declenche la reprise douce`() {
        val journal = listOf(
            sortie(11, "Endurance", dureeMin = 30),
            sortie(14, "Endurance", dureeMin = 30),
            sortie(17, "Endurance", dureeMin = 30),
        )
        val p = AnalyseurProgression.analyser(journal, ProfilVitesses(), maintenant)
        assertEquals(0, p.sorties10Jours)
        assertEquals(TendanceCharge.REPRISE_DOUCE, p.tendance)
        assertEquals(0.85, p.coefficientCharge)
    }

    @Test
    fun `suivi par identifiant reconnait seances adaptees evite collisions de noms et reste retrocompatible`() {
        val plan = Catalogue.plans.first()
        val s1 = plan.toutesLesSeances[0].seance
        val s2 = plan.toutesLesSeances[1].seance
        val s3 = plan.toutesLesSeances[2].seance
        val s1Adaptee = AnalyseurProgression.adapterSeance(s1, 1.15)

        assertEquals(s1.id, AnalyseurProgression.idSeanceOriginale(s1Adaptee.id))
        assertEquals(s1.id, AnalyseurProgression.idSeanceOriginale(s1.id))
        assertEquals("adapt-invalide-abc", AnalyseurProgression.idSeanceOriginale("adapt-invalide-abc"))

        val journal = listOf(
            // s1 faite en version adaptée (même si le nom aurait changé)
            Sortie(
                debutEpochMs = maintenant - 2 * jourMs,
                nomSeance = "Ancien nom différent",
                terminee = true,
                dureeSecondes = 1500,
                seanceId = s1Adaptee.id,
                seanceOriginaleId = s1.id,
            ),
            // Séance personnelle portant le même nom que s2 mais un autre ID : ne doit PAS valider s2 !
            Sortie(
                debutEpochMs = maintenant - 3 * jourMs,
                nomSeance = s2.nom,
                terminee = true,
                dureeSecondes = 1500,
                seanceId = "perso-uuid-1234",
                seanceOriginaleId = "perso-uuid-1234",
            ),
            // Ancienne sortie historique (sans seanceId) portant le nom de s3 : reste reconnue par repli
            Sortie(
                debutEpochMs = maintenant - 5 * jourMs,
                nomSeance = s3.nom,
                terminee = true,
                dureeSecondes = 1500,
            ),
        )

        val suivi = SuiviJournal(journal)
        assertTrue(suivi.estFaiteParJournal(s1))
        assertTrue(!suivi.estFaiteParJournal(s2))
        assertTrue(suivi.estFaiteParJournal(s3))

        val rec = AnalyseurProgression.recommander(journal, ProfilVitesses(), emptySet(), emptySet(), maintenant)
        // s1 est déjà faite via son ID adapté, s2 ne l'est pas → prochaine conseillée du plan en cours = s2
        assertEquals(s2.id, rec.seanceDuJour.seanceOriginale.id)
    }

    @Test
    fun `rpe difficile bloque augmentation de charge apres elan`() {
        val journal = listOf(
            sortie(1, "Endurance", dureeMin = 35, distanceMetres = 5600, ressenti = 4),
            sortie(3, "Fractionné", dureeMin = 35, distanceMetres = 5500, ressenti = 3),
            sortie(5, "Endurance", dureeMin = 35, distanceMetres = 5000, ressenti = 2),
            sortie(7, "Endurance", dureeMin = 32, distanceMetres = 4500, ressenti = 2),
            sortie(9, "Endurance", dureeMin = 30, distanceMetres = 4200),
            sortie(10, "Endurance", dureeMin = 30, distanceMetres = 4150),
        )
        val p = AnalyseurProgression.analyser(journal, ProfilVitesses().avecVitesse(Allure.FOOTING, 9.4), maintenant)
        assertEquals(TendanceCharge.STABLE, p.tendance)
        assertEquals(1.0, p.coefficientCharge)
        assertTrue(p.raison.contains("4/5"))
    }

    @Test
    fun `rpe tres dur ou difficultes repetees declenchent reprise douce`() {
        val dernierTresDur = listOf(
            sortie(2, "Endurance", dureeMin = 35, distanceMetres = 5600, ressenti = 5),
            sortie(4, "Endurance", dureeMin = 35, distanceMetres = 5400, ressenti = 2),
            sortie(6, "Endurance", dureeMin = 35, distanceMetres = 5100, ressenti = 2),
            sortie(8, "Endurance", dureeMin = 32, distanceMetres = 4600),
        )
        val p1 = AnalyseurProgression.analyser(dernierTresDur, ProfilVitesses(), maintenant)
        assertEquals(TendanceCharge.REPRISE_DOUCE, p1.tendance)
        assertEquals(0.85, p1.coefficientCharge)
        assertTrue(p1.raison.contains("5/5"))

        val fatigueCumulee = listOf(
            sortie(1, "Endurance", dureeMin = 30, distanceMetres = 4800, ressenti = 3),
            sortie(3, "Endurance", dureeMin = 35, distanceMetres = 5200, ressenti = 4),
            sortie(5, "Endurance", dureeMin = 35, distanceMetres = 5200, ressenti = 4),
            sortie(7, "Endurance", dureeMin = 32, distanceMetres = 4600, ressenti = 2),
        )
        val p2 = AnalyseurProgression.analyser(fatigueCumulee, ProfilVitesses(), maintenant)
        assertEquals(TendanceCharge.REPRISE_DOUCE, p2.tendance)
        assertEquals(0.85, p2.coefficientCharge)
    }

    @Test
    fun `rpe modere ne bloque pas la progression`() {
        val journal = listOf(
            sortie(1, "Endurance", dureeMin = 35, distanceMetres = 5600, ressenti = 3),
            sortie(3, "Endurance", dureeMin = 35, distanceMetres = 5500, ressenti = 2),
            sortie(5, "Endurance", dureeMin = 35, distanceMetres = 5000, ressenti = 2),
            sortie(7, "Endurance", dureeMin = 32, distanceMetres = 4500),
            sortie(9, "Endurance", dureeMin = 30, distanceMetres = 4200),
            sortie(10, "Endurance", dureeMin = 30, distanceMetres = 4150),
        )
        val p = AnalyseurProgression.analyser(journal, ProfilVitesses().avecVitesse(Allure.FOOTING, 9.4), maintenant)
        assertEquals(TendanceCharge.MONTEE, p.tendance)
        assertTrue(p.coefficientCharge >= 1.15)
    }

    @Test
    fun `rpe difficile recent propose recuperation douce meme sans nom intense`() {
        val journal = listOf(
            sortie(1, "Endurance fondamentale 30 min", dureeMin = 30, ressenti = 4),
            sortie(3, "Endurance fondamentale 30 min", dureeMin = 30, ressenti = 2),
            sortie(6, "Endurance fondamentale 30 min", dureeMin = 30, ressenti = 2),
        )
        val rec = AnalyseurProgression.recommander(journal, ProfilVitesses(), emptySet(), emptySet(), maintenant)
        assertEquals("Récupération douce", rec.seanceDuJour.badgeAdaptation)
        assertTrue(rec.seanceDuJour.contexte.contains("4/5"))
    }

    @Test
    fun `rpe hors plage et note longue sont normalises`() {
        assertEquals(null, RessentiSortie.normaliserRpe(0))
        assertEquals(null, RessentiSortie.normaliserRpe(6))
        assertEquals(4, RessentiSortie.normaliserRpe(4))
        assertEquals(null, RessentiSortie.normaliserNote("   \n  "))
        val longue = "a".repeat(200)
        assertEquals(RessentiSortie.NOTE_MAX_CARACTERES, RessentiSortie.normaliserNote(longue)?.length)
        assertEquals("Bonnes sensations", RessentiSortie.normaliserNote("  Bonnes \n  sensations  "))
        assertEquals(false, RessentiSortie.estDifficile(9))
    }
}
