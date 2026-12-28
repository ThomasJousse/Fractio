package fr.fractio.core

import kotlin.math.roundToInt

/**
 * Moteur d'analyse et d'adaptation progressive : ajuste le niveau suggéré, l'ordre des plans
 * et le volume des séances selon la fréquence réelle, les durées tenues, le taux de réussite,
 * le ressenti (RPE) et l'évolution des vitesses GPS.
 */
object AnalyseurProgression {

    const val FENETRE_JOURS = 10
    private const val JOUR_MS = 86_400_000L
    private const val FENETRE_MS = FENETRE_JOURS * JOUR_MS

    fun analyser(
        journal: List<Sortie>,
        vitesses: ProfilVitesses,
        maintenantEpochMs: Long,
    ): ProfilProgression {
        val triees = journal.sortedByDescending { it.debutEpochMs }
        val terminees = triees.filter { it.terminee }

        if (triees.isEmpty()) {
            return ProfilProgression(
                niveauEstime = Niveau.TRES_DEBUTANT,
                tendance = TendanceCharge.DEMARRAGE,
                coefficientCharge = 1.0,
                sorties10Jours = 0,
                minutes10Jours = 0,
                km10Jours = null,
                dureeMaxSecondes = 0,
                tauxReussitePourcent = 100,
                vitesseMoyenneKmh = null,
                gainVitessePourcent = null,
                joursDepuisDerniere = null,
                raison = "Démarre à ton rythme : Fractio adaptera automatiquement les propositions dès tes premières sorties.",
                etiquetteCharge = null,
            )
        }

        val debutPlageActuelle = maintenantEpochMs - FENETRE_MS
        val debutPlagePrecedente = maintenantEpochMs - 2L * FENETRE_MS
        val plageActuelle = triees.filter { it.debutEpochMs >= debutPlageActuelle }
        val plageActuelleTerminees = plageActuelle.filter { it.terminee }
        val plagePrecedenteTerminees = triees.filter {
            it.debutEpochMs in debutPlagePrecedente until debutPlageActuelle && it.terminee
        }

        val sorties10j = plageActuelleTerminees.size
        val minutes10j = (plageActuelleTerminees.sumOf { it.dureeSecondes } / 60.0).roundToInt()
        val plageActuelleGps = plageActuelleTerminees.filter { estValideGps(it) }
        val plagePrecedenteGps = plagePrecedenteTerminees.filter { estValideGps(it) }
        val km10j = if (plageActuelleGps.isNotEmpty()) {
            val totalKm = plageActuelleGps.sumOf { (it.distanceMetres ?: 0) } / 1000.0
            (totalKm * 10.0).roundToInt() / 10.0
        } else {
            null
        }

        val dureeMax = terminees.maxOfOrNull { it.dureeSecondes } ?: 0
        val echantillonReussite = if (plageActuelle.size >= 3) plageActuelle else triees.take(10)
        val tauxReussite = if (echantillonReussite.isEmpty()) {
            1.0
        } else {
            echantillonReussite.count { it.terminee }.toDouble() / echantillonReussite.size
        }
        val joursDepuis = ((maintenantEpochMs - triees.first().debutEpochMs) / JOUR_MS).toInt().coerceAtLeast(0)

        val toutesGps = terminees.filter { estValideGps(it) }
        val vitesseMoyenneRecente = when {
            plageActuelleGps.isNotEmpty() -> vitesseMoyenneKmh(plageActuelleGps)
            toutesGps.isNotEmpty() -> vitesseMoyenneKmh(toutesGps.take(4))
            else -> null
        }
        val gainVitessePourcent = calculerGainVitesse(plageActuelleGps, plagePrecedenteGps, toutesGps, vitesses)
        val niveau = EvaluateurProgression.estimerNiveau(
            nbTerminees = terminees.size,
            tauxReussite = tauxReussite,
            dureeMax = dureeMax,
            minutes10j = minutes10j,
            sorties10j = sorties10j,
            vitesseFooting = vitesses.vitesseKmh(Allure.FOOTING),
            vitesseMoyenneRecente = vitesseMoyenneRecente,
            joursDepuis = joursDepuis,
        )

        val evaluation = EvaluateurProgression.evaluerTendanceCharge(
            triees = triees,
            debutPlageActuelle = debutPlageActuelle,
            nbTerminees = terminees.size,
            echantillonReussiteTaille = echantillonReussite.size,
            tauxReussite = tauxReussite,
            sorties10j = sorties10j,
            minutes10j = minutes10j,
            gainVitessePourcent = gainVitessePourcent,
            joursDepuis = joursDepuis,
            niveau = niveau,
        )

        return ProfilProgression(
            niveauEstime = niveau,
            tendance = evaluation.tendance,
            coefficientCharge = evaluation.coefficient,
            sorties10Jours = sorties10j,
            minutes10Jours = minutes10j,
            km10Jours = km10j,
            dureeMaxSecondes = dureeMax,
            tauxReussitePourcent = (tauxReussite * 100).roundToInt(),
            vitesseMoyenneKmh = vitesseMoyenneRecente?.let { (it * 10.0).roundToInt() / 10.0 },
            gainVitessePourcent = gainVitessePourcent,
            joursDepuisDerniere = joursDepuis,
            raison = evaluation.raison,
            etiquetteCharge = evaluation.etiquette,
        )
    }

    /**
     * Adapte le corps d'une séance au coefficient de charge [coefficient] (ex. 0,85 ou 1,15 ou 1,25)
     * en gardant des durées propres (arrondies à 30 s / 1 min) et sans toucher à l'échauffement ni au retour au calme.
     */
    fun adapterSeance(seance: Seance, coefficient: Double): Seance =
        AdaptationSeance.adapter(seance, coefficient)

    /** Retourne l'identifiant d'origine d'une séance éventuellement adaptée (`adapt-<id>-<coeff>`). */
    fun idSeanceOriginale(seanceId: String): String =
        AdaptationSeance.idSeanceOriginale(seanceId)

    /** Construit la recommandation complète pour aujourd'hui et trie plans & circuits par pertinence. */
    fun recommander(
        journal: List<Sortie>,
        vitesses: ProfilVitesses,
        cochees: Set<String>,
        decochees: Set<String>,
        maintenantEpochMs: Long,
    ): Recommandation = RecommandeurProgression.recommander(
        profil = analyser(journal, vitesses, maintenantEpochMs),
        journal = journal,
        cochees = cochees,
        decochees = decochees,
        maintenantEpochMs = maintenantEpochMs,
    )

    private fun calculerGainVitesse(
        plageActuelleGps: List<Sortie>,
        plagePrecedenteGps: List<Sortie>,
        toutesGps: List<Sortie>,
        vitesses: ProfilVitesses,
    ): Int? = when {
        plageActuelleGps.isNotEmpty() && plagePrecedenteGps.isNotEmpty() -> {
            val vRec = vitesseMoyenneKmh(plageActuelleGps)
            val vAnc = vitesseMoyenneKmh(plagePrecedenteGps)
            if (vRec != null && vAnc != null && vAnc > 0.1) (((vRec - vAnc) / vAnc) * 100.0).roundToInt() else null
        }
        toutesGps.size >= 4 -> {
            val vRec = vitesseMoyenneKmh(toutesGps.take(2))
            val vAnc = vitesseMoyenneKmh(toutesGps.drop(2).take(4))
            if (vRec != null && vAnc != null && vAnc > 0.1) (((vRec - vAnc) / vAnc) * 100.0).roundToInt() else null
        }
        else -> {
            val baseFooting = ProfilVitesses.DEFAUT.getValue(Allure.FOOTING)
            val courantFooting = vitesses.vitesseKmh(Allure.FOOTING)
            val delta = (((courantFooting - baseFooting) / baseFooting) * 100.0).roundToInt()
            if (delta != 0) delta else null
        }
    }

    private fun estValideGps(s: Sortie): Boolean = (s.distanceMetres ?: 0) >= 300 && s.dureeSecondes >= 180

    private fun vitesseMoyenneKmh(sorties: List<Sortie>): Double? {
        val d = sorties.sumOf { it.distanceMetres ?: 0 }
        val t = sorties.sumOf { it.dureeSecondes }
        return if (t > 0 && d > 0) (d.toDouble() / t) * 3.6 else null
    }
}
