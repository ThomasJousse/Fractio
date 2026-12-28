package fr.fractio.core

import kotlin.math.roundToInt

/** Résultat d'évaluation de la tendance de charge et de son explication utilisateur. */
internal data class EvaluationCharge(
    val tendance: TendanceCharge,
    val coefficient: Double,
    val etiquette: String?,
    val raison: String,
)

/** Règles pures d'estimation du niveau et de la dynamique de charge (incluant le RPE). */
internal object EvaluateurProgression {

    fun estimerNiveau(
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
        if (joursDepuis >= 2 * AnalyseurProgression.FENETRE_JOURS && niveau.ordinal > 0) {
            niveau = Niveau.entries[niveau.ordinal - 1]
        }
        return niveau
    }

    fun evaluerTendanceCharge(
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
    ): EvaluationCharge {
        val grosElan = nbTerminees >= 3 && tauxReussite >= 0.85 &&
            (sorties10j >= 6 || ((gainVitessePourcent ?: 0) >= 10 && sorties10j >= 4) || minutes10j >= 200)
        val elanModere = nbTerminees >= 3 && tauxReussite >= 0.80 &&
            (sorties10j >= 5 || ((gainVitessePourcent ?: 0) >= 6 && sorties10j >= 3))
        val repriseNecessaire = joursDepuis >= AnalyseurProgression.FENETRE_JOURS ||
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
            nbTerminees < 3 && !repriseNecessaire -> EvaluationCharge(
                TendanceCharge.DEMARRAGE,
                1.0,
                null,
                "$nbTerminees sortie(s) terminée(s) : continue sur cette lancée, Fractio ajustera la charge dès la 3e sortie.",
            )
            repriseNecessaire -> EvaluationCharge(
                TendanceCharge.REPRISE_DOUCE,
                0.85,
                "−15 %",
                if (joursDepuis >= AnalyseurProgression.FENETRE_JOURS) {
                    "Aucune sortie sur les 10 derniers jours (dernière il y a $joursDepuis jours) : séances allégées de 15 % pour relancer en douceur."
                } else {
                    "Plusieurs sorties arrêtées récemment (${(tauxReussite * 100).roundToInt()} % terminées) : charge allégée pour retrouver de l'aisance."
                },
            )
            surchargeRpe -> EvaluationCharge(
                TendanceCharge.REPRISE_DOUCE,
                0.85,
                "−15 %",
                if (derniereTresDure) {
                    "Dernière sortie très dure (RPE 5/5) : charge allégée de 15 % pour bien récupérer."
                } else {
                    "Plusieurs sorties difficiles récemment ($nbDifficilesRecentes des 3 dernières, RPE ≥ 4/5) : charge allégée de 15 % pour éviter la fatigue."
                },
            )
            derniereDifficile -> EvaluationCharge(
                TendanceCharge.STABLE,
                1.0,
                null,
                "Dernière sortie ressentie difficile (RPE ${rpeDerniere}/5) : charge maintenue sans augmentation pour récupérer.",
            )
            grosElan -> EvaluationCharge(
                TendanceCharge.MONTEE,
                1.25,
                "+25 %",
                construireRaisonMontee(sorties10j, minutes10j, gainVitessePourcent, niveau, "+25 %"),
            )
            elanModere -> EvaluationCharge(
                TendanceCharge.MONTEE,
                1.15,
                "+15 %",
                construireRaisonMontee(sorties10j, minutes10j, gainVitessePourcent, niveau, "+15 %"),
            )
            else -> EvaluationCharge(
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
}
