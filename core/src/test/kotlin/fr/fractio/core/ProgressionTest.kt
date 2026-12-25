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
    ) = Sortie(
        debutEpochMs = maintenant - joursAvant * jourMs,
        nomSeance = nom,
        terminee = terminee,
        dureeSecondes = dureeMin * 60,
        distanceMetres = distanceMetres,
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
}
