package fr.fractio.core

/** Formats de durée, à l'écran et à l'oral. */
object Duree {

    /** « 1:05 », « 12:00 », « 1:02:30 » au-delà d'une heure. */
    fun chrono(secondes: Int): String {
        val s = secondes.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val r = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%d:%02d".format(m, r)
    }

    /** Arrondi à la seconde supérieure, pour un temps restant affiché. */
    fun chronoRestant(millis: Long): String = chrono(((millis.coerceAtLeast(0) + 999) / 1000).toInt())

    /** « 45 min », « 1 h 05 », « 30 s », « 2 min 30 ». */
    fun courte(secondes: Int): String {
        val s = secondes.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val r = s % 60
        return when {
            h > 0 -> "$h h %02d".format(m)
            m == 0 -> "$r s"
            r == 0 -> "$m min"
            else -> "$m min %02d".format(r)
        }
    }

    /**
     * Durée telle qu'on la dit : « 1 minute », « 5 minutes », « 45 secondes »,
     * « 1 minute 30 », « 1 heure 5 minutes ».
     */
    fun parlee(secondes: Int): String {
        val s = secondes.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val r = s % 60
        if (h > 0) {
            val heures = if (h == 1) "1 heure" else "$h heures"
            return when (m) {
                0 -> heures
                1 -> "$heures 1 minute"
                else -> "$heures $m minutes"
            }
        }
        return when {
            m == 0 -> if (r == 1) "1 seconde" else "$r secondes"
            r == 0 -> if (m == 1) "1 minute" else "$m minutes"
            else -> (if (m == 1) "1 minute" else "$m minutes") + " $r"
        }
    }

    /** Lit « m:ss », « m », ou « m ss » ; null si illisible. */
    fun lire(texte: String): Int? {
        val t = texte.trim()
        if (t.isEmpty()) return null
        val morceaux = t.split(':', ' ', '\'', '.').filter { it.isNotEmpty() }
        return when (morceaux.size) {
            1 -> morceaux[0].toIntOrNull()?.let { it * 60 }
            2 -> {
                val m = morceaux[0].toIntOrNull() ?: return null
                val s = morceaux[1].toIntOrNull() ?: return null
                if (s !in 0..59) null else m * 60 + s
            }
            else -> null
        }
    }
}
