package fr.fractio.core

/** Règles et libellés du ressenti d'effort perçu (RPE 1 à 5) et de la note courte d'une sortie. */
object RessentiSortie {
    const val RPE_MIN = 1
    const val RPE_MAX = 5
    const val RPE_DIFFICILE_SEUIL = 4
    const val NOTE_MAX_CARACTERES = 160

    val echelle: List<Int> = (RPE_MIN..RPE_MAX).toList()

    fun libelle(rpe: Int): String = when (rpe) {
        1 -> "Très facile"
        2 -> "Facile"
        3 -> "Modéré"
        4 -> "Difficile"
        5 -> "Très dur"
        else -> "Non renseigné"
    }

    fun normaliserRpe(rpe: Int?): Int? = rpe?.takeIf { it in RPE_MIN..RPE_MAX }

    fun normaliserNote(note: String?): String? =
        note?.trim()?.replace(Regex("\\s+"), " ")?.take(NOTE_MAX_CARACTERES)?.ifBlank { null }

    fun estDifficile(rpe: Int?): Boolean {
        val valide = normaliserRpe(rpe) ?: return false
        return valide >= RPE_DIFFICILE_SEUIL
    }

    fun estTresDur(rpe: Int?): Boolean = normaliserRpe(rpe) == RPE_MAX
}
