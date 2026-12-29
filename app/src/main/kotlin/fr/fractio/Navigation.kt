package fr.fractio

import androidx.compose.runtime.saveable.listSaver

internal enum class Onglet(val titre: String) {
    SEANCES("Séances"),
    PROGRAMMES("Programmes"),
    JOURNAL("Journal"),
    REGLAGES("Réglages"),
}

internal sealed interface Destination {
    data class Onglets(val onglet: Onglet = Onglet.SEANCES) : Destination
    data class Editeur(val seanceId: String, val ouverture: Int, val ongletOrigine: Onglet = Onglet.SEANCES) : Destination
    data class DetailPlan(val planId: String) : Destination
    data class DepartBoucle(val seanceId: String, val ouverture: Int, val retour: Destination) : Destination
    data class TrajetGps(val ouverture: Int) : Destination
}

internal fun encoderDestination(destination: Destination): List<String> = when (destination) {
    is Destination.Onglets -> listOf("onglets", destination.onglet.name)
    is Destination.Editeur -> listOf("editeur", destination.seanceId, destination.ouverture.toString(), destination.ongletOrigine.name)
    is Destination.DetailPlan -> listOf("detail_plan", destination.planId)
    is Destination.DepartBoucle -> listOf("depart_boucle", destination.seanceId, destination.ouverture.toString()) + encoderDestination(destination.retour)
    is Destination.TrajetGps -> listOf("trajet_gps", destination.ouverture.toString())
}

internal fun decoderDestination(liste: List<String>): Destination = when (liste.firstOrNull()) {
    "onglets" -> Destination.Onglets(
        Onglet.entries.firstOrNull { it.name == liste.getOrNull(1) } ?: Onglet.SEANCES,
    )
    "editeur" -> {
        val id = liste.getOrNull(1) ?: return Destination.Onglets()
        val ouverture = liste.getOrNull(2)?.toIntOrNull() ?: 0
        val origine = Onglet.entries.firstOrNull { it.name == liste.getOrNull(3) } ?: Onglet.SEANCES
        Destination.Editeur(id, ouverture, origine)
    }
    "detail_plan" -> {
        val id = liste.getOrNull(1) ?: return Destination.Onglets()
        Destination.DetailPlan(id)
    }
    "depart_boucle" -> {
        val id = liste.getOrNull(1) ?: return Destination.Onglets()
        val ouverture = liste.getOrNull(2)?.toIntOrNull() ?: 0
        Destination.DepartBoucle(id, ouverture, decoderDestination(liste.drop(3)))
    }
    "trajet_gps" -> {
        val ouverture = liste.getOrNull(1)?.toIntOrNull() ?: 0
        Destination.TrajetGps(ouverture)
    }
    else -> Destination.Onglets()
}

internal val DestinationSaver = listSaver<Destination, String>(
    save = { encoderDestination(it) },
    restore = { decoderDestination(it) },
)
