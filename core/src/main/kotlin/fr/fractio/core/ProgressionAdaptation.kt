package fr.fractio.core

import kotlin.math.roundToInt

/** Adaptation des séances au coefficient de charge et décodage de leur identifiant d'origine. */
internal object AdaptationSeance {

    fun adapter(seance: Seance, coefficient: Double): Seance {
        if (coefficient in 0.96..1.04) return seance
        val tag = (coefficient * 100).roundToInt()
        val corpsAdapte = seance.corps.mapIndexed { idx, el ->
            when (el) {
                is Bloc -> {
                    var reps = (el.repetitions * coefficient).roundToInt().coerceIn(REPETITIONS_MIN, REPETITIONS_MAX)
                    if (coefficient > 1.05 && reps == el.repetitions && el.repetitions < REPETITIONS_MAX) reps++
                    if (coefficient < 0.95 && reps == el.repetitions && el.repetitions > REPETITIONS_MIN) reps--
                    el.copy(
                        id = "adapt-${seance.id}-$tag-b$idx",
                        repetitions = reps,
                        etapes = el.etapes.mapIndexed { j, e -> e.copy(id = "adapt-${seance.id}-$tag-b$idx-e$j") },
                    )
                }
                is Etape -> {
                    // On ne touche pas aux courtes récupérations de marche entre deux efforts
                    val estCourteRecup = el.allure == Allure.MARCHE && el.dureeSecondes <= 180 && seance.corps.size > 1
                    val nouvelleDuree = if (estCourteRecup) {
                        el.dureeSecondes
                    } else {
                        arrondirPropre((el.dureeSecondes * coefficient).roundToInt())
                            .coerceIn(DUREE_ETAPE_MIN, DUREE_ETAPE_MAX)
                    }
                    el.copy(id = "adapt-${seance.id}-$tag-e$idx", dureeSecondes = nouvelleDuree)
                }
            }
        }
        return seance.copy(
            id = "adapt-${seance.id}-$tag",
            echauffement = seance.echauffement.mapIndexed { i, el -> renommerIdElement(el, "adapt-${seance.id}-$tag-ech$i") },
            corps = corpsAdapte,
            retourAuCalme = seance.retourAuCalme.mapIndexed { i, el -> renommerIdElement(el, "adapt-${seance.id}-$tag-ret$i") },
        )
    }

    fun idSeanceOriginale(seanceId: String): String {
        if (!seanceId.startsWith("adapt-")) return seanceId
        val sansPrefixe = seanceId.removePrefix("adapt-")
        val dernierTiret = sansPrefixe.lastIndexOf('-')
        if (dernierTiret <= 0) return seanceId
        val suffixe = sansPrefixe.substring(dernierTiret + 1)
        return if (suffixe.isNotEmpty() && suffixe.all { it.isDigit() }) {
            sansPrefixe.substring(0, dernierTiret)
        } else {
            seanceId
        }
    }

    private fun arrondirPropre(secondes: Int): Int {
        val pas = if (secondes >= 300) 60 else 30
        return ((secondes + pas / 2) / pas) * pas
    }

    private fun renommerIdElement(el: Element, prefixe: String): Element = when (el) {
        is Etape -> el.copy(id = prefixe)
        is Bloc -> el.copy(id = prefixe, etapes = el.etapes.mapIndexed { j, e -> e.copy(id = "$prefixe-$j") })
    }
}
