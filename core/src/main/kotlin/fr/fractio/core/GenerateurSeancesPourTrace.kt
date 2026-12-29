package fr.fractio.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Les 4 styles de séances proposés automatiquement pour une trace GPS donnée. */
enum class StyleSeanceTrace(
    val libelle: String,
    val sousTitre: String,
) {
    ALTERNANCE_DOUCE("Alternance douce", "Course tranquille et pauses marche régulières"),
    ENDURANCE_CONTINUE("Endurance continue", "Footing régulier et souffle maîtrisé"),
    FRACTIONNE_RYTHME("Fractionné rythmé", "Accélérations calibrées et pauses contrôlées"),
    FARTLEK_VARIATIONS("Fartlek & variations", "Jeu d'allures entre Tempo, Vite et Footing"),
}

/** Options de dosage cumulables pour ajuster les propositions tout en restant calé sur la trace. */
data class OptionsDosageTrace(
    val plusDeMarche: Boolean = false,
    val plusDeFooting: Boolean = false,
    val plusDeBlocs: Boolean = false,
) {
    val estNeutre: Boolean get() = !plusDeMarche && !plusDeFooting && !plusDeBlocs
}

/** Une proposition de séance complète calibrée sur la distance d'une trace GPS. */
data class PropositionSeanceTrace(
    val style: StyleSeanceTrace,
    val seance: Seance,
    val resume: String,
    val description: String,
    val dureeSecondes: Int,
    val distanceEstimeeMetres: Int,
)

/**
 * Construit 4 propositions de séances complètes (Échauffement, Corps, Retour au calme)
 * calibrées sur la distance d'une trace GPS et le [ProfilVitesses] du coureur.
 *
 * Fonction pure, sans dépendance Android.
 */
object GenerateurSeancesPourTrace {

    const val DISTANCE_MIN_METRES = 500
    const val DISTANCE_MAX_METRES = 45_000

    private const val DUREE_TRONCON_MAX_CONTINU = 45 * 60
    private const val SEUIL_DEUX_BLOCS_ALTERNANCE_M = 2_500.0
    private const val SEUIL_DEUX_BLOCS_FRACTIONNE_M = 2_000.0
    private const val SEUIL_DEUX_BLOCS_FARTLEK_M = 2_500.0
    private const val SEUIL_DEUX_BLOCS_ENDURANCE_M = 4_000.0
    private const val PLAFOND_CORPS_FRACTIONNE_M = 5_500.0

    private data class SegmentCycle(
        val poids: Double,
        val allure: Allure,
    )

    /** Génère les 4 propositions de séances calibrées sur [distanceMetres]. */
    fun generer(
        distanceMetres: Int,
        profilVitesses: ProfilVitesses = ProfilVitesses(),
        options: OptionsDosageTrace = OptionsDosageTrace(),
    ): List<PropositionSeanceTrace> = StyleSeanceTrace.entries.map { style ->
        genererPourStyle(style, distanceMetres, profilVitesses, options)
    }

    /** Génère une proposition unique pour [style] calibrée sur [distanceMetres]. */
    fun genererPourStyle(
        style: StyleSeanceTrace,
        distanceMetres: Int,
        profilVitesses: ProfilVitesses = ProfilVitesses(),
        options: OptionsDosageTrace = OptionsDosageTrace(),
    ): PropositionSeanceTrace {
        val distanceCible = distanceMetres.coerceIn(DISTANCE_MIN_METRES, DISTANCE_MAX_METRES)
        val distDouble = distanceCible.toDouble()

        val echauffement = construireEchauffement(style, distDouble, profilVitesses, options)
        val retourAuCalme = construireRetourAuCalme(style, distDouble, profilVitesses, options)
        val distEch = distanceElements(echauffement, profilVitesses)
        val distRet = distanceElements(retourAuCalme, profilVitesses)
        val distCorpsCible = (distDouble - distEch - distRet).coerceAtLeast(distDouble * 0.40)

        val corps = when (style) {
            StyleSeanceTrace.ALTERNANCE_DOUCE -> construireCorpsAlternance(distCorpsCible, profilVitesses, options)
            StyleSeanceTrace.ENDURANCE_CONTINUE -> construireCorpsEndurance(distCorpsCible, profilVitesses, options)
            StyleSeanceTrace.FRACTIONNE_RYTHME -> construireCorpsFractionne(distCorpsCible, profilVitesses, options)
            StyleSeanceTrace.FARTLEK_VARIATIONS -> construireCorpsFartlek(distCorpsCible, profilVitesses, options)
        }

        val distanceFormatee = GeometrieGps.formaterDistance(distanceCible)
        val seance = Seance(
            nom = "${style.libelle} · $distanceFormatee",
            echauffement = echauffement,
            corps = corps,
            retourAuCalme = retourAuCalme,
        )
        val distanceEstimee = profilVitesses.distanceEstimeeMetres(seance.miseAPlat()).roundToInt()
        return PropositionSeanceTrace(
            style = style,
            seance = seance,
            resume = resumerCorps(corps),
            description = decrireProposition(style, distanceFormatee, options),
            dureeSecondes = seance.dureeTotaleSecondes,
            distanceEstimeeMetres = distanceEstimee,
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Échauffement et retour au calme
    // ─────────────────────────────────────────────────────────────────────────

    private fun construireEchauffement(
        style: StyleSeanceTrace,
        distanceTotale: Double,
        profil: ProfilVitesses,
        options: OptionsDosageTrace,
    ): List<Element> {
        val marche = options.plusDeMarche
        val footing = options.plusDeFooting
        val dureeMin = if (distanceTotale < 1_000.0) 25 else 45

        return when (style) {
            StyleSeanceTrace.ALTERNANCE_DOUCE -> {
                val frac = when {
                    marche && !footing -> 0.17
                    footing && !marche -> 0.08
                    else -> 0.12
                }
                val maxSec = if (marche) 480 else 360
                listOf(etapePourDistance(distanceTotale * frac, Allure.MARCHE, profil, dureeMin, maxSec))
            }

            StyleSeanceTrace.ENDURANCE_CONTINUE -> when {
                marche && footing -> {
                    val dMarche = distanceTotale * 0.10
                    val dFoot = distanceTotale * 0.08
                    listOf(
                        etapePourDistance(dMarche, Allure.MARCHE, profil, dureeMin, 300),
                        etapePourDistance(dFoot, Allure.FOOTING, profil, dureeMin, 300),
                    )
                }
                footing -> listOf(etapePourDistance(distanceTotale * 0.10, Allure.FOOTING, profil, dureeMin, 300))
                marche -> listOf(etapePourDistance(distanceTotale * 0.17, Allure.MARCHE, profil, dureeMin, 480))
                else -> listOf(etapePourDistance(distanceTotale * 0.11, Allure.MARCHE, profil, dureeMin, 300))
            }

            StyleSeanceTrace.FRACTIONNE_RYTHME -> when {
                marche && distanceTotale >= 2_000.0 -> listOf(
                    etapePourDistance(distanceTotale * 0.08, Allure.MARCHE, profil, 45, 240),
                    etapePourDistance(distanceTotale * 0.12, Allure.FOOTING, profil, 60, 420),
                )
                marche -> listOf(etapePourDistance(distanceTotale * 0.18, Allure.MARCHE, profil, dureeMin, 240))
                footing -> listOf(etapePourDistance(distanceTotale * 0.22, Allure.FOOTING, profil, dureeMin, 720))
                else -> listOf(etapePourDistance(distanceTotale * 0.17, Allure.FOOTING, profil, dureeMin, 600))
            }

            StyleSeanceTrace.FARTLEK_VARIATIONS -> when {
                marche && distanceTotale >= 2_000.0 -> listOf(
                    etapePourDistance(distanceTotale * 0.08, Allure.MARCHE, profil, 45, 240),
                    etapePourDistance(distanceTotale * 0.11, Allure.FOOTING, profil, 60, 360),
                )
                marche -> listOf(etapePourDistance(distanceTotale * 0.17, Allure.MARCHE, profil, dureeMin, 240))
                footing -> listOf(etapePourDistance(distanceTotale * 0.20, Allure.FOOTING, profil, dureeMin, 660))
                else -> listOf(etapePourDistance(distanceTotale * 0.15, Allure.FOOTING, profil, dureeMin, 540))
            }
        }
    }

    private fun construireRetourAuCalme(
        style: StyleSeanceTrace,
        distanceTotale: Double,
        profil: ProfilVitesses,
        options: OptionsDosageTrace,
    ): List<Element> {
        val marche = options.plusDeMarche
        val footing = options.plusDeFooting
        val dureeMin = if (distanceTotale < 1_000.0) 25 else 45

        val frac = when {
            marche -> 0.15
            footing -> 0.07
            style == StyleSeanceTrace.FRACTIONNE_RYTHME -> 0.12
            else -> 0.10
        }
        val maxSec = when {
            marche -> 450
            footing -> 210
            else -> 330
        }
        return listOf(etapePourDistance(distanceTotale * frac, Allure.MARCHE, profil, dureeMin, maxSec))
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Corps de séance par style
    // ─────────────────────────────────────────────────────────────────────────

    private fun construireCorpsAlternance(
        distCorps: Double,
        profil: ProfilVitesses,
        options: OptionsDosageTrace,
    ): List<Element> {
        val segments = when {
            options.plusDeMarche && options.plusDeFooting -> listOf(
                SegmentCycle(0.54, Allure.FOOTING),
                SegmentCycle(0.46, Allure.MARCHE),
            )
            options.plusDeMarche -> listOf(
                SegmentCycle(0.42, Allure.FOOTING),
                SegmentCycle(0.58, Allure.MARCHE),
            )
            options.plusDeFooting -> listOf(
                SegmentCycle(0.78, Allure.FOOTING),
                SegmentCycle(0.22, Allure.MARCHE),
            )
            else -> listOf(
                SegmentCycle(0.62, Allure.FOOTING),
                SegmentCycle(0.38, Allure.MARCHE),
            )
        }

        val dureeCycleBase = when {
            distCorps < 1_000.0 -> 90.0
            distCorps < 2_500.0 -> 150.0
            distCorps < 8_000.0 -> 210.0
            else -> 300.0
        }
        val dureeCycle = if (options.plusDeBlocs) (dureeCycleBase * 0.60).coerceAtLeast(50.0) else dureeCycleBase
        val deuxBlocs = options.plusDeBlocs && distCorps >= SEUIL_DEUX_BLOCS_ALTERNANCE_M
        val allureTransition = if (options.plusDeFooting && !options.plusDeMarche) Allure.FOOTING else Allure.MARCHE

        return construireBlocsCalibres(
            distCible = distCorps,
            segments = segments,
            dureeCycleCibleSec = dureeCycle,
            profil = profil,
            deuxBlocsSouhaites = deuxBlocs,
            allureTransition = allureTransition,
            forcerPlusDeReps = options.plusDeBlocs,
        )
    }

    private fun construireCorpsEndurance(
        distCorps: Double,
        profil: ProfilVitesses,
        options: OptionsDosageTrace,
    ): List<Element> {
        if (!options.plusDeMarche && !options.plusDeBlocs) {
            return decouperEtapeContinue(distCorps, Allure.FOOTING, profil)
        }

        val segments = when {
            options.plusDeMarche && options.plusDeBlocs -> listOf(
                SegmentCycle(0.72, Allure.FOOTING),
                SegmentCycle(0.28, Allure.MARCHE),
            )
            options.plusDeMarche -> listOf(
                SegmentCycle(0.80, Allure.FOOTING),
                SegmentCycle(0.20, Allure.MARCHE),
            )
            else -> listOf(
                SegmentCycle(0.82, Allure.FOOTING),
                SegmentCycle(0.18, Allure.TEMPO),
            )
        }
        val dureeCycleBase = when {
            distCorps < 1_200.0 -> 120.0
            distCorps < 4_000.0 -> 240.0
            else -> 360.0
        }
        val dureeCycle = if (options.plusDeBlocs) (dureeCycleBase * 0.65).coerceAtLeast(60.0) else dureeCycleBase
        val deuxBlocs = options.plusDeBlocs && distCorps >= SEUIL_DEUX_BLOCS_ENDURANCE_M
        val allureTransition = if (options.plusDeMarche) Allure.MARCHE else Allure.FOOTING

        return construireBlocsCalibres(
            distCible = distCorps,
            segments = segments,
            dureeCycleCibleSec = dureeCycle,
            profil = profil,
            deuxBlocsSouhaites = deuxBlocs,
            allureTransition = allureTransition,
            forcerPlusDeReps = options.plusDeBlocs,
        )
    }

    private fun construireCorpsFractionne(
        distCorps: Double,
        profil: ProfilVitesses,
        options: OptionsDosageTrace,
    ): List<Element> {
        val segments = when {
            options.plusDeMarche && options.plusDeFooting -> listOf(
                SegmentCycle(0.36, Allure.VITE),
                SegmentCycle(0.32, Allure.FOOTING),
                SegmentCycle(0.32, Allure.MARCHE),
            )
            options.plusDeMarche -> listOf(
                SegmentCycle(0.38, Allure.VITE),
                SegmentCycle(0.62, Allure.MARCHE),
            )
            options.plusDeFooting -> listOf(
                SegmentCycle(0.45, Allure.VITE),
                SegmentCycle(0.55, Allure.FOOTING),
            )
            else -> listOf(
                SegmentCycle(0.50, Allure.VITE),
                SegmentCycle(0.50, Allure.MARCHE),
            )
        }

        val dureeCycleBase = when {
            distCorps < 1_000.0 -> 60.0
            distCorps < 3_000.0 -> 90.0
            else -> 120.0
        }
        val dureeCycle = if (options.plusDeBlocs) (dureeCycleBase * 0.65).coerceAtLeast(40.0) else dureeCycleBase
        val allureTransition = if (options.plusDeFooting && !options.plusDeMarche) Allure.FOOTING else Allure.MARCHE

        // Sur les longues traces, on plafonne le volume de fractionné intense et on complète en Footing.
        if (distCorps > PLAFOND_CORPS_FRACTIONNE_M) {
            val distBlocs = if (options.plusDeBlocs) PLAFOND_CORPS_FRACTIONNE_M * 1.10 else PLAFOND_CORPS_FRACTIONNE_M
            val blocs = construireBlocsCalibres(
                distCible = distBlocs.coerceAtMost(distCorps * 0.75),
                segments = segments,
                dureeCycleCibleSec = dureeCycle,
                profil = profil,
                deuxBlocsSouhaites = true,
                allureTransition = allureTransition,
                forcerPlusDeReps = options.plusDeBlocs,
            )
            val distRestante = (distCorps - distanceElements(blocs, profil)).coerceAtLeast(200.0)
            val complement = decouperEtapeContinue(distRestante, Allure.FOOTING, profil)
            return blocs + complement
        }

        val deuxBlocs = options.plusDeBlocs && distCorps >= SEUIL_DEUX_BLOCS_FRACTIONNE_M
        return construireBlocsCalibres(
            distCible = distCorps,
            segments = segments,
            dureeCycleCibleSec = dureeCycle,
            profil = profil,
            deuxBlocsSouhaites = deuxBlocs,
            allureTransition = allureTransition,
            forcerPlusDeReps = options.plusDeBlocs,
        )
    }

    private fun construireCorpsFartlek(
        distCorps: Double,
        profil: ProfilVitesses,
        options: OptionsDosageTrace,
    ): List<Element> {
        val segmentsBloc1 = when {
            options.plusDeMarche && options.plusDeFooting -> listOf(
                SegmentCycle(0.28, Allure.TEMPO),
                SegmentCycle(0.44, Allure.FOOTING),
                SegmentCycle(0.28, Allure.MARCHE),
            )
            options.plusDeMarche -> listOf(
                SegmentCycle(0.42, Allure.TEMPO),
                SegmentCycle(0.26, Allure.FOOTING),
                SegmentCycle(0.32, Allure.MARCHE),
            )
            options.plusDeFooting -> listOf(
                SegmentCycle(0.30, Allure.TEMPO),
                SegmentCycle(0.70, Allure.FOOTING),
            )
            distCorps >= 2_500.0 -> listOf(
                SegmentCycle(0.42, Allure.TEMPO),
                SegmentCycle(0.18, Allure.VITE),
                SegmentCycle(0.40, Allure.FOOTING),
            )
            else -> listOf(
                SegmentCycle(0.50, Allure.TEMPO),
                SegmentCycle(0.50, Allure.FOOTING),
            )
        }

        val dureeCycleBase = when {
            distCorps < 1_000.0 -> 90.0
            distCorps < 3_000.0 -> 180.0
            distCorps < 9_000.0 -> 270.0
            else -> 360.0
        }
        val dureeCycle = if (options.plusDeBlocs) (dureeCycleBase * 0.62).coerceAtLeast(60.0) else dureeCycleBase
        val deuxBlocs = options.plusDeBlocs && distCorps >= SEUIL_DEUX_BLOCS_FARTLEK_M
        val allureTransition = if (options.plusDeMarche) Allure.MARCHE else Allure.FOOTING

        if (deuxBlocs) {
            val segmentsBloc2 = when {
                options.plusDeMarche && options.plusDeFooting -> listOf(
                    SegmentCycle(0.25, Allure.VITE),
                    SegmentCycle(0.45, Allure.FOOTING),
                    SegmentCycle(0.30, Allure.MARCHE),
                )
                options.plusDeMarche -> listOf(
                    SegmentCycle(0.32, Allure.VITE),
                    SegmentCycle(0.28, Allure.FOOTING),
                    SegmentCycle(0.40, Allure.MARCHE),
                )
                options.plusDeFooting -> listOf(
                    SegmentCycle(0.25, Allure.VITE),
                    SegmentCycle(0.75, Allure.FOOTING),
                )
                else -> listOf(
                    SegmentCycle(0.40, Allure.VITE),
                    SegmentCycle(0.60, Allure.FOOTING),
                )
            }
            val transition = etapePourDistance(distCorps * 0.08, allureTransition, profil, 45, 180)
            val distUtile = (distCorps - distanceElement(transition, profil)).coerceAtLeast(distCorps * 0.70)
            val bloc1 = construireBlocUnique(distUtile * 0.55, segmentsBloc1, dureeCycle, profil, minReps = 2)
            val reste = (distUtile - distanceElement(bloc1, profil)).coerceAtLeast(distUtile * 0.30)
            val bloc2 = construireBlocUnique(reste, segmentsBloc2, (dureeCycle * 0.75).coerceAtLeast(50.0), profil, minReps = 2)
            return listOf(bloc1, transition, bloc2)
        }

        return construireBlocsCalibres(
            distCible = distCorps,
            segments = segmentsBloc1,
            dureeCycleCibleSec = dureeCycle,
            profil = profil,
            deuxBlocsSouhaites = false,
            allureTransition = allureTransition,
            forcerPlusDeReps = options.plusDeBlocs,
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Outils de calibration de blocs et d'étapes
    // ─────────────────────────────────────────────────────────────────────────

    private fun construireBlocsCalibres(
        distCible: Double,
        segments: List<SegmentCycle>,
        dureeCycleCibleSec: Double,
        profil: ProfilVitesses,
        deuxBlocsSouhaites: Boolean,
        allureTransition: Allure,
        forcerPlusDeReps: Boolean,
    ): List<Element> {
        val vitesseMoyenne = segments.sumOf { it.poids * profil.vitesseMs(it.allure) }
        val dureeTotaleEstimee = distCible / vitesseMoyenne
        val repsEstimees = (dureeTotaleEstimee / dureeCycleCibleSec).roundToInt()

        val nbBlocs = when {
            repsEstimees > 28 -> ceil(repsEstimees / 14.0).toInt().coerceIn(2, 4)
            deuxBlocsSouhaites && repsEstimees >= 4 -> 2
            else -> 1
        }
        if (nbBlocs == 1) {
            val minReps = if (forcerPlusDeReps) 3 else REPETITIONS_MIN
            return listOf(construireBlocUnique(distCible, segments, dureeCycleCibleSec, profil, minReps = minReps))
        }

        val transition = etapePourDistance(distCible * 0.06 / (nbBlocs - 1), allureTransition, profil, 45, 180)
        val distTransitions = distanceElement(transition, profil) * (nbBlocs - 1)
        val distBlocsTotale = (distCible - distTransitions).coerceAtLeast(distCible * 0.75)

        val elements = mutableListOf<Element>()
        var distRestante = distBlocsTotale
        for (i in 0 until nbBlocs) {
            val blocsRestants = nbBlocs - i
            val distCeBloc = distRestante / blocsRestants
            val bloc = construireBlocUnique(distCeBloc, segments, dureeCycleCibleSec, profil, minReps = REPETITIONS_MIN)
            elements += bloc
            distRestante = (distRestante - distanceElement(bloc, profil)).coerceAtLeast(100.0)
            if (i < nbBlocs - 1) {
                elements += Etape(dureeSecondes = transition.dureeSecondes, allure = transition.allure)
            }
        }
        return elements
    }

    private fun construireBlocUnique(
        distCible: Double,
        segments: List<SegmentCycle>,
        dureeCycleCibleSec: Double,
        profil: ProfilVitesses,
        minReps: Int,
    ): Bloc {
        val vitesseMoyenne = segments.sumOf { it.poids * profil.vitesseMs(it.allure) }
        val dureeTotaleExacte = distCible / vitesseMoyenne

        // Borne max de répétitions garantissant que chaque étape reste >= DUREE_ETAPE_MIN.
        val poidsMin = segments.minOf { it.poids }
        val maxRepsPossible = (dureeTotaleExacte * poidsMin / DUREE_ETAPE_MIN).toInt()
            .coerceIn(REPETITIONS_MIN, REPETITIONS_MAX)
        val minRepsEffectif = minReps.coerceIn(REPETITIONS_MIN, maxRepsPossible)
        val reps = (dureeTotaleExacte / dureeCycleCibleSec).roundToInt()
            .coerceIn(minRepsEffectif, maxRepsPossible.coerceAtMost(25))

        val dureeCycleExacte = dureeTotaleExacte / reps
        val durees = segments.map { seg ->
            arrondirDuree(dureeCycleExacte * seg.poids).coerceIn(DUREE_ETAPE_MIN, DUREE_ETAPE_MAX)
        }.toMutableList()

        // Affinage fin sur l'étape au plus grand poids pour coller précisément à la distance cible.
        val idxPrincipal = segments.indices.maxBy { segments[it].poids }
        val distActuelle = reps * segments.indices.sumOf { i -> durees[i] * profil.vitesseMs(segments[i].allure) }
        val ecartMetres = distCible - distActuelle
        val vPrincipale = profil.vitesseMs(segments[idxPrincipal].allure)
        val pasAffinage = if (durees[idxPrincipal] < 120) 5 else 15
        val deltaSec = arrondirAuMultiple(ecartMetres / (reps * vPrincipale), pasAffinage)
        val candidat = (durees[idxPrincipal] + deltaSec).coerceIn(DUREE_ETAPE_MIN, DUREE_ETAPE_MAX)
        val distCandidat = distActuelle + reps * (candidat - durees[idxPrincipal]) * vPrincipale
        if (abs(distCible - distCandidat) < abs(ecartMetres)) {
            durees[idxPrincipal] = candidat
        }

        val etapes = segments.mapIndexed { idx, seg ->
            Etape(dureeSecondes = durees[idx], allure = seg.allure)
        }
        return Bloc(repetitions = reps, etapes = etapes)
    }

    private fun decouperEtapeContinue(
        distCible: Double,
        allure: Allure,
        profil: ProfilVitesses,
    ): List<Element> {
        val dureeExacte = distCible / profil.vitesseMs(allure)
        val dureeTotale = arrondirDuree(dureeExacte).coerceAtLeast(DUREE_ETAPE_MIN)
        if (dureeTotale <= DUREE_ETAPE_MAX) {
            return listOf(Etape(dureeSecondes = dureeTotale, allure = allure))
        }
        val nbTroncons = ceil(dureeTotale.toDouble() / DUREE_TRONCON_MAX_CONTINU).toInt().coerceAtLeast(2)
        val dureeBase = arrondirAuMultiple(dureeTotale.toDouble() / nbTroncons, 30)
            .coerceIn(DUREE_ETAPE_MIN, DUREE_ETAPE_MAX)
        val resultat = mutableListOf<Element>()
        var restant = dureeTotale
        for (i in 0 until nbTroncons) {
            val d = if (i == nbTroncons - 1) {
                restant.coerceIn(DUREE_ETAPE_MIN, DUREE_ETAPE_MAX)
            } else {
                dureeBase
            }
            resultat += Etape(dureeSecondes = d, allure = allure)
            restant -= d
        }
        return resultat
    }

    private fun etapePourDistance(
        distCible: Double,
        allure: Allure,
        profil: ProfilVitesses,
        minSec: Int,
        maxSec: Int,
    ): Etape {
        val dureeExacte = distCible / profil.vitesseMs(allure)
        val duree = arrondirDuree(dureeExacte)
            .coerceIn(minSec.coerceAtLeast(DUREE_ETAPE_MIN), maxSec.coerceAtMost(DUREE_ETAPE_MAX))
        return Etape(dureeSecondes = duree, allure = allure)
    }

    private fun distanceElements(elements: List<Element>, profil: ProfilVitesses): Double =
        elements.sumOf { distanceElement(it, profil) }

    private fun distanceElement(element: Element, profil: ProfilVitesses): Double = when (element) {
        is Etape -> element.dureeSecondes * profil.vitesseMs(element.allure)
        is Bloc -> element.repetitions * element.etapes.sumOf { it.dureeSecondes * profil.vitesseMs(it.allure) }
    }

    private fun arrondirDuree(secondes: Double): Int {
        val pas = when {
            secondes < 60.0 -> 5
            secondes < 300.0 -> 15
            else -> 30
        }
        return arrondirAuMultiple(secondes, pas)
    }

    private fun arrondirAuMultiple(valeur: Double, pas: Int): Int =
        ((valeur / pas).roundToInt()) * pas

    // ─────────────────────────────────────────────────────────────────────────
    // Libellés lisibles pour l'UI
    // ─────────────────────────────────────────────────────────────────────────

    private fun resumerCorps(corps: List<Element>): String {
        if (corps.all { it is Etape && it.allure == Allure.FOOTING }) {
            val total = corps.sumOf { it.dureeSecondes() }
            return "${Duree.courte(total)} de Footing en continu"
        }
        val blocs = corps.filterIsInstance<Bloc>()
        if (blocs.size == 1 && corps.size == 1) {
            return formaterBloc(blocs.first())
        }
        if (blocs.size >= 2) {
            val memesAllures = blocs.map { b -> b.etapes.map { it.dureeSecondes to it.allure } }.distinct().size == 1
            if (memesAllures) {
                val base = formaterBloc(blocs.first())
                val complement = corps.filterIsInstance<Etape>()
                    .filter { it.allure == Allure.FOOTING && it.dureeSecondes >= 300 }
                    .sumOf { it.dureeSecondes }
                val suite = if (complement > 0) " + ${Duree.courte(complement)} Footing" else ""
                return "${blocs.size} blocs de $base$suite"
            }
            return blocs.joinToString(" + ") { formaterBloc(it) }
        }
        return corps.joinToString(" · ") { el ->
            when (el) {
                is Etape -> "${Duree.courte(el.dureeSecondes)} ${el.allure.libelle}"
                is Bloc -> formaterBloc(el)
            }
        }
    }

    private fun formaterBloc(bloc: Bloc): String {
        val contenu = bloc.etapes.joinToString(" / ") { "${Duree.courte(it.dureeSecondes)} ${it.allure.libelle}" }
        return "${bloc.repetitions} × ($contenu)"
    }

    private fun decrireProposition(
        style: StyleSeanceTrace,
        distanceFormatee: String,
        options: OptionsDosageTrace,
    ): String {
        val base = when (style) {
            StyleSeanceTrace.ALTERNANCE_DOUCE ->
                "Alternance régulière entre footing léger et marche, calibrée sur $distanceFormatee."
            StyleSeanceTrace.ENDURANCE_CONTINUE ->
                "Sortie fluide en endurance fondamentale, calée sur $distanceFormatee."
            StyleSeanceTrace.FRACTIONNE_RYTHME ->
                "Accélérations dynamiques et pauses contrôlées pour couvrir $distanceFormatee."
            StyleSeanceTrace.FARTLEK_VARIATIONS ->
                "Changements de rythme ludiques entre Tempo, Vite et Footing sur $distanceFormatee."
        }
        if (options.estNeutre) return base
        val ajustements = buildList {
            if (options.plusDeMarche) add("+ de marche")
            if (options.plusDeFooting) add("+ de footing")
            if (options.plusDeBlocs) add("+ de blocs")
        }.joinToString(", ")
        return "$base Dosage ajusté : $ajustements."
    }
}
