package fr.fractio.core

import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Fabrique les sons de l'appli (fichiers WAV 16 bits mono) : un son par allure,
 * du plus grave (Marche) au plus aigu (Sprint), et le bip court du décompte.
 * Sons courts, riches en harmoniques, pour passer en conduction osseuse.
 */
object Sons {
    const val FREQUENCE_ECHANTILLONNAGE = 44_100

    /** Une note : fréquence (Hz), durée et silence qui suit (ms). */
    data class Note(val hz: Double, val dureeMs: Int, val silenceApresMs: Int = 0)

    fun notes(allure: Allure): List<Note> = when (allure) {
        Allure.MARCHE -> listOf(Note(392.0, 420))
        Allure.FOOTING -> List(2) { Note(523.25, 170, 80) }
        Allure.TEMPO -> List(3) { Note(659.25, 130, 60) }
        Allure.VITE -> List(3) { Note(880.0, 90, 45) }
        Allure.SPRINT -> List(5) { Note(1174.66, 60, 35) }
    }

    val notesBip = listOf(Note(1567.98, 90))

    fun wavAllure(allure: Allure): ByteArray = wav(notes(allure))

    fun wavBip(): ByteArray = wav(notesBip)

    fun dureeMs(notes: List<Note>): Int = notes.sumOf { it.dureeMs + it.silenceApresMs }

    /** Taille exacte en octets du fichier WAV produit par [wav]. */
    fun tailleWavOctets(notes: List<Note>): Long =
        44L + notes.sumOf { (it.dureeMs + it.silenceApresMs) * FREQUENCE_ECHANTILLONNAGE / 1000 }.toLong() * 2L

    fun wav(notes: List<Note>): ByteArray {
        val echantillons = ShortArray(notes.sumOf { (it.dureeMs + it.silenceApresMs) * FREQUENCE_ECHANTILLONNAGE / 1000 })
        var i = 0
        for (note in notes) {
            val n = note.dureeMs * FREQUENCE_ECHANTILLONNAGE / 1000
            val attaque = min(n / 4, FREQUENCE_ECHANTILLONNAGE * 5 / 1000)
            val relache = min(n / 2, FREQUENCE_ECHANTILLONNAGE * 30 / 1000)
            for (k in 0 until n) {
                val t = k.toDouble() / FREQUENCE_ECHANTILLONNAGE
                val enveloppe = when {
                    k < attaque -> k.toDouble() / attaque
                    k >= n - relache -> (n - k).toDouble() / relache
                    else -> 1.0
                }
                val w = 2 * PI * note.hz * t
                val v = (sin(w) + 0.35 * sin(2 * w) + 0.12 * sin(3 * w)) / 1.47
                echantillons[i++] = (v * enveloppe * 0.85 * Short.MAX_VALUE).toInt().toShort()
            }
            i += note.silenceApresMs * FREQUENCE_ECHANTILLONNAGE / 1000
        }
        return enveloppeWav(echantillons)
    }

    private fun enveloppeWav(echantillons: ShortArray): ByteArray {
        val donnees = echantillons.size * 2
        val sortie = ByteArrayOutputStream(44 + donnees)
        fun texte(s: String) = sortie.write(s.toByteArray(Charsets.US_ASCII))
        fun entier32(v: Int) = repeat(4) { sortie.write((v shr (8 * it)) and 0xFF) }
        fun entier16(v: Int) = repeat(2) { sortie.write((v shr (8 * it)) and 0xFF) }
        texte("RIFF"); entier32(36 + donnees); texte("WAVE")
        texte("fmt "); entier32(16); entier16(1); entier16(1)
        entier32(FREQUENCE_ECHANTILLONNAGE); entier32(FREQUENCE_ECHANTILLONNAGE * 2); entier16(2); entier16(16)
        texte("data"); entier32(donnees)
        for (e in echantillons) entier16(e.toInt())
        return sortie.toByteArray()
    }
}
