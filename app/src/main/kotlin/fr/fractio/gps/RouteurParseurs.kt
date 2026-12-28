package fr.fractio.gps

import fr.fractio.core.DirectionVirage
import fr.fractio.core.GeometrieGps
import fr.fractio.core.InstructionGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

private val jsonRouteur = Json { ignoreUnknownKeys = true }

internal fun parserReponseValhalla(corps: String, departDefaut: PointGps): ParcoursBoucle {
    val racine = jsonRouteur.parseToJsonElement(corps).jsonObject
    val trip = racine["trip"]?.jsonObject ?: throw RouteurBoucle.Erreur("Réponse Valhalla incomplète.")
    val legs = trip["legs"]?.jsonArray ?: throw RouteurBoucle.Erreur("Aucun tronçon Valhalla.")

    val tousPoints = mutableListOf<PointGps>()
    val instructions = mutableListOf<InstructionGps>()
    var distanceCumulee = 0.0

    for (legEl in legs) {
        val leg = legEl.jsonObject
        val shape = leg["shape"]?.jsonPrimitive?.content.orEmpty()
        val ptsLeg = GeometrieGps.decoderPolyline(shape, precision = 6)
        val cumLeg = GeometrieGps.distancesCumulees(ptsLeg)

        val debut = if (tousPoints.isEmpty()) 0 else 1
        for (k in debut until ptsLeg.size) tousPoints.add(ptsLeg[k])

        val maneuvers = leg["maneuvers"]?.jsonArray.orEmpty()
        for (mEl in maneuvers) {
            val m = mEl.jsonObject
            val type = m["type"]?.jsonPrimitive?.int ?: continue
            val dir = directionValhalla(type) ?: continue
            // Ignore les départs/arrivées intermédiaires entre deux waypoints
            if (dir == DirectionVirage.DEPART && instructions.isNotEmpty()) continue
            if (dir == DirectionVirage.ARRIVEE && legEl != legs.last()) continue
            val shapeIdx = (m["begin_shape_index"]?.jsonPrimitive?.int ?: 0).coerceIn(0, (ptsLeg.size - 1).coerceAtLeast(0))
            val pt = ptsLeg.getOrNull(shapeIdx) ?: departDefaut
            val rue = m["street_names"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.content.orEmpty()
            val sortieRp = m["roundabout_exit_count"]?.jsonPrimitive?.int
            val distDepuisDepart = distanceCumulee + (cumLeg.getOrNull(shapeIdx) ?: 0.0)
            instructions.add(
                InstructionGps(
                    direction = dir,
                    nomRue = rue,
                    point = pt,
                    distanceDepuisDepartMetres = distDepuisDepart,
                    sortieRondPoint = sortieRp,
                ),
            )
        }
        distanceCumulee += cumLeg.lastOrNull() ?: 0.0
    }

    if (tousPoints.size < 2) throw RouteurBoucle.Erreur("Tracé Valhalla vide.")
    val distTotale = distanceCumulee.toInt().coerceAtLeast(1)
    return ParcoursBoucle(
        depart = tousPoints.first(),
        points = tousPoints,
        instructions = filtrerInstructionsRedondantes(instructions),
        distanceTotaleMetres = distTotale,
        source = "OpenStreetMap (Valhalla)",
    )
}

internal fun parserReponseOsrm(corps: String, departDefaut: PointGps): ParcoursBoucle {
    val racine = jsonRouteur.parseToJsonElement(corps).jsonObject
    val route = racine["routes"]?.jsonArray?.firstOrNull()?.jsonObject
        ?: throw RouteurBoucle.Erreur("Aucun itinéraire OSRM trouvé.")
    val geom = route["geometry"]?.jsonPrimitive?.content.orEmpty()
    val points = GeometrieGps.decoderPolyline(geom, precision = 5)
    if (points.size < 2) throw RouteurBoucle.Erreur("Tracé OSRM vide.")

    val instructions = mutableListOf<InstructionGps>()
    var distCum = 0.0
    val legs = route["legs"]?.jsonArray.orEmpty()
    for ((legIdx, legEl) in legs.withIndex()) {
        val steps = legEl.jsonObject["steps"]?.jsonArray.orEmpty()
        for (stepEl in steps) {
            val step = stepEl.jsonObject
            val maneuver = step["maneuver"]?.jsonObject ?: continue
            val type = maneuver["type"]?.jsonPrimitive?.content.orEmpty()
            val mod = maneuver["modifier"]?.jsonPrimitive?.content.orEmpty()
            val dir = directionOsrm(type, mod)
            if (dir != null) {
                val estDepartIntermediaire = dir == DirectionVirage.DEPART && instructions.isNotEmpty()
                val estArriveeIntermediaire = dir == DirectionVirage.ARRIVEE && legIdx < legs.lastIndex
                if (!estDepartIntermediaire && !estArriveeIntermediaire) {
                    val loc = maneuver["location"]?.jsonArray
                    val pt = if (loc != null && loc.size >= 2) {
                        PointGps(loc[1].jsonPrimitive.double, loc[0].jsonPrimitive.double)
                    } else {
                        departDefaut
                    }
                    val rue = step["name"]?.jsonPrimitive?.content.orEmpty()
                    val sortieRp = maneuver["exit"]?.jsonPrimitive?.int
                    instructions.add(InstructionGps(dir, rue, pt, distCum, sortieRp))
                }
            }
            distCum += step["distance"]?.jsonPrimitive?.double ?: 0.0
        }
    }
    val distTotale = (route["distance"]?.jsonPrimitive?.double ?: GeometrieGps.longueurTraceMetres(points)).toInt()
    return ParcoursBoucle(
        depart = points.first(),
        points = points,
        instructions = filtrerInstructionsRedondantes(instructions),
        distanceTotaleMetres = distTotale.coerceAtLeast(1),
        source = "OpenStreetMap (OSRM)",
    )
}

internal fun parserReponseOrs(corps: String, departDefaut: PointGps): ParcoursBoucle {
    val racine = jsonRouteur.parseToJsonElement(corps).jsonObject
    val route = racine["routes"]?.jsonArray?.firstOrNull()?.jsonObject
        ?: throw RouteurBoucle.Erreur("Aucun itinéraire OpenRouteService.")
    val geom = route["geometry"]?.jsonPrimitive?.content.orEmpty()
    val points = GeometrieGps.decoderPolyline(geom, precision = 5)
    if (points.size < 2) throw RouteurBoucle.Erreur("Tracé ORS vide.")

    val cum = GeometrieGps.distancesCumulees(points)
    val instructions = mutableListOf<InstructionGps>()
    val segments = route["segments"]?.jsonArray.orEmpty()
    for ((segIdx, segEl) in segments.withIndex()) {
        val steps = segEl.jsonObject["steps"]?.jsonArray.orEmpty()
        for (stepEl in steps) {
            val step = stepEl.jsonObject
            val type = step["type"]?.jsonPrimitive?.int ?: continue
            val dir = directionOrs(type) ?: continue
            if (dir == DirectionVirage.DEPART && instructions.isNotEmpty()) continue
            if (dir == DirectionVirage.ARRIVEE && segIdx < segments.lastIndex) continue
            val wpIdx = step["way_points"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.int ?: 0
            val idx = wpIdx.coerceIn(0, points.lastIndex)
            val rue = step["name"]?.jsonPrimitive?.content?.takeUnless { it == "-" }.orEmpty()
            val sortieRp = step["exit_number"]?.jsonPrimitive?.int
            instructions.add(InstructionGps(dir, rue, points[idx], cum[idx], sortieRp))
        }
    }
    val distTotale = (route["summary"]?.jsonObject?.get("distance")?.jsonPrimitive?.double
        ?: cum.lastOrNull() ?: 0.0).toInt()
    return ParcoursBoucle(
        depart = points.first(),
        points = points,
        instructions = filtrerInstructionsRedondantes(instructions),
        distanceTotaleMetres = distTotale.coerceAtLeast(1),
        source = "OpenRouteService",
    )
}

private fun directionValhalla(type: Int): DirectionVirage? = when (type) {
    1, 2, 3 -> DirectionVirage.DEPART
    4, 5, 6 -> DirectionVirage.ARRIVEE
    7, 8 -> DirectionVirage.TOUT_DROIT
    9, 18, 20 -> DirectionVirage.LEGER_DROITE
    10, 22 -> DirectionVirage.DROITE
    11 -> DirectionVirage.FORT_DROITE
    12, 13 -> DirectionVirage.DEMI_TOUR
    14 -> DirectionVirage.FORT_GAUCHE
    15, 23 -> DirectionVirage.GAUCHE
    16, 19, 21 -> DirectionVirage.LEGER_GAUCHE
    26 -> DirectionVirage.ROND_POINT
    else -> null
}

private fun directionOsrm(type: String, modifier: String): DirectionVirage? = when (type) {
    "depart" -> DirectionVirage.DEPART
    "arrive" -> DirectionVirage.ARRIVEE
    "roundabout", "rotary" -> DirectionVirage.ROND_POINT
    "turn", "end of road", "fork", "new name", "continue" -> when (modifier) {
        "right" -> DirectionVirage.DROITE
        "slight right" -> DirectionVirage.LEGER_DROITE
        "sharp right" -> DirectionVirage.FORT_DROITE
        "left" -> DirectionVirage.GAUCHE
        "slight left" -> DirectionVirage.LEGER_GAUCHE
        "sharp left" -> DirectionVirage.FORT_GAUCHE
        "uturn" -> DirectionVirage.DEMI_TOUR
        "straight" -> if (type == "turn") DirectionVirage.TOUT_DROIT else null
        else -> null
    }
    else -> null
}

private fun directionOrs(type: Int): DirectionVirage? = when (type) {
    0 -> DirectionVirage.GAUCHE
    1 -> DirectionVirage.DROITE
    2 -> DirectionVirage.FORT_GAUCHE
    3 -> DirectionVirage.FORT_DROITE
    4 -> DirectionVirage.LEGER_GAUCHE
    5 -> DirectionVirage.LEGER_DROITE
    6 -> DirectionVirage.TOUT_DROIT
    7 -> DirectionVirage.ROND_POINT
    9 -> DirectionVirage.DEMI_TOUR
    10 -> DirectionVirage.ARRIVEE
    11 -> DirectionVirage.DEPART
    12 -> DirectionVirage.LEGER_GAUCHE
    13 -> DirectionVirage.LEGER_DROITE
    else -> null
}

/** Supprime les instructions « Tout droit » inutiles qui n'apportent rien au guidage. */
private fun filtrerInstructionsRedondantes(liste: List<InstructionGps>): List<InstructionGps> =
    liste.filterIndexed { i, instr ->
        if (instr.direction == DirectionVirage.TOUT_DROIT && instr.nomRue.isBlank()) return@filterIndexed false
        if (i > 0) {
            val prec = liste[i - 1]
            if (instr.direction == prec.direction &&
                instr.nomRue == prec.nomRue &&
                abs(instr.distanceDepuisDepartMetres - prec.distanceDepuisDepartMetres) < 20.0
            ) {
                return@filterIndexed false
            }
        }
        true
    }
