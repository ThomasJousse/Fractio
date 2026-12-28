package fr.fractio.core

import java.text.Normalizer
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

/** Export d'une sortie GPS au format standard GPX 1.1 (sans dépendance Android). */
object ExportGpx {

    private val formatIsoUtc = DateTimeFormatter.ISO_INSTANT
    private val formatDateFichier = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US).withZone(ZoneOffset.UTC)

    /** Retourne les points GPS exportables d'une sortie (tracé réel détaillé en priorité, sinon parcours guidé). */
    fun pointsPourExport(sortie: Sortie): List<PointGps> {
        val traceAllures = sortie.stats?.traceAllures.orEmpty()
        if (traceAllures.size >= 2) return traceAllures.map { it.point }
        val trace = sortie.stats?.trace.orEmpty()
        if (trace.size >= 2) return trace
        val guide = sortie.stats?.parcoursGuide?.points.orEmpty()
        return if (guide.size >= 2) guide else emptyList()
    }

    /** Vrai si la sortie contient un tracé GPS exportable en GPX (au moins 2 points). */
    fun peutExporter(sortie: Sortie): Boolean = pointsPourExport(sortie).size >= 2

    /** Nom de fichier sûr pour le partage Android, ex. `fractio-2026-04-12-footing-doux.gpx`. */
    fun nomFichier(sortie: Sortie): String {
        val date = formatDateFichier.format(Instant.ofEpochMilli(sortie.debutEpochMs))
        val sansAccents = Normalizer.normalize(sortie.nomSeance, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        val slug = sansAccents
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(40)
            .ifEmpty { "sortie" }
        return "fractio-$date-$slug.gpx"
    }

    /**
     * Génère le contenu XML GPX 1.1 complet de la sortie.
     * Lève [IllegalArgumentException] si la sortie ne possède pas au moins 2 points GPS.
     */
    fun generer(sortie: Sortie): String {
        val points = pointsPourExport(sortie)
        require(points.size >= 2) { "Cette sortie ne contient pas de tracé GPS exportable." }

        val nomXml = echapperXml(sortie.nomSeance.ifBlank { "Sortie Fractio" })
        val debutInstant = Instant.ofEpochMilli(sortie.debutEpochMs)
        val debutIso = formatIsoUtc.format(debutInstant)
        val cumulees = GeometrieGps.distancesCumulees(points)
        val distanceTotale = cumulees.lastOrNull() ?: 0.0
        val dureeMs = sortie.dureeSecondes.coerceAtLeast(0) * 1000L

        val description = buildList {
            add(if (sortie.terminee) "Terminée" else "Arrêtée")
            add(Duree.chrono(sortie.dureeSecondes))
            sortie.distanceMetres?.let { add(GeometrieGps.formaterDistance(it)) }
        }.joinToString(" · ")

        return buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            appendLine("""<gpx version="1.1" creator="Fractio" xmlns="http://www.topografix.com/GPX/1/1">""")
            appendLine("  <metadata>")
            appendLine("    <name>$nomXml</name>")
            appendLine("    <time>$debutIso</time>")
            appendLine("  </metadata>")
            appendLine("  <trk>")
            appendLine("    <name>$nomXml</name>")
            appendLine("    <desc>${echapperXml(description)}</desc>")
            appendLine("    <type>running</type>")
            appendLine("    <trkseg>")
            for (i in points.indices) {
                val pt = points[i]
                val fraction = when {
                    points.size == 1 -> 0.0
                    distanceTotale > 1e-3 -> (cumulees[i] / distanceTotale).coerceIn(0.0, 1.0)
                    else -> i.toDouble() / points.lastIndex
                }
                val tempsPointMs = sortie.debutEpochMs + (dureeMs * fraction).roundToLong()
                val lat = String.format(Locale.US, "%.6f", pt.lat)
                val lon = String.format(Locale.US, "%.6f", pt.lon)
                val timeIso = formatIsoUtc.format(Instant.ofEpochMilli(tempsPointMs))
                appendLine("""      <trkpt lat="$lat" lon="$lon"><time>$timeIso</time></trkpt>""")
            }
            appendLine("    </trkseg>")
            appendLine("  </trk>")
            appendLine("</gpx>")
        }
    }

    private fun echapperXml(texte: String): String = buildString(texte.length) {
        for (c in texte) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(c)
            }
        }
    }
}
