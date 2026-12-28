package fr.fractio.gps

import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

internal fun itineraireValhalla(waypoints: List<PointGps>): ParcoursBoucle {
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
    return parserReponseValhalla(reponse, waypoints.first())
}

internal fun itineraireOsrm(waypoints: List<PointGps>): ParcoursBoucle {
    val coords = waypoints.joinToString(";") {
        String.format(Locale.US, "%.6f,%.6f", it.lon, it.lat)
    }
    val url = "https://routing.openstreetmap.de/routed-foot/route/v1/foot/$coords" +
        "?overview=full&geometries=polyline&steps=true&continue_straight=true"
    val reponse = requeteGet(url)
    return parserReponseOsrm(reponse, waypoints.first())
}

internal fun boucleOrs(depart: PointGps, distanceCibleMetres: Double, seed: Int, cle: String): ParcoursBoucle {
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
    return parserReponseOrs(reponse, depart)
}

internal fun itineraireOrs(waypoints: List<PointGps>, cle: String): ParcoursBoucle {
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
    return parserReponseOrs(reponse, waypoints.first())
}

private fun requeteGet(url: String): String {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 12_000
        readTimeout = 15_000
        setRequestProperty("User-Agent", "Fractio-Android")
        setRequestProperty("Accept", "application/json")
    }
    return try {
        val code = conn.responseCode
        if (code != 200) throw RouteurBoucle.Erreur("HTTP $code")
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
        if (code != 200) throw RouteurBoucle.Erreur("HTTP $code")
        conn.inputStream.bufferedReader().use { it.readText() }
    } finally {
        conn.disconnect()
    }
}
