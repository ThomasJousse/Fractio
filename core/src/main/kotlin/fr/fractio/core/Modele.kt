package fr.fractio.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

/** Intensité d'une étape, de la plus douce à la plus dure. */
@Serializable
enum class Allure(val libelle: String) {
    @SerialName("marche") MARCHE("Marche"),
    @SerialName("footing") FOOTING("Footing"),
    @SerialName("tempo") TEMPO("Tempo"),
    @SerialName("vite") VITE("Vite"),
    @SerialName("sprint") SPRINT("Sprint"),
}

/** Les trois parties obligatoires d'une séance, dans l'ordre. */
enum class TypePartie(val libelle: String, val annonce: String) {
    ECHAUFFEMENT("Échauffement", "Échauffement"),
    CORPS("Corps", "Corps de séance"),
    RETOUR_AU_CALME("Retour au calme", "Retour au calme"),
}

/** Ce qu'une partie contient : des étapes et des blocs, dans n'importe quel ordre. */
@Serializable
sealed interface Element {
    val id: String
}

/** Plus petite unité d'une séance : une durée fixe courue à une allure donnée. */
@Serializable
@SerialName("etape")
data class Etape(
    override val id: String = nouvelId(),
    val dureeSecondes: Int,
    val allure: Allure,
) : Element {
    init {
        require(dureeSecondes in DUREE_ETAPE_MIN..DUREE_ETAPE_MAX) {
            "Durée d'étape hors limites : $dureeSecondes s"
        }
    }
}

/** Groupe d'étapes répété. Un bloc ne contient que des étapes, jamais d'autre bloc. */
@Serializable
@SerialName("bloc")
data class Bloc(
    override val id: String = nouvelId(),
    val repetitions: Int,
    val etapes: List<Etape>,
) : Element {
    init {
        require(repetitions in REPETITIONS_MIN..REPETITIONS_MAX) {
            "Nombre de répétitions hors limites : $repetitions"
        }
    }

    val dureeSecondes: Int get() = repetitions * etapes.sumOf { it.dureeSecondes }
}

@Serializable
data class Seance(
    val id: String = nouvelId(),
    val nom: String,
    val echauffement: List<Element> = emptyList(),
    val corps: List<Element> = emptyList(),
    val retourAuCalme: List<Element> = emptyList(),
) {
    fun partie(type: TypePartie): List<Element> = when (type) {
        TypePartie.ECHAUFFEMENT -> echauffement
        TypePartie.CORPS -> corps
        TypePartie.RETOUR_AU_CALME -> retourAuCalme
    }

    fun avecPartie(type: TypePartie, elements: List<Element>): Seance = when (type) {
        TypePartie.ECHAUFFEMENT -> copy(echauffement = elements)
        TypePartie.CORPS -> copy(corps = elements)
        TypePartie.RETOUR_AU_CALME -> copy(retourAuCalme = elements)
    }

    /** Durée totale en secondes, toutes répétitions comprises. */
    val dureeTotaleSecondes: Int
        get() = TypePartie.entries.sumOf { type -> partie(type).sumOf { it.dureeSecondes() } }

    /** Nombre d'étapes jouées, toutes répétitions comprises. */
    val nombreEtapesJouees: Int
        get() = TypePartie.entries.sumOf { type ->
            partie(type).sumOf { el ->
                when (el) {
                    is Etape -> 1
                    is Bloc -> el.repetitions * el.etapes.size
                }
            }
        }

    /** Une séance se joue si elle contient au moins une étape. */
    val estJouable: Boolean get() = nombreEtapesJouees > 0

    /** Copie complète avec de nouveaux identifiants (pour « Dupliquer »). */
    fun dupliquer(nouveauNom: String): Seance {
        fun Etape.copie() = copy(id = nouvelId())
        fun List<Element>.copie(): List<Element> = map { el ->
            when (el) {
                is Etape -> el.copie()
                is Bloc -> el.copy(id = nouvelId(), etapes = el.etapes.map { it.copie() })
            }
        }
        return Seance(
            id = nouvelId(),
            nom = nouveauNom,
            echauffement = echauffement.copie(),
            corps = corps.copie(),
            retourAuCalme = retourAuCalme.copie(),
        )
    }
}

fun Element.dureeSecondes(): Int = when (this) {
    is Etape -> dureeSecondes
    is Bloc -> dureeSecondes
}

const val DUREE_ETAPE_MIN = 5
const val DUREE_ETAPE_MAX = 99 * 60
const val REPETITIONS_MIN = 2
const val REPETITIONS_MAX = 50

fun nouvelId(): String = UUID.randomUUID().toString()
