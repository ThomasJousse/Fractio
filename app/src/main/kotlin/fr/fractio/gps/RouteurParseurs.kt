package fr.fractio.gps

import fr.fractio.core.DirectionVirage
import fr.fractio.core.GeometrieGps
import fr.fractio.core.InstructionBruteGps
import fr.fractio.core.InstructionGps
import fr.fractio.core.NettoyageInstructionsGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private val jsonRouteur = Json { ignoreUnknownKeys = true }

private const val VALHALLA_ROND_POINT_ENTREE = 26
private const val VALHALLA_ROND_POINT_SORTIE = 27
private const val ORS_ROND_POINT_SORTIE = 8

internal fun parserReponseValhalla(corps: String, departDefaut: PointGps): ParcoursBoucle {
    val racine = jsonRouteur.parseToJsonElement(corps).jsonObject
    val trip = racine["trip"]?.jsonObject ?: throw RouteurBoucle.Erreur("Réponse Valhalla incomplète.")
    val legs = trip["legs"]?.jsonArray ?: throw RouteurBoucle.Erreur("Aucun tronçon Valhalla.")

    val tousPoints = mutableListOf<PointGps>()
    val instructions = mutableListOf<InstructionBruteGps>()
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
            val type = m["type"]?.jsonPrimitive?.intOrNull ?: continue
            val dernierIndex = (ptsLeg.size - 1).coerceAtLeast(0)
            val shapeIdx = (m["begin_shape_index"]?.jsonPrimitive?.intOrNull ?: 0).coerceIn(0, dernierIndex)
            val endShapeIdx = (m["end_shape_index"]?.jsonPrimitive?.intOrNull ?: shapeIdx).coerceIn(shapeIdx, dernierIndex)
            val rue = m["street_names"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
            val distDepuisDepart = distanceCumulee + (cumLeg.getOrNull(shapeIdx) ?: 0.0)
            val distFin = distanceCumulee + (cumLeg.getOrNull(endShapeIdx) ?: 0.0)

            if (type == VALHALLA_ROND_POINT_SORTIE) {
                fusionnerSortieRondPoint(instructions, rue, distDepuisDepart)
                continue
            }

            val dir = directionValhalla(type) ?: continue
            // Ignore les départs/arrivées intermédiaires entre deux waypoints
            if (dir == DirectionVirage.DEPART && instructions.isNotEmpty()) continue
            if (dir == DirectionVirage.ARRIVEE && legEl != legs.last()) continue
            val pt = ptsLeg.getOrNull(shapeIdx) ?: departDefaut
            val sortieRp = if (type == VALHALLA_ROND_POINT_ENTREE) {
                m["roundabout_exit_count"]?.jsonPrimitive?.intOrNull
            } else {
                null
            }
            val distSortie = if (dir == DirectionVirage.ROND_POINT) distFin else null
            instructions.add(
                InstructionBruteGps(
                    instruction = InstructionGps(
                        direction = dir,
                        nomRue = rue,
                        point = pt,
                        distanceDepuisDepartMetres = distDepuisDepart,
                        sortieRondPoint = sortieRp,
                    ),
                    distanceSortieMetres = distSortie,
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
        instructions = NettoyageInstructionsGps.nettoyer(instructions, tousPoints),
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

    val instructions = mutableListOf<InstructionBruteGps>()
    var distCum = 0.0
    val legs = route["legs"]?.jsonArray.orEmpty()
    for ((legIdx, legEl) in legs.withIndex()) {
        val steps = legEl.jsonObject["steps"]?.jsonArray.orEmpty()
        for (stepEl in steps) {
            val step = stepEl.jsonObject
            val maneuver = step["maneuver"]?.jsonObject ?: continue
            val type = maneuver["type"]?.jsonPrimitive?.content.orEmpty()
            val mod = maneuver["modifier"]?.jsonPrimitive?.content.orEmpty()
            val rue = step["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val distStep = step["distance"]?.jsonPrimitive?.doubleOrNull ?: 0.0

            if (type == "exit roundabout" || type == "exit rotary") {
                fusionnerSortieRondPoint(instructions, rue, distCum)
                distCum += distStep
                continue
            }

            val dir = directionOsrm(type, mod)
            if (dir != null) {
                val estDepartIntermediaire = dir == DirectionVirage.DEPART && instructions.isNotEmpty()
                val estArriveeIntermediaire = dir == DirectionVirage.ARRIVEE && legIdx < legs.lastIndex
                if (!estDepartIntermediaire && !estArriveeIntermediaire) {
                    val loc = maneuver["location"] as? JsonArray
                    val lon = (loc?.getOrNull(0) as? JsonPrimitive)?.doubleOrNull
                    val lat = (loc?.getOrNull(1) as? JsonPrimitive)?.doubleOrNull
                    val pt = if (lat != null && lon != null && lat.isFinite() && lon.isFinite()) {
                        PointGps(lat, lon)
                    } else {
                        departDefaut
                    }
                    val estRondPoint = dir == DirectionVirage.ROND_POINT
                    val sortieRp = if (estRondPoint) maneuver["exit"]?.jsonPrimitive?.intOrNull else null
                    // Pour « roundabout » / « rotary », modifier décrit l'entrée et non la sortie.
                    // Pour « roundabout turn », modifier sert de repli si la géométrie ne suffit pas.
                    val dirRepli = if (type == "roundabout turn") directionDepuisModificateurOsrm(mod) else null
                    val distSortie = if (estRondPoint) distCum + distStep else null
                    instructions.add(
                        InstructionBruteGps(
                            instruction = InstructionGps(
                                direction = dir,
                                nomRue = rue,
                                point = pt,
                                distanceDepuisDepartMetres = distCum,
                                sortieRondPoint = sortieRp,
                                directionSortieRondPoint = dirRepli,
                            ),
                            distanceSortieMetres = distSortie,
                        ),
                    )
                }
            }
            distCum += distStep
        }
    }
    val distTotale = (route["distance"]?.jsonPrimitive?.doubleOrNull ?: GeometrieGps.longueurTraceMetres(points)).toInt()
    return ParcoursBoucle(
        depart = points.first(),
        points = points,
        instructions = NettoyageInstructionsGps.nettoyer(instructions, points),
        distanceTotaleMetres = distTotale.coerceAtLeast(1),
        source = "OpenStreetMap (OSRM)",
    )
}

internal fun parserReponseOrs(corps: String): ParcoursBoucle {
    val racine = jsonRouteur.parseToJsonElement(corps).jsonObject
    val route = racine["routes"]?.jsonArray?.firstOrNull()?.jsonObject
        ?: throw RouteurBoucle.Erreur("Aucun itinéraire OpenRouteService.")
    val geom = route["geometry"]?.jsonPrimitive?.content.orEmpty()
    val points = GeometrieGps.decoderPolyline(geom, precision = 5)
    if (points.size < 2) throw RouteurBoucle.Erreur("Tracé ORS vide.")

    val cum = GeometrieGps.distancesCumulees(points)
    val instructions = mutableListOf<InstructionBruteGps>()
    val segments = route["segments"]?.jsonArray.orEmpty()
    for ((segIdx, segEl) in segments.withIndex()) {
        val steps = segEl.jsonObject["steps"]?.jsonArray.orEmpty()
        for (stepEl in steps) {
            val step = stepEl.jsonObject
            val type = step["type"]?.jsonPrimitive?.intOrNull ?: continue
            val wayPoints = step["way_points"]?.jsonArray
            val wpDebut = wayPoints?.firstOrNull()?.jsonPrimitive?.intOrNull ?: 0
            val wpFin = wayPoints?.getOrNull(1)?.jsonPrimitive?.intOrNull ?: wpDebut
            val idxDebut = wpDebut.coerceIn(0, points.lastIndex)
            val idxFin = wpFin.coerceIn(idxDebut, points.lastIndex)
            val rue = step["name"]?.jsonPrimitive?.contentOrNull?.takeUnless { it == "-" }.orEmpty()

            if (type == ORS_ROND_POINT_SORTIE) {
                fusionnerSortieRondPoint(instructions, rue, cum[idxDebut])
                continue
            }

            val dir = directionOrs(type) ?: continue
            if (dir == DirectionVirage.DEPART && instructions.isNotEmpty()) continue
            if (dir == DirectionVirage.ARRIVEE && segIdx < segments.lastIndex) continue
            val sortieRp = if (dir == DirectionVirage.ROND_POINT) step["exit_number"]?.jsonPrimitive?.intOrNull else null
            val distSortie = if (dir == DirectionVirage.ROND_POINT) cum[idxFin] else null
            instructions.add(
                InstructionBruteGps(
                    instruction = InstructionGps(
                        direction = dir,
                        nomRue = rue,
                        point = points[idxDebut],
                        distanceDepuisDepartMetres = cum[idxDebut],
                        sortieRondPoint = sortieRp,
                    ),
                    distanceSortieMetres = distSortie,
                ),
            )
        }
    }
    val distTotale = (route["summary"]?.jsonObject?.get("distance")?.jsonPrimitive?.doubleOrNull
        ?: cum.lastOrNull() ?: 0.0).toInt()
    return ParcoursBoucle(
        depart = points.first(),
        points = points,
        instructions = NettoyageInstructionsGps.nettoyer(instructions, points),
        distanceTotaleMetres = distTotale.coerceAtLeast(1),
        source = "OpenRouteService",
    )
}

/** Rattache le nom de rue et le point de sortie d'une étape « sortie de rond-point » à son entrée. */
private fun fusionnerSortieRondPoint(
    instructions: MutableList<InstructionBruteGps>,
    nomRueSortie: String,
    distanceSortieMetres: Double,
) {
    val indexRondPoint = (instructions.lastIndex downTo 0).firstOrNull { idx ->
        val dir = instructions[idx].instruction.direction
        if (dir == DirectionVirage.ROND_POINT) return@firstOrNull true
        val estFaible = dir == DirectionVirage.LEGER_GAUCHE ||
            dir == DirectionVirage.LEGER_DROITE ||
            dir == DirectionVirage.TOUT_DROIT
        if (!estFaible) return
        false
    } ?: return
    val precedent = instructions[indexRondPoint]
    val dEntree = precedent.instruction.distanceDepuisDepartMetres
    val finEstimee = precedent.distanceSortieMetres ?: dEntree
    val ecartMax = if (finEstimee > dEntree) 30.0 else 250.0
    if (distanceSortieMetres - finEstimee > ecartMax) return
    val rueFinale = nomRueSortie.takeIf { it.isNotBlank() } ?: precedent.instruction.nomRue
    instructions[indexRondPoint] = precedent.copy(
        instruction = precedent.instruction.copy(nomRue = rueFinale),
        distanceSortieMetres = distanceSortieMetres.coerceAtLeast(precedent.instruction.distanceDepuisDepartMetres),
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
    VALHALLA_ROND_POINT_ENTREE -> DirectionVirage.ROND_POINT
    else -> null
}

private fun directionOsrm(type: String, modifier: String): DirectionVirage? = when (type) {
    "depart" -> DirectionVirage.DEPART
    "arrive" -> DirectionVirage.ARRIVEE
    "roundabout", "rotary", "roundabout turn" -> DirectionVirage.ROND_POINT
    "turn", "end of road", "fork", "new name", "continue" -> when (modifier) {
        "straight" -> if (type == "turn") DirectionVirage.TOUT_DROIT else null
        else -> directionDepuisModificateurOsrm(modifier)
    }
    else -> null
}

private fun directionDepuisModificateurOsrm(modifier: String): DirectionVirage? = when (modifier) {
    "right" -> DirectionVirage.DROITE
    "slight right" -> DirectionVirage.LEGER_DROITE
    "sharp right" -> DirectionVirage.FORT_DROITE
    "left" -> DirectionVirage.GAUCHE
    "slight left" -> DirectionVirage.LEGER_GAUCHE
    "sharp left" -> DirectionVirage.FORT_GAUCHE
    "uturn" -> DirectionVirage.DEMI_TOUR
    "straight" -> DirectionVirage.TOUT_DROIT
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
