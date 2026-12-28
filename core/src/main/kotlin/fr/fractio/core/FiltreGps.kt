package fr.fractio.core

import kotlin.math.max

/** Résultat du filtrage d'un nouveau point GPS pour le calcul de distance et du tracé. */
sealed interface ResultatPointGps {
    /** Point ignoré (imprécision, bruit statique ou saut isolé non plausible). */
    data object Ignore : ResultatPointGps

    /** Tout premier point valide servant d'ancrage initial. */
    data object Initialise : ResultatPointGps

    /**
     * Plusieurs points consécutifs ont été rejetés par vitesse excessive (ex. mauvais fix initial
     * ou reprise après tunnel) : on recale l'ancrage sans ajouter la distance aberrante.
     */
    data object Recale : ResultatPointGps

    /** Déplacement validé entre [precedent] et [courant]. */
    data class SegmentValide(
        val precedent: PointGps,
        val courant: PointGps,
        val distanceMetres: Double,
        val dureeSecondes: Double,
        val vitesseMs: Double,
    ) : ResultatPointGps
}

/**
 * Filtre pur partagé entre [AccumulateurStatsSortie] et [GuidageGps] :
 * - rejette les coordonnées non finies et les précisions > [PRECISION_MAX_M],
 * - adapte le seuil de déplacement minimal à la précision GPS (élimine le bruit statique),
 * - borne la vitesse plausible de course à [VITESSE_MAX_PLAUSIBLE_MS],
 * - recale automatiquement l'ancrage après [MAX_REJETS_CONSECUTIFS] sauts pour éviter tout blocage.
 */
class FiltreDeplacementGps {
    private var dernierPoint: PointGps? = null
    private var dernierInstantMs: Long = -1L
    private var rejetsVitesseConsecutifs: Int = 0

    fun traiter(point: PointGps, precisionMetres: Float, instantElapsedMs: Long): ResultatPointGps {
        if (!estPointValide(point) || !estPrecisionAcceptable(precisionMetres)) {
            return ResultatPointGps.Ignore
        }

        val prec = dernierPoint
        if (prec == null || dernierInstantMs < 0L) {
            dernierPoint = point
            dernierInstantMs = instantElapsedMs
            rejetsVitesseConsecutifs = 0
            return ResultatPointGps.Initialise
        }

        val dtS = (instantElapsedMs - dernierInstantMs) / 1000.0
        if (dtS <= DT_MIN_S) return ResultatPointGps.Ignore

        val d = GeometrieGps.distanceMetres(prec, point)
        val seuilMin = seuilDeplacementMetres(precisionMetres)
        if (d < seuilMin) {
            rejetsVitesseConsecutifs = 0
            return ResultatPointGps.Ignore
        }

        val vMs = d / dtS
        if (vMs > VITESSE_MAX_PLAUSIBLE_MS) {
            rejetsVitesseConsecutifs++
            if (rejetsVitesseConsecutifs >= MAX_REJETS_CONSECUTIFS) {
                dernierPoint = point
                dernierInstantMs = instantElapsedMs
                rejetsVitesseConsecutifs = 0
                return ResultatPointGps.Recale
            }
            return ResultatPointGps.Ignore
        }

        rejetsVitesseConsecutifs = 0
        dernierPoint = point
        dernierInstantMs = instantElapsedMs
        return ResultatPointGps.SegmentValide(
            precedent = prec,
            courant = point,
            distanceMetres = d,
            dureeSecondes = dtS,
            vitesseMs = vMs,
        )
    }

    companion object {
        const val PRECISION_MAX_M = 25f
        const val SEUIL_DEPLACEMENT_MIN_M = 2.0
        const val FACTEUR_BRUIT_PRECISION = 0.45
        const val VITESSE_MAX_PLAUSIBLE_MS = 8.5 // ~30,6 km/h max réaliste en course à pied
        const val DT_MIN_S = 0.2
        const val MAX_REJETS_CONSECUTIFS = 3

        fun estPointValide(point: PointGps): Boolean =
            point.lat.isFinite() && point.lon.isFinite() &&
                point.lat in -90.0..90.0 && point.lon in -180.0..180.0

        fun estPrecisionAcceptable(precisionMetres: Float): Boolean =
            precisionMetres.isFinite() && precisionMetres >= 0f && precisionMetres <= PRECISION_MAX_M

        fun seuilDeplacementMetres(precisionMetres: Float): Double =
            max(SEUIL_DEPLACEMENT_MIN_M, precisionMetres.toDouble() * FACTEUR_BRUIT_PRECISION)
    }
}
