package fr.fractio.core

import java.util.Locale

/** Construit la recommandation du jour et trie plans & circuits selon le profil de progression. */
internal object RecommandeurProgression {

    fun recommander(
        profil: ProfilProgression,
        journal: List<Sortie>,
        cochees: Set<String>,
        decochees: Set<String>,
        maintenantEpochMs: Long,
    ): Recommandation {
        val suivi = SuiviJournal(journal)
        fun estFaite(s: Seance) = suivi.estFaite(s, cochees, decochees)

        val plansTries = Catalogue.plans.sortedWith(
            compareBy<PlanEntrainement> { distanceNiveau(it.niveau, profil.niveauEstime, profil.tendance) }
                .thenBy { plan ->
                    val nbFaites = plan.toutesLesSeances.count { estFaite(it.seance) }
                    when {
                        nbFaites in 1 until plan.nombreSeances -> 0
                        nbFaites == 0 -> 1
                        else -> 2
                    }
                },
        )
        val circuitsTries = Catalogue.circuits.sortedBy { distanceNiveau(it.niveau, profil.niveauEstime, profil.tendance) }

        val derniere = journal.maxByOrNull { it.debutEpochMs }
        val rpeDerniere = RessentiSortie.normaliserRpe(derniere?.ressenti)
        val derniereRecente = derniere != null &&
            (maintenantEpochMs - derniere.debutEpochMs) in 0..(40L * 3_600_000L)
        val derniereDifficileRecente = derniereRecente && RessentiSortie.estDifficile(rpeDerniere)
        val derniereIntenseRecente = derniereRecente &&
            (estNomIntense(derniere.nomSeance) || derniereDifficileRecente)

        val seanceDuJour = if (derniereIntenseRecente) {
            recommanderRecuperation(profil, circuitsTries, derniere, rpeDerniere, derniereDifficileRecente)
        } else {
            recommanderProchaineSeance(profil, plansTries, ::estFaite)
        }

        return Recommandation(
            profil = profil,
            seanceDuJour = seanceDuJour,
            plansTries = plansTries,
            circuitsTries = circuitsTries,
        )
    }

    private fun recommanderRecuperation(
        profil: ProfilProgression,
        circuitsTries: List<Circuit>,
        derniere: Sortie,
        rpeDerniere: Int?,
        derniereDifficileRecente: Boolean,
    ): SeanceRecommandee {
        val recup = circuitsTries.firstOrNull {
            it.niveau == profil.niveauEstime &&
                (it.categorie == CategorieCircuit.ENDURANCE || it.categorie == CategorieCircuit.ALTERNANCE)
        } ?: circuitsTries.first { it.categorie == CategorieCircuit.ENDURANCE || it.categorie == CategorieCircuit.ALTERNANCE }
        val adaptee = if (profil.tendance == TendanceCharge.REPRISE_DOUCE) {
            AdaptationSeance.adapter(recup.seance, profil.coefficientCharge)
        } else {
            recup.seance
        }
        val contexte = if (derniereDifficileRecente && rpeDerniere != null) {
            "Récupération active conseillée après « ${derniere.nomSeance} » (ressenti ${RessentiSortie.libelle(rpeDerniere).lowercase(Locale.FRANCE)} · $rpeDerniere/5)"
        } else {
            "Récupération active conseillée après « ${derniere.nomSeance} »"
        }
        return SeanceRecommandee(
            seance = adaptee,
            seanceOriginale = recup.seance,
            titre = recup.seance.nom,
            contexte = contexte,
            badgeAdaptation = "Récupération douce",
        )
    }

    private fun recommanderProchaineSeance(
        profil: ProfilProgression,
        plansTries: List<PlanEntrainement>,
        estFaite: (Seance) -> Boolean,
    ): SeanceRecommandee {
        val planEnCours = plansTries.firstOrNull { plan ->
            val faites = plan.toutesLesSeances.count { estFaite(it.seance) }
            faites in 1 until plan.nombreSeances
        }
        val planCible = planEnCours ?: plansTries.firstOrNull { it.niveau == profil.niveauEstime } ?: plansTries.first()
        val prochaine = planCible.toutesLesSeances.firstOrNull { !estFaite(it.seance) }
            ?: planCible.toutesLesSeances.last()
        val adaptee = AdaptationSeance.adapter(prochaine.seance, profil.coefficientCharge)
        val contexte = if (planEnCours != null) {
            "Suite de « ${planCible.nom} » · ${prochaine.titre}"
        } else {
            "Conseillée pour ton niveau ${profil.niveauEstime.libelle} · ${planCible.nom}"
        }
        return SeanceRecommandee(
            seance = adaptee,
            seanceOriginale = prochaine.seance,
            titre = prochaine.seance.nom,
            contexte = contexte,
            badgeAdaptation = if (adaptee.id != prochaine.seance.id) profil.etiquetteCharge else null,
            planIdAssocie = planCible.id,
        )
    }

    private fun distanceNiveau(candidat: Niveau, estime: Niveau, tendance: TendanceCharge): Int {
        val diff = candidat.ordinal - estime.ordinal
        return when {
            diff == 0 -> 0
            tendance == TendanceCharge.MONTEE && diff == 1 -> 1
            diff == -1 -> 2
            diff == 1 -> 3
            else -> 10 + kotlin.math.abs(diff)
        }
    }

    private fun estNomIntense(nom: String): Boolean {
        val n = nom.lowercase(Locale.FRANCE)
        return listOf("fractionné", "vma", "seuil", "tempo", "pyramide", "vitesse", "30/30", "45/45", "fartlek").any { it in n }
    }
}
