package fr.fractio.core

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

/** Boucle GPS enregistrée localement pour être rejouée hors-ligne sans réseau. */
@Serializable
data class BoucleFavorite(
    val id: String = nouvelId(),
    val nom: String,
    val creeLeEpochMs: Long,
    val parcours: ParcoursBoucle,
)

/** Utilitaires purs pour créer et nommer des boucles favorites hors-ligne. */
object BouclesFavorites {

    private const val ANGLE_VIRAGE_MIN_DEG = 35.0
    private const val DISTANCE_MIN_ENTRE_VIRAGES_M = 60.0
    private const val LONGUEUR_SEGMENT_MIN_M = 15.0

    /** Propose un nom court et lisible pour une boucle enregistrée. */
    fun nomParDefaut(parcours: ParcoursBoucle, contexte: String? = null): String {
        val dist = GeometrieGps.formaterDistance(parcours.distanceTotaleMetres)
        val prefixe = contexte?.trim()?.takeIf { it.isNotEmpty() }
        return if (prefixe != null) "$prefixe · $dist" else "Boucle $dist"
    }

    /** Crée une boucle favorite à partir d'un parcours calculé (ex. écran de départ). */
    fun depuisParcours(
        parcours: ParcoursBoucle,
        nom: String,
        creeLeEpochMs: Long,
    ): BoucleFavorite {
        val nomPropre = nom.trim().ifEmpty { nomParDefaut(parcours) }
        return BoucleFavorite(
            nom = nomPropre,
            creeLeEpochMs = creeLeEpochMs,
            parcours = parcours.copy(
                source = parcours.source.ifBlank { "Boucle enregistrée" },
            ),
        )
    }

    /**
     * Crée une boucle favorite rejouable depuis une sortie du journal.
     * Utilise le parcours guidé s'il a été conservé (avec noms de rues), sinon reconstruit
     * un parcours guidable à partir du tracé GPS réel. Retourne null si la sortie n'a pas de trace.
     */
    fun depuisSortie(
        sortie: Sortie,
        nom: String? = null,
        creeLeEpochMs: Long = sortie.debutEpochMs,
    ): BoucleFavorite? {
        val parcours = parcoursDepuisSortie(sortie) ?: return null
        val nomFinal = nom?.trim()?.takeIf { it.isNotEmpty() } ?: nomParDefaut(parcours, sortie.nomSeance)
        return BoucleFavorite(
            nom = nomFinal,
            creeLeEpochMs = creeLeEpochMs,
            parcours = parcours,
        )
    }

    /** Retourne le parcours rejouable issu d'une sortie du journal, ou null si absent. */
    fun parcoursDepuisSortie(sortie: Sortie): ParcoursBoucle? {
        val guide = sortie.stats?.parcoursGuide
        if (guide != null && guide.points.size >= 2) {
            return guide.copy(source = guide.source.ifBlank { "Boucle enregistrée" })
        }
        val trace = sortie.stats?.trace ?: return null
        if (trace.size < 2) return null
        val longueur = GeometrieGps.longueurTraceMetres(trace).roundToInt()
        val distanceTotale = (sortie.distanceMetres ?: longueur).coerceAtLeast(longueur).coerceAtLeast(1)
        return ParcoursBoucle(
            depart = trace.first(),
            points = trace,
            instructions = genererInstructionsDepuisTrace(trace),
            distanceTotaleMetres = distanceTotale,
            source = "Tracé du journal",
        )
    }

    /**
     * Génère des instructions de virage basiques à partir d'une trace GPS brute afin qu'une
     * boucle issue du journal reste guidable vocalement hors-ligne.
     */
    fun genererInstructionsDepuisTrace(trace: List<PointGps>): List<InstructionGps> {
        if (trace.size < 2) return emptyList()
        val cumulees = GeometrieGps.distancesCumulees(trace)
        val instructions = mutableListOf(
            InstructionGps(
                direction = DirectionVirage.DEPART,
                nomRue = "",
                point = trace.first(),
                distanceDepuisDepartMetres = 0.0,
            ),
        )

        var derniereDistVirage = 0.0
        for (i in 1 until trace.lastIndex) {
            val distAvant = GeometrieGps.distanceMetres(trace[i - 1], trace[i])
            val distApres = GeometrieGps.distanceMetres(trace[i], trace[i + 1])
            if (distAvant < LONGUEUR_SEGMENT_MIN_M || distApres < LONGUEUR_SEGMENT_MIN_M) continue
            if (cumulees[i] - derniereDistVirage < DISTANCE_MIN_ENTRE_VIRAGES_M) continue

            val capAvant = GeometrieGps.capDegres(trace[i - 1], trace[i])
            val capApres = GeometrieGps.capDegres(trace[i], trace[i + 1])
            val delta = ((capApres - capAvant + 540.0) % 360.0) - 180.0
            val direction = directionPourAngle(delta) ?: continue

            instructions += InstructionGps(
                direction = direction,
                nomRue = "",
                point = trace[i],
                distanceDepuisDepartMetres = cumulees[i],
            )
            derniereDistVirage = cumulees[i]
        }

        instructions += InstructionGps(
            direction = DirectionVirage.ARRIVEE,
            nomRue = "",
            point = trace.last(),
            distanceDepuisDepartMetres = cumulees.last(),
        )
        return instructions
    }

    private fun directionPourAngle(deltaDegres: Double): DirectionVirage? {
        val absAngle = abs(deltaDegres)
        if (absAngle < ANGLE_VIRAGE_MIN_DEG) return null
        return when {
            absAngle >= 150.0 -> DirectionVirage.DEMI_TOUR
            deltaDegres >= 115.0 -> DirectionVirage.FORT_DROITE
            deltaDegres >= 55.0 -> DirectionVirage.DROITE
            deltaDegres > 0.0 -> DirectionVirage.LEGER_DROITE
            deltaDegres <= -115.0 -> DirectionVirage.FORT_GAUCHE
            deltaDegres <= -55.0 -> DirectionVirage.GAUCHE
            else -> DirectionVirage.LEGER_GAUCHE
        }
    }
}
