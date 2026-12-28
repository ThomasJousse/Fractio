package fr.fractio.gps

import fr.fractio.core.DirectionVirage
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.GeometrieGps
import fr.fractio.core.InstructionGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs

/**
 * Calcule des boucles piétonnes gratuites sur OpenStreetMap :
 * 1. OpenRouteService (`round_trip` natif, gratuit avec clé) si une clé est renseignée.
 * 2. Valhalla OpenStreetMap public (`pedestrian`, zéro clé, privilégie chemins et rues calmes).
 * 3. Repli automatique sur OSRM piéton OpenStreetMap (zéro clé).
 */
object RouteurBoucle {

    class Erreur(message: String) : Exception(message)

    private val json = Json { ignoreUnknownKeys = true }

    /** Génère une boucle partant et revenant à [depart] pour environ [distanceCibleMetres]. */
    suspend fun genererBoucle(
        depart: PointGps,
        distanceCibleMetres: Double,
        indexCap: Int = 0,
        cleOrs: String = "",
        capDegres: Double? = null,
        sensHoraire: Boolean? = null,
    ): ParcoursBoucle = withContext(Dispatchers.IO) {
        val cible = distanceCibleMetres.coerceIn(
            GenerateurWaypoints.DISTANCE_BOUCLE_MIN_METRES,
            GenerateurWaypoints.DISTANCE_BOUCLE_MAX_METRES,
        )
        val cap = capDegres ?: GenerateurWaypoints.capPourIndex(indexCap)
        val horaire = sensHoraire ?: ((indexCap / 8) % 2 == 0)
        val pilotageExplicite = capDegres != null || sensHoraire != null

        // 1. OpenRouteService si clé fournie (waypoints dirigés si cap/sens imposés, sinon round_trip natif)
        if (cleOrs.isNotBlank()) {
            ensureActive()
            try {
                return@withContext if (pilotageExplicite) {
                    boucleAjustee(depart, cible, cap, horaire) { waypoints ->
                        itineraireOrs(waypoints, cleOrs)
                    }
                } else {
                    boucleOrs(depart, cible, seed = indexCap + 1, cle = cleOrs)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Repli transparent vers Valhalla / OSRM gratuit
            }
        }

        // 2. Valhalla piéton (zéro clé) avec ajustement du facteur de détour si écart > 12 %
        ensureActive()
        try {
            return@withContext boucleAjustee(depart, cible, cap, horaire) { waypoints ->
                itineraireValhalla(waypoints)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Repli vers OSRM piéton
        }

        // 3. OSRM piéton (zéro clé)
        ensureActive()
        try {
            return@withContext boucleAjustee(depart, cible, cap, horaire) { waypoints ->
                itineraireOsrm(waypoints)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw Erreur("Impossible de calculer la boucle (vérifie ta connexion internet). ${e.message.orEmpty()}")
        }
    }

    /** Recalcule un retour de [position] vers [domicile] calibré sur [distanceRestanteCibleMetres]. */
    suspend fun recalculerRetour(
        position: PointGps,
        domicile: PointGps,
        distanceRestanteCibleMetres: Double,
        capActuelDegres: Double,
        cleOrs: String = "",
    ): ParcoursBoucle = withContext(Dispatchers.IO) {
        val waypoints = GenerateurWaypoints.retourAjuste(
            position = position,
            domicile = domicile,
            distanceRestanteCibleMetres = distanceRestanteCibleMetres,
            capActuelDegres = capActuelDegres,
        )
        if (cleOrs.isNotBlank()) {
            ensureActive()
            try {
                return@withContext itineraireOrs(waypoints, cleOrs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        ensureActive()
        try {
            return@withContext itineraireValhalla(waypoints)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        ensureActive()
        try {
            return@withContext itineraireOsrm(waypoints)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw Erreur("Recalcul impossible hors réseau : ${e.message}")
        }
    }

    private suspend fun boucleAjustee(
        depart: PointGps,
        cibleMetres: Double,
        capDegres: Double,
        sensHoraire: Boolean,
        calculer: (List<PointGps>) -> ParcoursBoucle,
    ): ParcoursBoucle {
        var facteur = 1.32
        var meilleur = calculer(GenerateurWaypoints.boucle(depart, cibleMetres, capDegres, facteur, sensHoraire))
        val ratio = meilleur.distanceTotaleMetres / cibleMetres
        if (ratio !in 0.88..1.12) {
            currentCoroutineContext().ensureActive()
            facteur = (facteur * ratio).coerceIn(1.05, 2.2)
            val essai2 = calculer(GenerateurWaypoints.boucle(depart, cibleMetres, capDegres, facteur, sensHoraire))
            if (abs(essai2.distanceTotaleMetres - cibleMetres) < abs(meilleur.distanceTotaleMetres - cibleMetres)) {
                meilleur = essai2
            }
        }
        return meilleur
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 1. Valhalla OpenStreetMap (gratuit, sans clé, chemins & rues calmes)
    // ─────────────────────────────────────────────────────────────────────────

    private fun itineraireValhalla(waypoints: List<PointGps>): ParcoursBoucle {
        val corps = buildJsonObject {
            put(
                "locations",
                buildJsonArray {
                    for ((idx, p) in waypoints.withIndex()) {
                        val intermediaire = idx in 1 until waypoints.lastIndex
                        add(
                            buildJsonObject {
                                put("lat", p.lat)
                                put("lon", p.lon)
                                // « through » + rayon 120 m sur les points intermédiaires : évite les impasses et demi-tours en antenne.
                                put("type", if (intermediaire) "through" else "break")
                                if (intermediaire) put("radius", 120)
                            },
                        )
                    }
                },
            )
            put("costing", "pedestrian")
            put(
                "costing_options",
                buildJsonObject {
                    put(
                        "pedestrian",
                        buildJsonObject {
                            put("walkway_factor", 0.75)
                            put("use_roads", 0.35)
                            put("alley_factor", 2.0)
                            put("walking_speed", 5.1)
                        },
                    )
                },
            )
            put(
                "directions_options",
                buildJsonObject {
                    put("units", "kilometers")
                    put("language", "fr-FR")
                },
            )
        }.toString()

        val reponse = requetePost("https://valhalla1.openstreetmap.de/route", corps)
        return parserValhalla(reponse, waypoints.first())
    }

    internal fun parserValhalla(corps: String, departDefaut: PointGps): ParcoursBoucle {
        val racine = json.parseToJsonElement(corps).jsonObject
        val trip = racine["trip"]?.jsonObject ?: throw Erreur("Réponse Valhalla incomplète.")
        val legs = trip["legs"]?.jsonArray ?: throw Erreur("Aucun tronçon Valhalla.")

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

        if (tousPoints.size < 2) throw Erreur("Tracé Valhalla vide.")
        val distTotale = distanceCumulee.toInt().coerceAtLeast(1)
        return ParcoursBoucle(
            depart = tousPoints.first(),
            points = tousPoints,
            instructions = filtrerInstructionsRedondantes(instructions),
            distanceTotaleMetres = distTotale,
            source = "OpenStreetMap (Valhalla)",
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

    // ─────────────────────────────────────────────────────────────────────────
    // 2. OSRM OpenStreetMap piéton (repli gratuit, sans clé)
    // ─────────────────────────────────────────────────────────────────────────

    private fun itineraireOsrm(waypoints: List<PointGps>): ParcoursBoucle {
        val coords = waypoints.joinToString(";") {
            String.format(Locale.US, "%.6f,%.6f", it.lon, it.lat)
        }
        val url = "https://routing.openstreetmap.de/routed-foot/route/v1/foot/$coords" +
            "?overview=full&geometries=polyline&steps=true&continue_straight=true"
        val reponse = requeteGet(url)
        return parserOsrm(reponse, waypoints.first())
    }

    internal fun parserOsrm(corps: String, departDefaut: PointGps): ParcoursBoucle {
        val racine = json.parseToJsonElement(corps).jsonObject
        val route = racine["routes"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: throw Erreur("Aucun itinéraire OSRM trouvé.")
        val geom = route["geometry"]?.jsonPrimitive?.content.orEmpty()
        val points = GeometrieGps.decoderPolyline(geom, precision = 5)
        if (points.size < 2) throw Erreur("Tracé OSRM vide.")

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

    // ─────────────────────────────────────────────────────────────────────────
    // 3. OpenRouteService (optionnel, clé gratuite, `round_trip` natif)
    // ─────────────────────────────────────────────────────────────────────────

    private fun boucleOrs(depart: PointGps, distanceCibleMetres: Double, seed: Int, cle: String): ParcoursBoucle {
        val corps = buildJsonObject {
            put(
                "coordinates",
                buildJsonArray {
                    add(buildJsonArray { add(JsonPrimitive(depart.lon)); add(JsonPrimitive(depart.lat)) })
                },
            )
            put("language", "fr")
            put("instructions", true)
            put(
                "options",
                buildJsonObject {
                    put(
                        "round_trip",
                        buildJsonObject {
                            put("length", distanceCibleMetres.toInt())
                            put("points", 4)
                            put("seed", seed)
                        },
                    )
                },
            )
        }.toString()
        val reponse = requetePost("https://api.openrouteservice.org/v2/directions/foot-walking/json", corps, cle)
        return parserOrs(reponse, depart)
    }

    private fun itineraireOrs(waypoints: List<PointGps>, cle: String): ParcoursBoucle {
        val corps = buildJsonObject {
            put(
                "coordinates",
                buildJsonArray {
                    for (p in waypoints) {
                        add(buildJsonArray { add(JsonPrimitive(p.lon)); add(JsonPrimitive(p.lat)) })
                    }
                },
            )
            put("language", "fr")
            put("instructions", true)
        }.toString()
        val reponse = requetePost("https://api.openrouteservice.org/v2/directions/foot-walking/json", corps, cle)
        return parserOrs(reponse, waypoints.first())
    }

    internal fun parserOrs(corps: String, departDefaut: PointGps): ParcoursBoucle {
        val racine = json.parseToJsonElement(corps).jsonObject
        val route = racine["routes"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: throw Erreur("Aucun itinéraire OpenRouteService.")
        val geom = route["geometry"]?.jsonPrimitive?.content.orEmpty()
        val points = GeometrieGps.decoderPolyline(geom, precision = 5)
        if (points.size < 2) throw Erreur("Tracé ORS vide.")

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

    // ─────────────────────────────────────────────────────────────────────────
    // HTTP
    // ─────────────────────────────────────────────────────────────────────────

    private fun requeteGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "Fractio-Android")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            if (code != 200) throw Erreur("HTTP $code")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun requetePost(url: String, corpsJson: String, cleApi: String = ""): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "Fractio-Android")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            if (cleApi.isNotBlank()) setRequestProperty("Authorization", cleApi)
        }
        return try {
            conn.outputStream.use { it.write(corpsJson.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code != 200) throw Erreur("HTTP $code")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
