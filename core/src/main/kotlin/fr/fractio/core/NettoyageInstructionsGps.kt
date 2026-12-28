package fr.fractio.core

import kotlin.math.abs

/**
 * Instruction brute issue d'un service d'itinéraire, éventuellement accompagnée de la distance
 * de sortie du rond-point (pour calculer la direction globale à partir de la géométrie réelle).
 */
data class InstructionBruteGps(
    val instruction: InstructionGps,
    val distanceSortieMetres: Double? = null,
)

/**
 * Nettoie les instructions GPS brutes à partir de la géométrie réelle du tracé :
 * - calcule la direction globale de sortie des ronds-points (à droite, tout droit, à gauche, demi-tour) ;
 * - absorbe les annonces faibles (« légèrement à gauche / à droite », « tout droit ») parasites
 *   à l'intérieur et autour des ronds-points en récupérant au besoin le nom de rue de sortie ;
 * - supprime les fausses annonces légères dans les courbes et fusionne les annonces faibles rapprochées.
 */
object NettoyageInstructionsGps {

    private const val RECUL_AVANT_M = 25.0
    private const val DECALAGE_ENTREE_M = 5.0
    private const val DISTANCE_CAP_MIN_M = 3.0
    private const val MARGE_ROND_POINT_M = 30.0
    private const val DISTANCE_DOUBLON_M = 20.0
    private const val DISTANCE_FUSION_FAIBLES_M = 45.0
    private const val SEUIL_ROND_POINT_DROIT_DEG = 35.0
    private const val SEUIL_ROND_POINT_DEMI_TOUR_DEG = 145.0
    private const val SEUIL_COURBE_FAIBLE_DEG = 22.0
    private const val SEUIL_NET_ANNULE_DEG = 25.0
    private const val SEUIL_VIRAGE_DEG = 55.0
    private const val SEUIL_VIRAGE_FORT_DEG = 115.0
    private const val SEUIL_DEMI_TOUR_DEG = 150.0

    fun nettoyer(
        brutes: List<InstructionBruteGps>,
        points: List<PointGps>,
    ): List<InstructionGps> {
        if (brutes.isEmpty()) return emptyList()
        val cumulees = GeometrieGps.distancesCumulees(points)

        val enrichies = enrichirRondsPoints(brutes, points, cumulees)
        val sansParasitesRondPoint = absorberParasitesRondsPoints(enrichies)
        val sansToutDroitVide = sansParasitesRondPoint.filterNot {
            it.direction == DirectionVirage.TOUT_DROIT && it.nomRue.isBlank()
        }
        val sansDoublons = filtrerDoublons(sansToutDroitVide)
        return nettoyerAnnoncesFaibles(sansDoublons, points, cumulees)
    }

    /**
     * Calcule la direction globale de sortie d'un rond-point entre [distanceEntreeMetres] et
     * [distanceSortieMetres] à partir du tracé réel. Retourne null si la géométrie est insuffisante.
     */
    fun directionGlobaleRondPoint(
        points: List<PointGps>,
        cumulees: DoubleArray,
        distanceEntreeMetres: Double,
        distanceSortieMetres: Double = distanceEntreeMetres,
    ): DirectionVirage? {
        val sortie = distanceSortieMetres.coerceAtLeast(distanceEntreeMetres)
        val delta = angleChangementDegres(points, cumulees, distanceEntreeMetres, sortie) ?: return null
        return directionRondPointDepuisAngle(delta)
    }

    internal fun directionRondPointDepuisAngle(deltaDegres: Double): DirectionVirage {
        val absAngle = abs(deltaDegres)
        return when {
            absAngle <= SEUIL_ROND_POINT_DROIT_DEG -> DirectionVirage.TOUT_DROIT
            absAngle >= SEUIL_ROND_POINT_DEMI_TOUR_DEG -> DirectionVirage.DEMI_TOUR
            deltaDegres > 0.0 -> DirectionVirage.DROITE
            else -> DirectionVirage.GAUCHE
        }
    }

    /**
     * Angle signé en degrés (dans [-180, 180]) entre le cap d'approche avant [distanceDebutMetres]
     * et le cap de sortie après [distanceFinMetres] (positif = vers la droite, négatif = vers la gauche).
     */
    internal fun angleChangementDegres(
        points: List<PointGps>,
        cumulees: DoubleArray,
        distanceDebutMetres: Double,
        distanceFinMetres: Double,
    ): Double? {
        val longueur = cumulees.lastOrNull() ?: return null
        if (points.size < 2 || longueur < DISTANCE_CAP_MIN_M) return null

        val capEntree = capApproche(points, cumulees, distanceDebutMetres.coerceIn(0.0, longueur)) ?: return null
        val capSortie = capSortie(points, cumulees, distanceFinMetres.coerceIn(0.0, longueur), longueur) ?: return null
        return ((capSortie - capEntree + 540.0) % 360.0) - 180.0
    }

    private fun capApproche(
        points: List<PointGps>,
        cumulees: DoubleArray,
        distanceDebut: Double,
    ): Double? {
        val dAvantDebut = (distanceDebut - RECUL_AVANT_M).coerceAtLeast(0.0)
        val dAvantFin = (distanceDebut - DECALAGE_ENTREE_M).coerceAtLeast(0.0)
        val ptDebut = pointADistance(points, cumulees, dAvantDebut)
        val ptFin = pointADistance(points, cumulees, dAvantFin)
        if (GeometrieGps.distanceMetres(ptDebut, ptFin) >= DISTANCE_CAP_MIN_M) {
            return GeometrieGps.capDegres(ptDebut, ptFin)
        }
        val ptExact = pointADistance(points, cumulees, distanceDebut)
        return if (GeometrieGps.distanceMetres(ptDebut, ptExact) >= DISTANCE_CAP_MIN_M) {
            GeometrieGps.capDegres(ptDebut, ptExact)
        } else {
            null
        }
    }

    private fun capSortie(
        points: List<PointGps>,
        cumulees: DoubleArray,
        distanceFin: Double,
        longueur: Double,
    ): Double? {
        val dApresDebut = (distanceFin + DECALAGE_ENTREE_M).coerceAtMost(longueur)
        val dApresFin = (distanceFin + RECUL_AVANT_M).coerceAtMost(longueur)
        val ptDebut = pointADistance(points, cumulees, dApresDebut)
        val ptFin = pointADistance(points, cumulees, dApresFin)
        if (GeometrieGps.distanceMetres(ptDebut, ptFin) >= DISTANCE_CAP_MIN_M) {
            return GeometrieGps.capDegres(ptDebut, ptFin)
        }
        val ptExact = pointADistance(points, cumulees, distanceFin)
        return if (GeometrieGps.distanceMetres(ptExact, ptFin) >= DISTANCE_CAP_MIN_M) {
            GeometrieGps.capDegres(ptExact, ptFin)
        } else {
            null
        }
    }

    private fun pointADistance(points: List<PointGps>, cumulees: DoubleArray, cible: Double): PointGps {
        if (cible <= 0.0) return points.first()
        val longueur = cumulees.last()
        if (cible >= longueur) return points.last()
        for (i in 1 until points.size) {
            val dFin = cumulees[i]
            val dDebut = cumulees[i - 1]
            if (dFin >= cible && dFin > dDebut) {
                val t = (cible - dDebut) / (dFin - dDebut)
                val p1 = points[i - 1]
                val p2 = points[i]
                return PointGps(p1.lat + t * (p2.lat - p1.lat), p1.lon + t * (p2.lon - p1.lon))
            }
        }
        return points.last()
    }

    private fun enrichirRondsPoints(
        brutes: List<InstructionBruteGps>,
        points: List<PointGps>,
        cumulees: DoubleArray,
    ): List<InstructionBruteGps> = brutes.map { brute ->
        val instr = brute.instruction
        if (instr.direction != DirectionVirage.ROND_POINT) return@map brute
        val dEntree = instr.distanceDepuisDepartMetres
        val dSortie = (brute.distanceSortieMetres ?: dEntree).coerceAtLeast(dEntree)
        val dirGlobale = directionGlobaleRondPoint(points, cumulees, dEntree, dSortie)
            ?: instr.directionSortieRondPoint
        brute.copy(
            instruction = instr.copy(directionSortieRondPoint = dirGlobale),
            distanceSortieMetres = dSortie,
        )
    }

    private data class ZoneRondPoint(
        val index: Int,
        val debut: Double,
        val fin: Double,
    )

    private fun absorberParasitesRondsPoints(brutes: List<InstructionBruteGps>): List<InstructionGps> {
        val resultat = brutes.map { it.instruction }.toMutableList()
        val zones = brutes.mapIndexedNotNull { idx, brute ->
            val instr = brute.instruction
            if (instr.direction != DirectionVirage.ROND_POINT) {
                null
            } else {
                val dEntree = instr.distanceDepuisDepartMetres
                val dSortie = (brute.distanceSortieMetres ?: dEntree).coerceAtLeast(dEntree)
                ZoneRondPoint(idx, dEntree, dSortie)
            }
        }
        if (zones.isEmpty()) return resultat

        val indicesASupprimer = mutableSetOf<Int>()
        for (idx in resultat.indices) {
            val instr = resultat[idx]
            if (!estInstructionFaible(instr.direction)) continue
            val d = instr.distanceDepuisDepartMetres
            val zone = trouverZoneRondPoint(zones, idx, d) ?: continue
            indicesASupprimer += idx
            // Si une instruction faible juste après la sortie porte le nom de rue manquant, on le récupère.
            val estApresSortie = if (zone.fin > zone.debut) d >= zone.fin else d > zone.debut
            val rp = resultat[zone.index]
            if (estApresSortie && rp.nomRue.isBlank() && instr.nomRue.isNotBlank()) {
                resultat[zone.index] = rp.copy(nomRue = instr.nomRue)
            }
        }
        return resultat.filterIndexed { idx, _ -> idx !in indicesASupprimer }
    }

    private fun trouverZoneRondPoint(
        zones: List<ZoneRondPoint>,
        idx: Int,
        distanceMetres: Double,
    ): ZoneRondPoint? {
        var meilleureZone: ZoneRondPoint? = null
        var meilleureDistance = Double.POSITIVE_INFINITY
        for (k in zones.indices) {
            val zone = zones[k]
            val prec = zones.getOrNull(k - 1)
            val suiv = zones.getOrNull(k + 1)
            // Empêche un rond-point d'absorber une instruction située au niveau ou au-delà d'un voisin.
            if (prec != null && (idx <= prec.index || distanceMetres < prec.fin)) continue
            if (suiv != null && (idx >= suiv.index || distanceMetres > suiv.debut)) continue
            if (distanceMetres !in (zone.debut - MARGE_ROND_POINT_M)..(zone.fin + MARGE_ROND_POINT_M)) continue
            val dist = distanceAZone(distanceMetres, zone)
            // En cas d'égalité entre deux ronds-points distants de moins de 60 m, on rattache au suivant
            // (approche) pour éviter d'attribuer son nom de rue à la sortie du précédent.
            if (dist <= meilleureDistance) {
                meilleureDistance = dist
                meilleureZone = zone
            }
        }
        return meilleureZone
    }

    private fun distanceAZone(distanceMetres: Double, zone: ZoneRondPoint): Double = when {
        distanceMetres < zone.debut -> zone.debut - distanceMetres
        distanceMetres > zone.fin -> distanceMetres - zone.fin
        else -> 0.0
    }

    private fun filtrerDoublons(liste: List<InstructionGps>): List<InstructionGps> =
        liste.filterIndexed { i, instr ->
            if (i == 0) return@filterIndexed true
            val prec = liste[i - 1]
            !(instr.direction == prec.direction &&
                instr.nomRue == prec.nomRue &&
                abs(instr.distanceDepuisDepartMetres - prec.distanceDepuisDepartMetres) < DISTANCE_DOUBLON_M)
        }

    private fun nettoyerAnnoncesFaibles(
        liste: List<InstructionGps>,
        points: List<PointGps>,
        cumulees: DoubleArray,
    ): List<InstructionGps> {
        val resultat = mutableListOf<InstructionGps>()
        var i = 0
        while (i < liste.size) {
            val courante = liste[i]
            if (!estVirageLeger(courante.direction)) {
                resultat += courante
                i++
                continue
            }
            val groupe = mutableListOf(courante)
            var j = i + 1
            while (j < liste.size && estVirageLeger(liste[j].direction)) {
                val ecart = liste[j].distanceDepuisDepartMetres - groupe.last().distanceDepuisDepartMetres
                if (ecart > DISTANCE_FUSION_FAIBLES_M) break
                groupe += liste[j]
                j++
            }
            fusionnerOuGarderGroupe(groupe, points, cumulees)?.let { resultat += it }
            i = j
        }
        return resultat
    }

    private fun fusionnerOuGarderGroupe(
        groupe: List<InstructionGps>,
        points: List<PointGps>,
        cumulees: DoubleArray,
    ): InstructionGps? {
        val premiere = groupe.first()
        val derniere = groupe.last()
        val delta = angleChangementDegres(
            points,
            cumulees,
            premiere.distanceDepuisDepartMetres,
            derniere.distanceDepuisDepartMetres,
        )
        if (groupe.size == 1) {
            return if (delta != null && abs(delta) < SEUIL_COURBE_FAIBLE_DEG) null else premiere
        }
        val nomRue = groupe.lastOrNull { it.nomRue.isNotBlank() }?.nomRue.orEmpty()
        if (delta == null) {
            return premiere.copy(nomRue = nomRue)
        }
        if (abs(delta) < SEUIL_NET_ANNULE_DEG) return null
        return premiere.copy(
            direction = directionVirageDepuisAngle(delta),
            nomRue = nomRue,
        )
    }

    private fun directionVirageDepuisAngle(deltaDegres: Double): DirectionVirage {
        val absAngle = abs(deltaDegres)
        return when {
            absAngle >= SEUIL_DEMI_TOUR_DEG -> DirectionVirage.DEMI_TOUR
            deltaDegres >= SEUIL_VIRAGE_FORT_DEG -> DirectionVirage.FORT_DROITE
            deltaDegres >= SEUIL_VIRAGE_DEG -> DirectionVirage.DROITE
            deltaDegres > 0.0 -> DirectionVirage.LEGER_DROITE
            deltaDegres <= -SEUIL_VIRAGE_FORT_DEG -> DirectionVirage.FORT_GAUCHE
            deltaDegres <= -SEUIL_VIRAGE_DEG -> DirectionVirage.GAUCHE
            else -> DirectionVirage.LEGER_GAUCHE
        }
    }

    private fun estVirageLeger(direction: DirectionVirage): Boolean =
        direction == DirectionVirage.LEGER_GAUCHE || direction == DirectionVirage.LEGER_DROITE

    private fun estInstructionFaible(direction: DirectionVirage): Boolean =
        estVirageLeger(direction) || direction == DirectionVirage.TOUT_DROIT
}
