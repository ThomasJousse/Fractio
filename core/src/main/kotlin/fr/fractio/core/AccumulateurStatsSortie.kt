package fr.fractio.core

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Accumule en direct toutes les métriques d'une sortie (distance GPS filtrée, pointe de vitesse
 * lissée, dénivelé filtré, passages au kilomètre, vitesse par allure et tracé coloré par allure).
 */
class AccumulateurStatsSortie(
    private val programme: Programme,
    private val avecGuidageGps: Boolean,
    etatInitial: EtatStatsSortie? = null,
) {
    private data class SegmentGlissant(val distanceM: Double, val dureeS: Double)

    private val filtre = FiltreDeplacementGps()
    private var dernierEcouleSeanceS: Double = -1.0
    private var distanceTotaleM: Double = 0.0

    // Fenêtre glissante pour une vitesse max réaliste (sans pic GPS ponctuel)
    private val fenetreVitesse = ArrayDeque<SegmentGlissant>()
    private var vitesseMaxKmh: Double? = null

    // Altitude lissée par EMA + hystérésis pour éliminer le bruit barométrique/GPS
    private var altitudeLissee: Double? = null
    private var altitudeReference: Double? = null
    private var denivelePositif: Double = 0.0
    private var deniveleNegatif: Double = 0.0
    private var altitudeDebutKm: Double? = null

    // Passages par kilomètre
    private var prochainKm = 1
    private var tempsDebutKmS: Double = 0.0
    private val kilometres = mutableListOf<PassageKm>()

    // Métriques GPS par allure
    private val distParAllure = mutableMapOf<Allure, Double>()
    private val tempsGpsParAllure = mutableMapOf<Allure, Double>()

    // Tracé validé avec allure pour la carte du journal
    private val pointsTraceAllures = mutableListOf<PointTraceAllure>()
    private var recalculsGps = 0

    init {
        if (etatInitial != null) {
            distanceTotaleM = etatInitial.distanceTotaleM.coerceAtLeast(0.0)
            vitesseMaxKmh = etatInitial.vitesseMaxKmh
            altitudeLissee = etatInitial.altitudeLissee
            altitudeReference = etatInitial.altitudeReference
            denivelePositif = etatInitial.denivelePositif.coerceAtLeast(0.0)
            deniveleNegatif = etatInitial.deniveleNegatif.coerceAtLeast(0.0)
            altitudeDebutKm = etatInitial.altitudeDebutKm
            prochainKm = etatInitial.prochainKm.coerceAtLeast(1)
            tempsDebutKmS = etatInitial.tempsDebutKmS.coerceAtLeast(0.0)
            kilometres.addAll(etatInitial.kilometres)
            distParAllure.putAll(etatInitial.distParAllure)
            tempsGpsParAllure.putAll(etatInitial.tempsGpsParAllure)
            if (etatInitial.pointsTraceAllures.isNotEmpty()) {
                pointsTraceAllures.addAll(etatInitial.pointsTraceAllures)
            } else {
                pointsTraceAllures.addAll(etatInitial.pointsTrace.map { PointTraceAllure(it, null) })
            }
            recalculsGps = etatInitial.recalculsGps.coerceAtLeast(0)
        }
    }

    val distanceParcourueMetres: Int get() = distanceTotaleM.roundToInt()

    fun exporterEtat(): EtatStatsSortie {
        val traceReprise = TraceAllureUtil.simplifierTraceAllures(pointsTraceAllures, MAX_POINTS_REPRISE)
        return EtatStatsSortie(
            distanceTotaleM = distanceTotaleM,
            vitesseMaxKmh = vitesseMaxKmh,
            altitudeLissee = altitudeLissee,
            altitudeReference = altitudeReference,
            denivelePositif = denivelePositif,
            deniveleNegatif = deniveleNegatif,
            altitudeDebutKm = altitudeDebutKm,
            prochainKm = prochainKm,
            tempsDebutKmS = tempsDebutKmS,
            kilometres = kilometres.toList(),
            distParAllure = distParAllure.toMap(),
            tempsGpsParAllure = tempsGpsParAllure.toMap(),
            pointsTrace = traceReprise.map { it.point },
            pointsTraceAllures = traceReprise,
            recalculsGps = recalculsGps,
        )
    }

    fun enregistrerRecalcul() {
        recalculsGps++
    }

    fun enregistrerPoint(
        point: PointGps,
        precisionMetres: Float,
        altitudeMetres: Double?,
        instantElapsedMs: Long,
        ecouleSeanceSecondes: Double,
        allureCourante: Allure?,
    ) {
        if (ecouleSeanceSecondes < 0.0) return

        val resultat = filtre.traiter(point, precisionMetres, instantElapsedMs)
        when (resultat) {
            ResultatPointGps.Ignore -> return
            ResultatPointGps.Initialise -> {
                mettreAJourAltitude(altitudeMetres, precisionMetres)
                enregistrerPointTrace(point, allureCourante, remplacerSiUnique = false)
                dernierEcouleSeanceS = ecouleSeanceSecondes
            }
            ResultatPointGps.Recale -> {
                mettreAJourAltitude(altitudeMetres, precisionMetres)
                enregistrerPointTrace(point, allureCourante, remplacerSiUnique = true)
                dernierEcouleSeanceS = ecouleSeanceSecondes
            }
            is ResultatPointGps.SegmentValide -> {
                mettreAJourAltitude(altitudeMetres, precisionMetres)
                enregistrerPointTrace(point, allureCourante, remplacerSiUnique = false)
                appliquerSegmentValide(resultat, precisionMetres, ecouleSeanceSecondes, allureCourante)
            }
        }
    }

    private fun mettreAJourAltitude(altitudeMetres: Double?, precisionMetres: Float) {
        if (altitudeMetres == null || !altitudeMetres.isFinite() || precisionMetres > PRECISION_ALTITUDE_MAX_M) return
        val precLissee = altitudeLissee
        val nouvelleLissee = if (precLissee == null) altitudeMetres else precLissee * 0.75 + altitudeMetres * 0.25
        altitudeLissee = nouvelleLissee
        val ref = altitudeReference
        if (ref == null) {
            altitudeReference = nouvelleLissee
            altitudeDebutKm = nouvelleLissee
        } else {
            val delta = nouvelleLissee - ref
            if (abs(delta) >= SEUIL_DENIVELE_M) {
                if (delta > 0) denivelePositif += delta else deniveleNegatif += -delta
                altitudeReference = nouvelleLissee
            }
        }
    }

    private fun enregistrerPointTrace(point: PointGps, allureCourante: Allure?, remplacerSiUnique: Boolean) {
        if (remplacerSiUnique && pointsTraceAllures.size == 1 && distanceTotaleM == 0.0) {
            pointsTraceAllures[0] = PointTraceAllure(point, allureCourante)
            return
        }
        val dernier = pointsTraceAllures.lastOrNull()
        val changementAllure = dernier != null && allureCourante != dernier.allure
        if (dernier == null || changementAllure || GeometrieGps.distanceMetres(dernier.point, point) >= PAS_TRACE_M) {
            pointsTraceAllures.add(PointTraceAllure(point, allureCourante))
        }
    }

    private fun appliquerSegmentValide(
        segment: ResultatPointGps.SegmentValide,
        precisionMetres: Float,
        ecouleSeanceSecondes: Double,
        allureCourante: Allure?,
    ) {
        val distAvant = distanceTotaleM
        val d = segment.distanceMetres
        val dtS = segment.dureeSecondes
        distanceTotaleM += d

        if (allureCourante != null && precisionMetres <= PRECISION_ALLURE_MAX_M && dtS <= 20.0) {
            val vKmh = segment.vitesseMs * 3.6
            if (vKmh in ProfilVitesses.bornesPlausibles(allureCourante)) {
                distParAllure[allureCourante] = (distParAllure[allureCourante] ?: 0.0) + d
                tempsGpsParAllure[allureCourante] = (tempsGpsParAllure[allureCourante] ?: 0.0) + dtS
            }
        }

        mettreAJourVitesseMax(d, dtS)
        mettreAJourPassagesKm(distAvant, d, dtS, ecouleSeanceSecondes)
        dernierEcouleSeanceS = ecouleSeanceSecondes
    }

    private fun mettreAJourVitesseMax(d: Double, dtS: Double) {
        fenetreVitesse.addLast(SegmentGlissant(d, dtS))
        var sumT = fenetreVitesse.sumOf { it.dureeS }
        while (fenetreVitesse.size > 1 && sumT - fenetreVitesse.first().dureeS >= FENETRE_POINTE_S) {
            sumT -= fenetreVitesse.removeFirst().dureeS
        }
        val sumD = fenetreVitesse.sumOf { it.distanceM }
        if (sumT >= FENETRE_POINTE_S && sumD >= DISTANCE_MIN_POINTE_M) {
            val vKmh = (sumD / sumT) * 3.6
            if (vKmh <= VITESSE_MAX_AFFICHEE_KMH) {
                val actuelle = vitesseMaxKmh
                if (actuelle == null || vKmh > actuelle) vitesseMaxKmh = vKmh
            }
        }
    }

    private fun mettreAJourPassagesKm(
        distAvant: Double,
        d: Double,
        dtS: Double,
        ecouleSeanceSecondes: Double,
    ) {
        val tDebutSeg = if (dernierEcouleSeanceS >= 0.0) {
            dernierEcouleSeanceS
        } else {
            (ecouleSeanceSecondes - dtS).coerceAtLeast(0.0)
        }
        val dtSeanceS = (ecouleSeanceSecondes - tDebutSeg).coerceAtLeast(0.0)
        while (distanceTotaleM >= prochainKm * 1000.0) {
            val cibleM = prochainKm * 1000.0
            val frac = ((cibleM - distAvant) / d).coerceIn(0.0, 1.0)
            val tPassageS = (tDebutSeg + frac * dtSeanceS).coerceAtLeast(tempsDebutKmS)
            val dureeKmS = (tPassageS - tempsDebutKmS).roundToInt().coerceAtLeast(1)
            val vitesseKm = (3600.0 / dureeKmS * 10.0).roundToInt() / 10.0
            val altActuelle = altitudeLissee
            val altDeb = altitudeDebutKm
            val dAlt = if (altActuelle != null && altDeb != null) (altActuelle - altDeb).roundToInt() else null
            kilometres.add(PassageKm(prochainKm, dureeKmS, vitesseKm, dAlt))
            tempsDebutKmS = tPassageS
            altitudeDebutKm = altActuelle
            prochainKm++
        }
    }

    fun construire(
        dureeCourueSecondes: Int,
        terminee: Boolean,
        distanceFinaleMetres: Int? = null,
        parcoursGuide: ParcoursBoucle? = null,
        anticipee: Boolean = false,
    ): StatsSortie {
        val complete = terminee && !anticipee
        val dureeEffective = if (complete) programme.dureeSeanceSecondes else dureeCourueSecondes.coerceIn(0, programme.dureeSeanceSecondes)

        val tempsProgrammeParAllure = LinkedHashMap<Allure, Int>()
        var etapesTerminees = 0
        for (e in programme.etapes) {
            if (complete || dureeEffective >= e.finSecondes) {
                etapesTerminees++
                tempsProgrammeParAllure[e.allure] = (tempsProgrammeParAllure[e.allure] ?: 0) + e.dureeSecondes
            } else if (dureeEffective > e.debutSecondes) {
                val partiel = dureeEffective - e.debutSecondes
                tempsProgrammeParAllure[e.allure] = (tempsProgrammeParAllure[e.allure] ?: 0) + partiel
            }
        }

        val parAllure = Allure.entries.mapNotNull { allure ->
            val duree = tempsProgrammeParAllure[allure] ?: return@mapNotNull null
            if (duree <= 0) return@mapNotNull null
            val dGps = distParAllure[allure]
            val tGps = tempsGpsParAllure[allure]
            val distM = dGps?.takeIf { it >= 25.0 }?.roundToInt()
            val vit = if (dGps != null && tGps != null && tGps >= 15.0 && dGps >= 25.0) {
                ((dGps / tGps) * 3.6 * 10.0).roundToInt() / 10.0
            } else {
                null
            }
            StatAllure(allure = allure, dureeSecondes = duree, distanceMetres = distM, vitesseKmh = vit)
        }

        val dPlus = if (altitudeLissee != null) denivelePositif.roundToInt() else null
        val dMoins = if (altitudeLissee != null) deniveleNegatif.roundToInt() else null
        val distPourCalories = distanceFinaleMetres ?: distanceParcourueMetres.takeIf { it > 0 }
        val traceAllures = TraceAllureUtil.simplifierTraceAllures(pointsTraceAllures, MAX_POINTS_TRACE_ALLURES)
        val traceCompacte = simplifierTrace(traceAllures.map { it.point }, MAX_POINTS_TRACE)

        return StatsSortie(
            dureePrevueSecondes = programme.dureeSeanceSecondes,
            etapesTerminees = etapesTerminees,
            etapesTotales = programme.etapes.size,
            parAllure = parAllure,
            vitesseMaxKmh = vitesseMaxKmh?.let { (it * 10.0).roundToInt() / 10.0 },
            denivelePositifMetres = dPlus,
            deniveleNegatifMetres = dMoins,
            kilometres = kilometres.toList(),
            caloriesEstimees = FormateurStats.estimerCalories(distPourCalories, dureeEffective, parAllure, dPlus),
            trace = traceCompacte,
            traceAllures = traceAllures,
            avecGuidageGps = avecGuidageGps,
            recalculsGps = recalculsGps,
            parcoursGuide = parcoursGuide,
        )
    }

    companion object {
        private const val PRECISION_ALLURE_MAX_M = 20f
        private const val PRECISION_ALTITUDE_MAX_M = 20f
        private const val VITESSE_MAX_AFFICHEE_KMH = 26.0
        private const val FENETRE_POINTE_S = 12.0
        private const val DISTANCE_MIN_POINTE_M = 25.0
        private const val SEUIL_DENIVELE_M = 4.0
        private const val PAS_TRACE_M = 10.0
        private const val MAX_POINTS_TRACE = 90
        private const val MAX_POINTS_TRACE_ALLURES = 300
        private const val MAX_POINTS_REPRISE = 400

        /** Réduit une trace à au plus [maxPoints] sommets en gardant départ et arrivée. */
        fun simplifierTrace(points: List<PointGps>, maxPoints: Int): List<PointGps> {
            if (points.size <= maxPoints) return points.toList()
            val resultat = ArrayList<PointGps>(maxPoints)
            val pas = (points.size - 1).toDouble() / (maxPoints - 1)
            for (i in 0 until maxPoints - 1) {
                resultat.add(points[(i * pas).roundToInt()])
            }
            resultat.add(points.last())
            return resultat
        }
    }
}
