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
        val niveau = estimerNiveau(
            nbTerminees = terminees.size,
            tauxReussite = tauxReussite,
            dureeMax = dureeMax,
            minutes10j = minutes10j,
            sorties10j = sorties10j,
            vitesseFooting = vitesses.vitesseKmh(Allure.FOOTING),
            vitesseMoyenneRecente = vitesseMoyenneRecente,
            joursDepuis = joursDepuis,
        )

        val (tendance, coeff, etiquette, raison) = evaluerTendanceCharge(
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
            tendance = tendance,
            coefficientCharge = coeff,
            sorties10Jours = sorties10j,
            minutes10Jours = minutes10j,
            km10Jours = km10j,
            dureeMaxSecondes = dureeMax,
            tauxReussitePourcent = (tauxReussite * 100).roundToInt(),
            vitesseMoyenneKmh = vitesseMoyenneRecente?.let { (it * 10.0).roundToInt() / 10.0 },
            gainVitessePourcent = gainVitessePourcent,
            joursDepuisDerniere = joursDepuis,
            raison = raison,
            etiquetteCharge = etiquette,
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

    private fun estimerNiveau(
        nbTerminees: Int,
        tauxReussite: Double,
        dureeMax: Int,
        minutes10j: Int,
        sorties10j: Int,
        vitesseFooting: Double,
        vitesseMoyenneRecente: Double?,
        joursDepuis: Int,
    ): Niveau {
        var niveau = when {
            nbTerminees >= 10 && tauxReussite >= 0.80 &&
                (dureeMax >= 45 * 60 || minutes10j >= 210) &&
                (sorties10j >= 5 || vitesseFooting >= 10.5 || (vitesseMoyenneRecente ?: 0.0) >= 10.2) ->
                Niveau.CONFIRME
            nbTerminees >= 5 && tauxReussite >= 0.75 &&
                (dureeMax >= 32 * 60 || minutes10j >= 135 || (sorties10j >= 5 && dureeMax >= 25 * 60) || vitesseFooting >= 9.2) ->
                Niveau.INTERMEDIAIRE
            nbTerminees >= 3 && (dureeMax >= 22 * 60 || minutes10j >= 80 || vitesseFooting >= 8.4) ->
                Niveau.DEBUTANT
            else -> Niveau.TRES_DEBUTANT
        }
        if (joursDepuis >= 2 * FENETRE_JOURS && niveau.ordinal > 0) {
            niveau = Niveau.entries[niveau.ordinal - 1]
        }
        return niveau
    }

    private fun evaluerTendanceCharge(
        triees: List<Sortie>,
        debutPlageActuelle: Long,
        nbTerminees: Int,
        echantillonReussiteTaille: Int,
        tauxReussite: Double,
        sorties10j: Int,
        minutes10j: Int,
        gainVitessePourcent: Int?,
        joursDepuis: Int,
        niveau: Niveau,
    ): Quad<TendanceCharge, Double, String?, String> {
        val grosElan = nbTerminees >= 3 && tauxReussite >= 0.85 &&
            (sorties10j >= 6 || ((gainVitessePourcent ?: 0) >= 10 && sorties10j >= 4) || minutes10j >= 200)
        val elanModere = nbTerminees >= 3 && tauxReussite >= 0.80 &&
            (sorties10j >= 5 || ((gainVitessePourcent ?: 0) >= 6 && sorties10j >= 3))
        val repriseNecessaire = joursDepuis >= FENETRE_JOURS ||
            (echantillonReussiteTaille >= 3 && tauxReussite < 0.65)
        val derniere = triees.firstOrNull()
        val rpeDerniere = RessentiSortie.normaliserRpe(derniere?.ressenti)
        val derniereDansFenetre = derniere != null && derniere.debutEpochMs >= debutPlageActuelle
        val derniereDifficile = derniereDansFenetre && RessentiSortie.estDifficile(rpeDerniere)
        val derniereTresDure = derniereDansFenetre && RessentiSortie.estTresDur(rpeDerniere)
        val nbDifficilesRecentes = triees.take(3).count {
            it.debutEpochMs >= debutPlageActuelle && RessentiSortie.estDifficile(it.ressenti)
        }
        val surchargeRpe = derniereTresDure || nbDifficilesRecentes >= 2

        return when {
            nbTerminees < 3 && !repriseNecessaire -> Quad(
                TendanceCharge.DEMARRAGE,
                1.0,
                null,
                "$nbTerminees sortie(s) terminée(s) : continue sur cette lancée, Fractio ajustera la charge dès la 3e sortie.",
            )
            repriseNecessaire -> Quad(
                TendanceCharge.REPRISE_DOUCE,
                0.85,
                "−15 %",
                if (joursDepuis >= FENETRE_JOURS) {
                    "Aucune sortie sur les 10 derniers jours (dernière il y a $joursDepuis jours) : séances allégées de 15 % pour relancer en douceur."
                } else {
                    "Plusieurs sorties arrêtées récemment (${(tauxReussite * 100).roundToInt()} % terminées) : charge allégée pour retrouver de l'aisance."
                },
            )
            surchargeRpe -> Quad(
                TendanceCharge.REPRISE_DOUCE,
                0.85,
                "−15 %",
                if (derniereTresDure) {
                    "Dernière sortie très dure (RPE 5/5) : charge allégée de 15 % pour bien récupérer."
                } else {
                    "Plusieurs sorties difficiles récemment ($nbDifficilesRecentes des 3 dernières, RPE ≥ 4/5) : charge allégée de 15 % pour éviter la fatigue."
                },
            )
            derniereDifficile -> Quad(
                TendanceCharge.STABLE,
                1.0,
                null,
                "Dernière sortie ressentie difficile (RPE ${rpeDerniere}/5) : charge maintenue sans augmentation pour récupérer.",
            )
            grosElan -> Quad(
                TendanceCharge.MONTEE,
                1.25,
                "+25 %",
                construireRaisonMontee(sorties10j, minutes10j, gainVitessePourcent, niveau, "+25 %"),
            )
            elanModere -> Quad(
                TendanceCharge.MONTEE,
                1.15,
                "+15 %",
                construireRaisonMontee(sorties10j, minutes10j, gainVitessePourcent, niveau, "+15 %"),
            )
            else -> Quad(
                TendanceCharge.STABLE,
                1.0,
                null,
                "Rythme régulier ($sorties10j sortie${if (sorties10j > 1) "s" else ""}, $minutes10j min sur 10 j) : progression calibrée sur le niveau ${niveau.libelle}.",
            )
        }
    }

    private fun construireRaisonMontee(
        sorties10j: Int,
        minutes10j: Int,
        gainVitessePourcent: Int?,
        niveau: Niveau,
        bonus: String,
    ): String = buildString {
        val morceaux = mutableListOf<String>()
        when {
            sorties10j >= 5 -> morceaux += "$sorties10j sorties / 10 j"
            minutes10j >= 200 -> morceaux += "$minutes10j min / 10 j"
        }
        if (gainVitessePourcent != null && gainVitessePourcent >= 5) morceaux += "+$gainVitessePourcent % de vitesse"
        if (morceaux.isNotEmpty()) {
            append(morceaux.joinToString(" et "))
            append(" : ")
        }
        append("niveau ${niveau.libelle} et séances renforcées ($bonus).")
    }

    private fun estValideGps(s: Sortie): Boolean = (s.distanceMetres ?: 0) >= 300 && s.dureeSecondes >= 180

    private fun vitesseMoyenneKmh(sorties: List<Sortie>): Double? {
        val d = sorties.sumOf { it.distanceMetres ?: 0 }
        val t = sorties.sumOf { it.dureeSecondes }
        return if (t > 0 && d > 0) (d.toDouble() / t) * 3.6 else null
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
