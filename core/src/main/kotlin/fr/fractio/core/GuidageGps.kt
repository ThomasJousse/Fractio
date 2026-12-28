package fr.fractio.core

import kotlin.math.abs
import kotlin.math.roundToInt

/** État courant du guidage GPS, consommé par l'écran de sortie et la carte. */
data class EtatGuidage(
    val parcours: ParcoursBoucle,
    val position: PointGps?,
    val prochaineInstruction: InstructionGps?,
    val distanceProchaineMetres: Int?,
    val distanceParcourueMetres: Int,
    val distanceRestanteParcoursMetres: Int,
    val horsParcours: Boolean,
    val recalculEnCours: Boolean = false,
)

/**
 * Machine à états pure du guidage vocal sur une boucle GPS.
 * Gère :
 * - les annonces de virage (avec nom de rue, sans la distance)
 * - la détection hors-parcours avec déclenchement immédiat du recalcul
 * - l'ajustement dynamique de fin de boucle à mi-parcours si écart > 15 %
 * - la mesure propre de la distance réelle parcourue
 */
class GuidageGps(parcoursInitial: ParcoursBoucle) {

    sealed interface Evenement {
        data class Annonce(val texte: String) : Evenement
        data class RecalculHorsParcours(
            val position: PointGps,
            val distanceRestanteCibleMetres: Double,
            val capDegres: Double,
        ) : Evenement
        data class AjusterFinBoucle(
            val position: PointGps,
            val distanceRestanteCibleMetres: Double,
            val capDegres: Double,
        ) : Evenement
    }

    private var parcours: ParcoursBoucle = parcoursInitial
    private var cumulees: DoubleArray = GeometrieGps.distancesCumulees(parcoursInitial.points)
    private var indiceSegment = 0
    private var indiceInstruction = premierIndiceUtile(parcoursInitial)
    private var instructionAnnoncee = false

    private var positionCourante: PointGps? = null
    private var dernierPoint: PointGps? = null
    private var dernierInstantMs: Long = -1L
    private var dernierCap: Double = 0.0
    private var distanceParcourue: Double = 0.0
    private var avancementParcours: Double = 0.0

    private var debutHorsParcoursMs: Long? = null
    private var horsParcours: Boolean = false
    private var dernierRecalculMs: Long = Long.MIN_VALUE / 2
    private var nombreAjustements: Int = 0
    private var dernierAjustementMs: Long = Long.MIN_VALUE / 2
    var recalculEnCours: Boolean = false

    val distanceParcourueMetres: Int get() = distanceParcourue.roundToInt()

    fun etatCourant(distanceParcourueMetres: Int = this.distanceParcourueMetres): EtatGuidage {
        val prochaine = parcours.instructions.getOrNull(indiceInstruction)
        val distProchaine = prochaine?.let { (it.distanceDepuisDepartMetres - avancementParcours).toInt().coerceAtLeast(0) }
        val restante = (parcours.distanceTotaleMetres - avancementParcours).toInt().coerceAtLeast(0)
        return EtatGuidage(
            parcours = parcours,
            position = positionCourante,
            prochaineInstruction = prochaine,
            distanceProchaineMetres = distProchaine,
            distanceParcourueMetres = distanceParcourueMetres,
            distanceRestanteParcoursMetres = restante,
            horsParcours = horsParcours,
            recalculEnCours = recalculEnCours,
        )
    }

    /** Remplace le tracé actif après un recalcul (hors-parcours ou ajustement de fin de boucle). */
    fun remplacerParcours(nouveau: ParcoursBoucle, instantMs: Long) {
        parcours = nouveau
        cumulees = GeometrieGps.distancesCumulees(nouveau.points)
        indiceSegment = 0
        avancementParcours = 0.0
        indiceInstruction = premierIndiceUtile(nouveau)
        instructionAnnoncee = false
        horsParcours = false
        debutHorsParcoursMs = null
        recalculEnCours = false
        dernierRecalculMs = instantMs
    }

    /**
     * Traite une nouvelle position GPS et renvoie les événements éventuels (annonces, recalculs).
     */
    fun mettreAJour(
        position: PointGps,
        precisionMetres: Float,
        instantMs: Long,
        ecouleSeanceSecondes: Int,
        programme: Programme,
        vitesses: ProfilVitesses,
    ): List<Evenement> {
        if (precisionMetres > PRECISION_MAX_M) return emptyList()

        positionCourante = position

        // Distance réelle parcourue & cap estimé (seuil aligné sur AccumulateurStatsSortie)
        val prec = dernierPoint
        if (prec == null || dernierInstantMs < 0L) {
            dernierPoint = position
            dernierInstantMs = instantMs
        } else {
            val dtS = (instantMs - dernierInstantMs) / 1000.0
            val d = GeometrieGps.distanceMetres(prec, position)
            if (dtS > 0.2 && d >= SEUIL_DEPLACEMENT_MIN_M) {
                val vitesseMs = d / dtS
                if (vitesseMs <= VITESSE_MAX_PLAUSIBLE_MS) {
                    distanceParcourue += d
                    dernierCap = GeometrieGps.capDegres(prec, position)
                    dernierPoint = position
                    dernierInstantMs = instantMs
                }
            }
        }

        val evenements = mutableListOf<Evenement>()
        val proj = GeometrieGps.projeterSurTrace(position, parcours.points, cumulees, indiceSegment)
        val distanceRestanteCible = vitesses.distanceEstimeeMetres(programme.etapes, ecouleSeanceSecondes)

        // 1. Détection hors parcours (> 35 m pendant 5 s) → annonce + recalcul immédiat
        if (proj.distanceAuTraceMetres > SEUIL_HORS_PARCOURS_M) {
            val debut = debutHorsParcoursMs ?: instantMs.also { debutHorsParcoursMs = it }
            if (!recalculEnCours && instantMs - debut >= DELAI_HORS_PARCOURS_MS && instantMs - dernierRecalculMs >= COOLDOWN_RECALCUL_MS) {
                horsParcours = true
                recalculEnCours = true
                dernierRecalculMs = instantMs
                evenements += Evenement.Annonce(AnnoncesGps.horsParcours())
                evenements += Evenement.RecalculHorsParcours(position, distanceRestanteCible, dernierCap)
            }
            return evenements
        }

        // De retour sur le tracé
        debutHorsParcoursMs = null
        if (horsParcours && proj.distanceAuTraceMetres <= SEUIL_RETOUR_PARCOURS_M) {
            horsParcours = false
            evenements += Evenement.Annonce(AnnoncesGps.retourSurParcours())
        }

        // Met à jour la progression le long du tracé (sans reculer brutalement)
        if (proj.distanceDepuisDepartMetres >= avancementParcours - 20.0) {
            avancementParcours = maxOf(avancementParcours, proj.distanceDepuisDepartMetres)
            indiceSegment = proj.indiceSegment
        }

        // 2. Avancer sur les instructions déjà dépassées
        while (indiceInstruction < parcours.instructions.size) {
            val instr = parcours.instructions[indiceInstruction]
            val depassee = avancementParcours > instr.distanceDepuisDepartMetres + 15.0
            if (!depassee) break
            indiceInstruction++
            instructionAnnoncee = false
        }

        // 3. Annoncer le prochain virage (~45 m avant, une seule fois, avec nom de rue et sans distance)
        val suivante = parcours.instructions.getOrNull(indiceInstruction)
        if (suivante != null && !instructionAnnoncee) {
            val distParcours = suivante.distanceDepuisDepartMetres - avancementParcours
            val distVol = GeometrieGps.distanceMetres(position, suivante.point)
            if (distParcours <= DISTANCE_ANNONCE_M || distVol <= DISTANCE_ANNONCE_M) {
                instructionAnnoncee = true
                evenements += Evenement.Annonce(AnnoncesGps.annonceDirection(suivante))
            }
        }

        // 4. Ajustement dynamique de fin de boucle à mi-parcours si écart > 15 %
        val dureeTotale = programme.dureeSeanceSecondes
        if (!recalculEnCours && !horsParcours && dureeTotale >= 600 && nombreAjustements < MAX_AJUSTEMENTS) {
            val ratioTemps = ecouleSeanceSecondes.toDouble() / dureeTotale
            if (ratioTemps in 0.35..0.78 &&
                instantMs - dernierAjustementMs >= COOLDOWN_AJUSTEMENT_MS &&
                instantMs - dernierRecalculMs >= COOLDOWN_AJUSTEMENT_MS
            ) {
                val restanteParcours = (parcours.distanceTotaleMetres - avancementParcours).coerceAtLeast(0.0)
                if (distanceRestanteCible >= 400.0) {
                    val ecartRelatif = abs(restanteParcours - distanceRestanteCible) / distanceRestanteCible
                    val ecartAbsolu = abs(restanteParcours - distanceRestanteCible)
                    if (ecartRelatif > SEUIL_AJUSTEMENT_RELATIF && ecartAbsolu >= ECART_MIN_AJUSTEMENT_M) {
                        nombreAjustements++
                        dernierAjustementMs = instantMs
                        recalculEnCours = true
                        evenements += Evenement.AjusterFinBoucle(position, distanceRestanteCible, dernierCap)
                    }
                }
            }
        }

        return evenements
    }

    private fun premierIndiceUtile(p: ParcoursBoucle): Int {
        val i = p.instructions.indexOfFirst { it.direction != DirectionVirage.DEPART }
        return if (i < 0) p.instructions.size else i
    }

    companion object {
        private const val PRECISION_MAX_M = 35f
        private const val SEUIL_DEPLACEMENT_MIN_M = 2.0
        private const val VITESSE_MAX_PLAUSIBLE_MS = 12.0 // ~43 km/h max pour filtrer les sauts GPS
        const val SEUIL_HORS_PARCOURS_M = 35.0
        private const val SEUIL_RETOUR_PARCOURS_M = 22.0
        const val DELAI_HORS_PARCOURS_MS = 5_000L
        private const val COOLDOWN_RECALCUL_MS = 20_000L
        const val DISTANCE_ANNONCE_M = 45.0
        const val SEUIL_AJUSTEMENT_RELATIF = 0.15
        private const val ECART_MIN_AJUSTEMENT_M = 180.0
        private const val COOLDOWN_AJUSTEMENT_MS = 180_000L
        private const val MAX_AJUSTEMENTS = 2
    }
}
