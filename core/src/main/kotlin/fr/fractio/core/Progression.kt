package fr.fractio.core

import java.util.Locale
import kotlin.math.roundToInt

/** Dynamique récente de l'entraînement d'après le journal et les vitesses. */
enum class TendanceCharge(val libelle: String) {
    DEMARRAGE("Premiers pas"),
    REPRISE_DOUCE("Reprise douce"),
    STABLE("Rythme régulier"),
    MONTEE("En plein élan"),
}

/** Synthèse évolutive calculée automatiquement à partir du Journal et du ProfilVitesses. */
data class ProfilProgression(
    val niveauEstime: Niveau,
    val tendance: TendanceCharge,
    val coefficientCharge: Double,
    val sorties4Semaines: Int,
    val sortiesParSemaine: Double,
    val minutesParSemaine: Int,
    val kmParSemaine: Double?,
    val dureeMaxSecondes: Int,
    val tauxReussitePourcent: Int,
    val vitesseMoyenneKmh: Double?,
    val gainVitessePourcent: Int?,
    val joursDepuisDerniere: Int?,
    val raison: String,
    val etiquetteCharge: String?,
)

/** Séance recommandée pour aujourd'hui, éventuellement adaptée au volume/rythme du coureur. */
data class SeanceRecommandee(
    val seance: Seance,
    val seanceOriginale: Seance,
    val titre: String,
    val contexte: String,
    val badgeAdaptation: String?,
    val planIdAssocie: String? = null,
) {
    val estAdaptee: Boolean get() = seance.dureeTotaleSecondes != seanceOriginale.dureeTotaleSecondes ||
        seance.nombreEtapesJouees != seanceOriginale.nombreEtapesJouees
}

/** Recommandations complètes (séance du jour + catalogue trié par pertinence). */
data class Recommandation(
    val profil: ProfilProgression,
    val seanceDuJour: SeanceRecommandee,
    val plansTries: List<PlanEntrainement>,
    val circuitsTries: List<Circuit>,
)

/**
 * Moteur d'analyse et d'adaptation progressive : ajuste le niveau suggéré, l'ordre des plans
 * et le volume des séances selon la fréquence réelle, les durées tenues, le taux de réussite
 * et l'évolution des vitesses GPS.
 */
object AnalyseurProgression {

    private const val JOUR_MS = 86_400_000L
    private const val FENETRE_4_SEMAINES_MS = 28L * JOUR_MS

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
                sorties4Semaines = 0,
                sortiesParSemaine = 0.0,
                minutesParSemaine = 0,
                kmParSemaine = null,
                dureeMaxSecondes = 0,
                tauxReussitePourcent = 100,
                vitesseMoyenneKmh = null,
                gainVitessePourcent = null,
                joursDepuisDerniere = null,
                raison = "Démarre à ton rythme : Fractio adaptera automatiquement les propositions dès tes premières sorties.",
                etiquetteCharge = null,
            )
        }

        val debutFenetre = maintenantEpochMs - FENETRE_4_SEMAINES_MS
        val recentes = triees.filter { it.debutEpochMs >= debutFenetre }
        val recentesTerminees = recentes.filter { it.terminee }

        // Semaines actives sur la fenêtre (au moins 1 semaine, au plus 4) pour refléter le rythme réel dès la 1re semaine.
        val plusAncienneRecente = recentes.minOfOrNull { it.debutEpochMs } ?: maintenantEpochMs
        val joursCouverts = ((maintenantEpochMs - plusAncienneRecente) / JOUR_MS).coerceIn(7L, 28L)
        val semainesCouvertes = (joursCouverts / 7.0).coerceIn(1.0, 4.0)

        val sorties4Sem = recentesTerminees.size
        val sortiesParSem = sorties4Sem / semainesCouvertes
        val minutesParSem = (recentesTerminees.sumOf { it.dureeSecondes } / 60.0 / semainesCouvertes).roundToInt()

        val recentesGps = recentesTerminees.filter { (it.distanceMetres ?: 0) >= 300 && it.dureeSecondes >= 180 }
        val kmParSem = if (recentesGps.isNotEmpty()) {
            val totalKm = recentesGps.sumOf { (it.distanceMetres ?: 0) } / 1000.0
            (totalKm / semainesCouvertes * 10.0).roundToInt() / 10.0
        } else {
            null
        }

        val dureeMax = terminees.maxOfOrNull { it.dureeSecondes } ?: 0
        val dixDernieres = triees.take(10)
        val tauxReussite = if (dixDernieres.isEmpty()) 1.0 else dixDernieres.count { it.terminee }.toDouble() / dixDernieres.size
        val joursDepuis = ((maintenantEpochMs - triees.first().debutEpochMs) / JOUR_MS).toInt().coerceAtLeast(0)

        // Évolution de vitesse sur les sorties GPS (3 dernières vs précédentes, ou vs profil défaut)
        val toutesGps = terminees.filter { (it.distanceMetres ?: 0) >= 300 && it.dureeSecondes >= 180 }
        val vitesseMoyenneRecente = if (toutesGps.isNotEmpty()) {
            val top = toutesGps.take(4)
            val d = top.sumOf { it.distanceMetres ?: 0 }
            val t = top.sumOf { it.dureeSecondes }
            if (t > 0) (d.toDouble() / t) * 3.6 else null
        } else {
            null
        }
        val gainVitessePourcent: Int? = when {
            toutesGps.size >= 4 -> {
                val rec = toutesGps.take(2)
                val anc = toutesGps.drop(2).take(4)
                val vRec = rec.sumOf { it.distanceMetres ?: 0 }.toDouble() / rec.sumOf { it.dureeSecondes }
                val vAnc = anc.sumOf { it.distanceMetres ?: 0 }.toDouble() / anc.sumOf { it.dureeSecondes }
                if (vAnc > 0.1) (((vRec - vAnc) / vAnc) * 100.0).roundToInt() else null
            }
            else -> {
                val baseFooting = ProfilVitesses.DEFAUT.getValue(Allure.FOOTING)
                val courantFooting = vitesses.vitesseKmh(Allure.FOOTING)
                val delta = (((courantFooting - baseFooting) / baseFooting) * 100.0).roundToInt()
                if (delta != 0) delta else null
            }
        }

        val vitesseFooting = vitesses.vitesseKmh(Allure.FOOTING)
        val nbTerminees = terminees.size

        // 1. Estimation du niveau actuel
        var niveau = when {
            nbTerminees >= 10 && tauxReussite >= 0.80 &&
                (dureeMax >= 45 * 60 || minutesParSem >= 150) &&
                (sortiesParSem >= 3.5 || vitesseFooting >= 10.5 || (vitesseMoyenneRecente ?: 0.0) >= 10.2) ->
                Niveau.CONFIRME

            nbTerminees >= 5 && tauxReussite >= 0.75 &&
                (dureeMax >= 32 * 60 || minutesParSem >= 95 || (sortiesParSem >= 3.2 && dureeMax >= 25 * 60) || vitesseFooting >= 9.2) ->
                Niveau.INTERMEDIAIRE

            nbTerminees >= 3 && (dureeMax >= 22 * 60 || minutesParSem >= 55 || vitesseFooting >= 8.4) ->
                Niveau.DEBUTANT

            else -> Niveau.TRES_DEBUTANT
        }

        // Longue pause (> 28 jours) : on redescend d'un cran en douceur pour éviter la blessure.
        if (joursDepuis >= 28 && niveau.ordinal > 0) {
            niveau = Niveau.entries[niveau.ordinal - 1]
        }

        // 2. Tendance et coefficient d'adaptation de charge
        val grosElan = nbTerminees >= 3 && tauxReussite >= 0.85 &&
            (sortiesParSem >= 4.2 || ((gainVitessePourcent ?: 0) >= 10 && sortiesParSem >= 3.0) || minutesParSem >= 140)
        val elanModere = nbTerminees >= 3 && tauxReussite >= 0.80 &&
            (sortiesParSem >= 3.3 || (gainVitessePourcent ?: 0) >= 6)
        val repriseNecessaire = joursDepuis >= 14 || (dixDernieres.size >= 3 && tauxReussite < 0.65)

        val (tendance, coeff, etiquette, raison) = when {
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
                if (joursDepuis >= 14) {
                    "Dernière sortie il y a $joursDepuis jours : séances allégées de 15 % pour relancer en douceur."
                } else {
                    "Plusieurs sorties arrêtées récemment (${(tauxReussite * 100).roundToInt()} % terminées) : charge allégée pour retrouver de l'aisance."
                },
            )
            grosElan -> Quad(
                TendanceCharge.MONTEE,
                1.25,
                "+25 %",
                construireRaisonMontee(sortiesParSem, gainVitessePourcent, niveau, "+25 %"),
            )
            elanModere -> Quad(
                TendanceCharge.MONTEE,
                1.15,
                "+15 %",
                construireRaisonMontee(sortiesParSem, gainVitessePourcent, niveau, "+15 %"),
            )
            else -> Quad(
                TendanceCharge.STABLE,
                1.0,
                null,
                String.format(
                    Locale.FRANCE,
                    "Rythme régulier (%.1f sorties/sem., %d min/sem.) : progression calibrée sur le niveau %s.",
                    sortiesParSem,
                    minutesParSem,
                    niveau.libelle,
                ),
            )
        }

        return ProfilProgression(
            niveauEstime = niveau,
            tendance = tendance,
            coefficientCharge = coeff,
            sorties4Semaines = sorties4Sem,
            sortiesParSemaine = (sortiesParSem * 10.0).roundToInt() / 10.0,
            minutesParSemaine = minutesParSem,
            kmParSemaine = kmParSem,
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
    fun adapterSeance(seance: Seance, coefficient: Double): Seance {
        if (coefficient in 0.96..1.04) return seance
        val tag = (coefficient * 100).roundToInt()
        val corpsAdapte = seance.corps.mapIndexed { idx, el ->
            when (el) {
                is Bloc -> {
                    var reps = (el.repetitions * coefficient).roundToInt().coerceIn(REPETITIONS_MIN, REPETITIONS_MAX)
                    if (coefficient > 1.05 && reps == el.repetitions && el.repetitions < REPETITIONS_MAX) reps++
                    if (coefficient < 0.95 && reps == el.repetitions && el.repetitions > REPETITIONS_MIN) reps--
                    el.copy(
                        id = "adapt-${seance.id}-$tag-b$idx",
                        repetitions = reps,
                        etapes = el.etapes.mapIndexed { j, e -> e.copy(id = "adapt-${seance.id}-$tag-b$idx-e$j") },
                    )
                }
                is Etape -> {
                    // On ne touche pas aux courtes récupérations de marche entre deux efforts
                    val estCourteRecup = el.allure == Allure.MARCHE && el.dureeSecondes <= 180 && seance.corps.size > 1
                    val nouvelleDuree = if (estCourteRecup) {
                        el.dureeSecondes
                    } else {
                        arrondirPropre((el.dureeSecondes * coefficient).roundToInt())
                            .coerceIn(DUREE_ETAPE_MIN, DUREE_ETAPE_MAX)
                    }
                    el.copy(id = "adapt-${seance.id}-$tag-e$idx", dureeSecondes = nouvelleDuree)
                }
            }
        }
        return seance.copy(
            id = "adapt-${seance.id}-$tag",
            echauffement = seance.echauffement.mapIndexed { i, el -> renommerIdElement(el, "adapt-${seance.id}-$tag-ech$i") },
            corps = corpsAdapte,
            retourAuCalme = seance.retourAuCalme.mapIndexed { i, el -> renommerIdElement(el, "adapt-${seance.id}-$tag-ret$i") },
        )
    }

    /** Construit la recommandation complète pour aujourd'hui et trie plans & circuits par pertinence. */
    fun recommander(
        journal: List<Sortie>,
        vitesses: ProfilVitesses,
        cochees: Set<String>,
        decochees: Set<String>,
        maintenantEpochMs: Long,
    ): Recommandation {
        val profil = analyser(journal, vitesses, maintenantEpochMs)
        val nomsTermines = journal.filter { it.terminee }.map { it.nomSeance }.toSet()
        fun estFaite(s: Seance) = (s.id in cochees) || (s.nom in nomsTermines && s.id !in decochees)

        // Plans triés : niveau estimé en premier, puis niveaux proches (supérieur avant inférieur si en montée)
        val plansTries = Catalogue.plans.sortedWith(
            compareBy<PlanEntrainement> { distanceNiveau(it.niveau, profil.niveauEstime, profil.tendance) }
                .thenBy { plan ->
                    val nbFaites = plan.toutesLesSeances.count { estFaite(it.seance) }
                    when {
                        nbFaites in 1 until plan.nombreSeances -> 0 // Plan déjà commencé en priorité !
                        nbFaites == 0 -> 1
                        else -> 2
                    }
                },
        )
        val circuitsTries = Catalogue.circuits.sortedBy { distanceNiveau(it.niveau, profil.niveauEstime, profil.tendance) }

        // Détecte si la dernière sortie (< 40 h) était une séance intense → propose de la récupération douce !
        val derniere = journal.maxByOrNull { it.debutEpochMs }
        val derniereIntenseRecente = derniere != null &&
            (maintenantEpochMs - derniere.debutEpochMs) in 0..(40L * 3_600_000L) &&
            estNomIntense(derniere.nomSeance)

        val seanceDuJour: SeanceRecommandee = if (derniereIntenseRecente) {
            val recup = circuitsTries.firstOrNull {
                it.niveau == profil.niveauEstime &&
                    (it.categorie == CategorieCircuit.ENDURANCE || it.categorie == CategorieCircuit.ALTERNANCE)
            } ?: circuitsTries.first { it.categorie == CategorieCircuit.ENDURANCE || it.categorie == CategorieCircuit.ALTERNANCE }
            val adaptee = if (profil.tendance == TendanceCharge.REPRISE_DOUCE) {
                adapterSeance(recup.seance, profil.coefficientCharge)
            } else {
                recup.seance
            }
            SeanceRecommandee(
                seance = adaptee,
                seanceOriginale = recup.seance,
                titre = recup.seance.nom,
                contexte = "Récupération active conseillée après « ${derniere.nomSeance} »",
                badgeAdaptation = "Récupération douce",
            )
        } else {
            // Priorité au plan en cours s'il y en a un, sinon au premier plan du niveau estimé
            val planEnCours = plansTries.firstOrNull { plan ->
                val faites = plan.toutesLesSeances.count { estFaite(it.seance) }
                faites in 1 until plan.nombreSeances
            }
            val planCible = planEnCours ?: plansTries.firstOrNull { it.niveau == profil.niveauEstime } ?: plansTries.first()
            val prochaine = planCible.toutesLesSeances.firstOrNull { !estFaite(it.seance) }
                ?: planCible.toutesLesSeances.last()
            val adaptee = adapterSeance(prochaine.seance, profil.coefficientCharge)
            val contexte = if (planEnCours != null) {
                "Suite de « ${planCible.nom} » · ${prochaine.titre}"
            } else {
                "Conseillée pour ton niveau ${profil.niveauEstime.libelle} · ${planCible.nom}"
            }
            SeanceRecommandee(
                seance = adaptee,
                seanceOriginale = prochaine.seance,
                titre = prochaine.seance.nom,
                contexte = contexte,
                badgeAdaptation = if (adaptee.id != prochaine.seance.id) profil.etiquetteCharge else null,
                planIdAssocie = planCible.id,
            )
        }

        return Recommandation(
            profil = profil,
            seanceDuJour = seanceDuJour,
            plansTries = plansTries,
            circuitsTries = circuitsTries,
        )
    }

    private fun construireRaisonMontee(
        sortiesParSem: Double,
        gainVitessePourcent: Int?,
        niveau: Niveau,
        bonus: String,
    ): String = buildString {
        val morceaux = mutableListOf<String>()
        if (sortiesParSem >= 3.3) morceaux += String.format(Locale.FRANCE, "%.1f sorties/sem.", sortiesParSem)
        if (gainVitessePourcent != null && gainVitessePourcent >= 5) morceaux += "+$gainVitessePourcent % de vitesse"
        if (morceaux.isNotEmpty()) {
            append(morceaux.joinToString(" et "))
            append(" : ")
        }
        append("niveau ${niveau.libelle} et séances renforcées ($bonus).")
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

    private fun arrondirPropre(secondes: Int): Int {
        val pas = if (secondes >= 300) 60 else 30
        return ((secondes + pas / 2) / pas) * pas
    }

    private fun renommerIdElement(el: Element, prefixe: String): Element = when (el) {
        is Etape -> el.copy(id = prefixe)
        is Bloc -> el.copy(id = prefixe, etapes = el.etapes.mapIndexed { j, e -> e.copy(id = "$prefixe-$j") })
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
