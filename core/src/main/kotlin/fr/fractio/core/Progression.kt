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

/** Synthèse évolutive calculée automatiquement sur plages glissantes de 10 jours. */
data class ProfilProgression(
    val niveauEstime: Niveau,
    val tendance: TendanceCharge,
    val coefficientCharge: Double,
    val sorties10Jours: Int,
    val minutes10Jours: Int,
    val km10Jours: Double?,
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
 * Indexe les sorties terminées du journal pour savoir si une séance de programme ou de circuit
 * a déjà été effectuée : correspondance par identifiant en priorité (`seanceOriginaleId` /
 * `seanceId`), avec repli sur le nom uniquement pour les anciennes sorties sans identifiant.
 */
class SuiviJournal(journal: List<Sortie>) {
    private val idsTermines: Set<String>
    private val nomsHistoriquesTermines: Set<String>

    init {
        val ids = HashSet<String>()
        val noms = HashSet<String>()
        for (sortie in journal) {
            if (!sortie.terminee) continue
            val aUnId = sortie.seanceId != null || sortie.seanceOriginaleId != null
            if (aUnId) {
                sortie.seanceId?.let {
                    ids.add(it)
                    ids.add(AnalyseurProgression.idSeanceOriginale(it))
                }
                sortie.seanceOriginaleId?.let { ids.add(it) }
            } else {
                noms.add(sortie.nomSeance)
            }
        }
        idsTermines = ids
        nomsHistoriquesTermines = noms
    }

    fun estFaiteParJournal(seance: Seance): Boolean =
        (seance.id in idsTermines) || (seance.nom in nomsHistoriquesTermines)

    fun estFaite(seance: Seance, cochees: Set<String>, decochees: Set<String>): Boolean =
        (seance.id in cochees) || (estFaiteParJournal(seance) && seance.id !in decochees)
}

/**
 * Moteur d'analyse et d'adaptation progressive : ajuste le niveau suggéré, l'ordre des plans
 * et le volume des séances selon la fréquence réelle, les durées tenues, le taux de réussite
 * et l'évolution des vitesses GPS.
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

        // Plage glissante courante [J-10, J] et plage précédente [J-20, J-10[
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

        // Évolution de vitesse : plage des 10 derniers jours vs plage des 10 jours précédents
        // (repli sur les sorties GPS récentes vs plus anciennes, puis vs profil par défaut)
        val toutesGps = terminees.filter { estValideGps(it) }
        val vitesseMoyenneRecente = when {
            plageActuelleGps.isNotEmpty() -> vitesseMoyenneKmh(plageActuelleGps)
            toutesGps.isNotEmpty() -> vitesseMoyenneKmh(toutesGps.take(4))
            else -> null
        }
        val gainVitessePourcent: Int? = when {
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

        val vitesseFooting = vitesses.vitesseKmh(Allure.FOOTING)
        val nbTerminees = terminees.size

        // 1. Estimation du niveau actuel (seuils calibrés sur des plages de 10 jours)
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

        // Deux plages complètes de 10 jours sans sortie (≥ 20 j) : on redescend d'un cran en douceur.
        if (joursDepuis >= 2 * FENETRE_JOURS && niveau.ordinal > 0) {
            niveau = Niveau.entries[niveau.ordinal - 1]
        }

        // 2. Tendance et coefficient d'adaptation de charge sur la plage glissante de 10 jours
        val grosElan = nbTerminees >= 3 && tauxReussite >= 0.85 &&
            (sorties10j >= 6 || ((gainVitessePourcent ?: 0) >= 10 && sorties10j >= 4) || minutes10j >= 200)
        val elanModere = nbTerminees >= 3 && tauxReussite >= 0.80 &&
            (sorties10j >= 5 || ((gainVitessePourcent ?: 0) >= 6 && sorties10j >= 3))
        val repriseNecessaire = joursDepuis >= FENETRE_JOURS ||
            (echantillonReussite.size >= 3 && tauxReussite < 0.65)
        val derniere = triees.firstOrNull()
        val rpeDerniere = RessentiSortie.normaliserRpe(derniere?.ressenti)
        val derniereDansFenetre = derniere != null && derniere.debutEpochMs >= debutPlageActuelle
        val derniereDifficile = derniereDansFenetre && RessentiSortie.estDifficile(rpeDerniere)
        val derniereTresDure = derniereDansFenetre && RessentiSortie.estTresDur(rpeDerniere)
        val nbDifficilesRecentes = triees.take(3).count {
            it.debutEpochMs >= debutPlageActuelle && RessentiSortie.estDifficile(it.ressenti)
        }
        val surchargeRpe = derniereTresDure || nbDifficilesRecentes >= 2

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

    /** Retourne l'identifiant d'origine d'une séance éventuellement adaptée (`adapt-<id>-<coeff>`). */
    fun idSeanceOriginale(seanceId: String): String {
        if (!seanceId.startsWith("adapt-")) return seanceId
        val sansPrefixe = seanceId.removePrefix("adapt-")
        val dernierTiret = sansPrefixe.lastIndexOf('-')
        if (dernierTiret <= 0) return seanceId
        val suffixe = sansPrefixe.substring(dernierTiret + 1)
        return if (suffixe.isNotEmpty() && suffixe.all { it.isDigit() }) {
            sansPrefixe.substring(0, dernierTiret)
        } else {
            seanceId
        }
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
        val suivi = SuiviJournal(journal)
        fun estFaite(s: Seance) = suivi.estFaite(s, cochees, decochees)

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

        // Détecte si la dernière sortie (< 40 h) était intense ou ressentie difficile → récupération douce !
        val derniere = journal.maxByOrNull { it.debutEpochMs }
        val rpeDerniere = RessentiSortie.normaliserRpe(derniere?.ressenti)
        val derniereRecente = derniere != null &&
            (maintenantEpochMs - derniere.debutEpochMs) in 0..(40L * 3_600_000L)
        val derniereDifficileRecente = derniereRecente && RessentiSortie.estDifficile(rpeDerniere)
        val derniereIntenseRecente = derniereRecente &&
            (estNomIntense(derniere.nomSeance) || derniereDifficileRecente)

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
            val contexteRecup = if (derniereDifficileRecente && rpeDerniere != null) {
                "Récupération active conseillée après « ${derniere.nomSeance} » (ressenti ${RessentiSortie.libelle(rpeDerniere).lowercase(Locale.FRANCE)} · $rpeDerniere/5)"
            } else {
                "Récupération active conseillée après « ${derniere.nomSeance} »"
            }
            SeanceRecommandee(
                seance = adaptee,
                seanceOriginale = recup.seance,
                titre = recup.seance.nom,
                contexte = contexteRecup,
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
