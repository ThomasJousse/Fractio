package fr.fractio.core

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GenerateurSeancesPourTraceTest {

    private fun dureeParAllure(seance: Seance, allure: Allure): Int =
        seance.miseAPlat().filter { it.allure == allure }.sumOf { it.dureeSecondes }

    private fun nombreBlocsEtRepetitions(seance: Seance): Pair<Int, Int> {
        val blocs = seance.corps.filterIsInstance<Bloc>()
        return blocs.size to blocs.sumOf { it.repetitions }
    }

    private fun verifierInvariantsProposition(
        prop: PropositionSeanceTrace,
        distanceAttendueMetres: Int,
        profil: ProfilVitesses,
        toleranceRelative: Double = 0.08,
    ) {
        val seance = prop.seance
        assertTrue(seance.nom.isNotBlank(), "Nom vide pour ${prop.style}")
        assertTrue(prop.resume.isNotBlank(), "Résumé vide pour ${prop.style}")
        assertTrue(prop.description.isNotBlank(), "Description vide pour ${prop.style}")
        assertTrue(seance.estJouable, "Séance non jouable pour ${prop.style}")
        assertTrue(seance.echauffement.isNotEmpty(), "Échauffement vide pour ${prop.style}")
        assertTrue(seance.corps.isNotEmpty(), "Corps vide pour ${prop.style}")
        assertTrue(seance.retourAuCalme.isNotEmpty(), "Retour au calme vide pour ${prop.style}")
        assertEquals(seance.dureeTotaleSecondes, prop.dureeSecondes)

        val recalculDist = profil.distanceEstimeeMetres(seance.miseAPlat()).roundToInt()
        assertEquals(recalculDist, prop.distanceEstimeeMetres)

        // Vérifie que chaque étape et bloc respecte les bornes métier
        for (partie in TypePartie.entries) {
            for (el in seance.partie(partie)) {
                when (el) {
                    is Etape -> assertTrue(el.dureeSecondes in DUREE_ETAPE_MIN..DUREE_ETAPE_MAX)
                    is Bloc -> {
                        assertTrue(el.repetitions in REPETITIONS_MIN..REPETITIONS_MAX)
                        assertTrue(el.etapes.isNotEmpty())
                        for (et in el.etapes) {
                            assertTrue(et.dureeSecondes in DUREE_ETAPE_MIN..DUREE_ETAPE_MAX)
                        }
                    }
                }
            }
        }

        val ecartRelatif = abs(prop.distanceEstimeeMetres - distanceAttendueMetres).toDouble() / distanceAttendueMetres
        assertTrue(
            ecartRelatif <= toleranceRelative,
            "Écart trop grand pour ${prop.style} sur $distanceAttendueMetres m : " +
                "estimé=${prop.distanceEstimeeMetres} m (${(ecartRelatif * 100).roundToInt()} %)",
        )
    }

    @Test
    fun `genere 4 propositions ordonnees et calibrees pour distances courtes moyennes et longues`() {
        val profil = ProfilVitesses()
        val distances = listOf(600, 1_000, 2_500, 5_000, 10_000, 18_000, 30_000, 42_000)

        for (distance in distances) {
            val propositions = GenerateurSeancesPourTrace.generer(distance, profil)
            assertEquals(4, propositions.size)
            assertEquals(
                listOf(
                    StyleSeanceTrace.ALTERNANCE_DOUCE,
                    StyleSeanceTrace.ENDURANCE_CONTINUE,
                    StyleSeanceTrace.FRACTIONNE_RYTHME,
                    StyleSeanceTrace.FARTLEK_VARIATIONS,
                ),
                propositions.map { it.style },
            )
            for (prop in propositions) {
                verifierInvariantsProposition(prop, distance, profil)
            }
        }
    }

    @Test
    fun `borne les distances hors limites sans erreur`() {
        val profil = ProfilVitesses()
        val tropCourte = GenerateurSeancesPourTrace.generer(120, profil)
        for (prop in tropCourte) {
            verifierInvariantsProposition(prop, GenerateurSeancesPourTrace.DISTANCE_MIN_METRES, profil, toleranceRelative = 0.12)
        }

        val tropLongue = GenerateurSeancesPourTrace.generer(90_000, profil)
        for (prop in tropLongue) {
            verifierInvariantsProposition(prop, GenerateurSeancesPourTrace.DISTANCE_MAX_METRES, profil)
        }
    }

    @Test
    fun `adapte la duree au profil de vitesses tout en conservant la distance cible`() {
        val lent = ProfilVitesses(
            mapOf(
                Allure.MARCHE to 4.0,
                Allure.FOOTING to 6.5,
                Allure.TEMPO to 7.5,
                Allure.VITE to 9.0,
                Allure.SPRINT to 11.0,
            ),
        )
        val rapide = ProfilVitesses(
            mapOf(
                Allure.MARCHE to 6.0,
                Allure.FOOTING to 12.0,
                Allure.TEMPO to 14.0,
                Allure.VITE to 16.5,
                Allure.SPRINT to 20.0,
            ),
        )

        val propsLentes = GenerateurSeancesPourTrace.generer(5_000, lent)
        val propsRapides = GenerateurSeancesPourTrace.generer(5_000, rapide)

        for (i in propsLentes.indices) {
            verifierInvariantsProposition(propsLentes[i], 5_000, lent)
            verifierInvariantsProposition(propsRapides[i], 5_000, rapide)
            assertTrue(
                propsLentes[i].dureeSecondes > propsRapides[i].dureeSecondes,
                "Le coureur lent doit mettre plus longtemps que le rapide pour ${propsLentes[i].style}",
            )
        }
    }

    @Test
    fun `option plus de marche augmente la marche et recalibre la distance`() {
        val profil = ProfilVitesses()
        val neutres = GenerateurSeancesPourTrace.generer(5_000, profil)
        val plusMarche = GenerateurSeancesPourTrace.generer(5_000, profil, OptionsDosageTrace(plusDeMarche = true))

        for (i in neutres.indices) {
            val base = neutres[i]
            val modifiee = plusMarche[i]
            verifierInvariantsProposition(modifiee, 5_000, profil)

            val marcheBase = dureeParAllure(base.seance, Allure.MARCHE)
            val marcheMod = dureeParAllure(modifiee.seance, Allure.MARCHE)
            assertTrue(
                marcheMod > marcheBase,
                "${base.style} : marche attendue > $marcheBase s, obtenu $marcheMod s",
            )
            assertTrue("+ de marche" in modifiee.description)
        }
    }

    @Test
    fun `option plus de footing augmente le footing et recalibre la distance`() {
        val profil = ProfilVitesses()
        val neutres = GenerateurSeancesPourTrace.generer(5_000, profil)
        val plusFooting = GenerateurSeancesPourTrace.generer(5_000, profil, OptionsDosageTrace(plusDeFooting = true))

        for (i in neutres.indices) {
            val base = neutres[i]
            val modifiee = plusFooting[i]
            verifierInvariantsProposition(modifiee, 5_000, profil)

            val footingBase = dureeParAllure(base.seance, Allure.FOOTING)
            val footingMod = dureeParAllure(modifiee.seance, Allure.FOOTING)
            assertTrue(
                footingMod > footingBase,
                "${base.style} : footing attendu > $footingBase s, obtenu $footingMod s",
            )
            assertTrue("+ de footing" in modifiee.description)
        }
    }

    @Test
    fun `option plus de blocs augmente la structuration en blocs ou repetitions`() {
        val profil = ProfilVitesses()
        val neutres = GenerateurSeancesPourTrace.generer(5_000, profil)
        val plusBlocs = GenerateurSeancesPourTrace.generer(5_000, profil, OptionsDosageTrace(plusDeBlocs = true))

        for (i in neutres.indices) {
            val base = neutres[i]
            val modifiee = plusBlocs[i]
            verifierInvariantsProposition(modifiee, 5_000, profil)

            val (blocsBase, repsBase) = nombreBlocsEtRepetitions(base.seance)
            val (blocsMod, repsMod) = nombreBlocsEtRepetitions(modifiee.seance)
            assertTrue(
                blocsMod > blocsBase || repsMod > repsBase,
                "${base.style} : attendu plus de blocs/répétitions, base=($blocsBase, $repsBase), mod=($blocsMod, $repsMod)",
            )
            assertTrue("+ de blocs" in modifiee.description)
        }
    }

    @Test
    fun `toutes les combinaisons d options cumulables restent valides et calibrees`() {
        val profil = ProfilVitesses()
        val distances = listOf(800, 3_500, 12_000)
        val combinaisons = listOf(
            OptionsDosageTrace(plusDeMarche = true, plusDeFooting = true),
            OptionsDosageTrace(plusDeMarche = true, plusDeBlocs = true),
            OptionsDosageTrace(plusDeFooting = true, plusDeBlocs = true),
            OptionsDosageTrace(plusDeMarche = true, plusDeFooting = true, plusDeBlocs = true),
        )

        for (distance in distances) {
            for (options in combinaisons) {
                val propositions = GenerateurSeancesPourTrace.generer(distance, profil, options)
                assertEquals(4, propositions.size)
                for (prop in propositions) {
                    verifierInvariantsProposition(prop, distance, profil, toleranceRelative = 0.10)
                }
            }
        }
    }

    @Test
    fun `endurance continue sur tres longue distance decoupe proprement sous la borne max d etape`() {
        val profilLent = ProfilVitesses(
            mapOf(
                Allure.MARCHE to 3.0,
                Allure.FOOTING to 5.0,
                Allure.TEMPO to 6.5,
                Allure.VITE to 8.0,
                Allure.SPRINT to 10.0,
            ),
        )
        val prop = GenerateurSeancesPourTrace.genererPourStyle(
            style = StyleSeanceTrace.ENDURANCE_CONTINUE,
            distanceMetres = 30_000,
            profilVitesses = profilLent,
        )
        verifierInvariantsProposition(prop, 30_000, profilLent)
        assertTrue(prop.seance.corps.size >= 2, "Une très longue endurance doit être découpée en plusieurs étapes")
        assertTrue(prop.seance.corps.all { it is Etape && it.dureeSecondes <= DUREE_ETAPE_MAX })
    }
}
