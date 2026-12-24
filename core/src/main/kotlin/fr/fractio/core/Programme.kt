package fr.fractio.core

/** Durée du compte à rebours entre l'appui sur Démarrer et la première étape. */
const val COMPTE_A_REBOURS_SECONDES = 10

/** Une étape de plus de 2 minutes a une annonce de mi-étape. */
const val SEUIL_MI_ETAPE_SECONDES = 120

/** Ce que le lecteur doit faire entendre à un instant donné de la sortie. */
sealed interface Signal {
    /** Instant du signal, en millisecondes depuis l'appui sur Démarrer. */
    val instantMs: Long

    /** « Départ dans 10 secondes ». */
    data class Depart(override val instantMs: Long) : Signal

    /** Un des trois bips des trois dernières secondes (avant le départ ou d'une étape). */
    data class Bip(override val instantMs: Long) : Signal

    /** Nom de la partie (si 1re étape), son de l'allure, puis annonce. */
    data class DebutEtape(override val instantMs: Long, val etape: EtapePlanifiee) : Signal

    data class MiEtape(override val instantMs: Long, val etape: EtapePlanifiee, val restantSecondes: Int) : Signal

    data class Fin(override val instantMs: Long, val dureeSecondes: Int) : Signal
}

/** Tout ce qu'il faut pour dérouler une sortie : les étapes et les signaux, dans l'ordre. */
class Programme(val etapes: List<EtapePlanifiee>) {

    val dureeSeanceSecondes: Int = etapes.lastOrNull()?.finSecondes ?: 0

    /** Fin de la dernière étape, depuis l'appui sur Démarrer. */
    val finMs: Long = (COMPTE_A_REBOURS_SECONDES + dureeSeanceSecondes) * 1000L

    val signaux: List<Signal> = construireSignaux()

    private fun debutMs(e: EtapePlanifiee) = (COMPTE_A_REBOURS_SECONDES + e.debutSecondes) * 1000L

    private fun construireSignaux(): List<Signal> {
        val liste = mutableListOf<Signal>()
        liste += Signal.Depart(0)
        fun decompte(finMs: Long) {
            for (k in 3 downTo 1) liste += Signal.Bip(finMs - k * 1000L)
        }
        decompte(COMPTE_A_REBOURS_SECONDES * 1000L)
        for (e in etapes) {
            val debut = debutMs(e)
            liste += Signal.DebutEtape(debut, e)
            if (e.dureeSecondes > SEUIL_MI_ETAPE_SECONDES) {
                val moitie = e.dureeSecondes / 2
                liste += Signal.MiEtape(debut + moitie * 1000L, e, e.dureeSecondes - moitie)
            }
            decompte(debut + e.dureeSecondes * 1000L)
        }
        liste += Signal.Fin(finMs, dureeSeanceSecondes)
        // Tri stable : à instant égal, l'ordre de construction est gardé.
        return liste.sortedBy { it.instantMs }
    }

    /** Où en est la sortie [ecouleMs] millisecondes après l'appui sur Démarrer. */
    fun etatA(ecouleMs: Long): Etat {
        val departMs = COMPTE_A_REBOURS_SECONDES * 1000L
        if (ecouleMs < departMs) {
            return Etat.CompteARebours(restantMs = departMs - ecouleMs, totalRestantMs = finMs - ecouleMs)
        }
        if (ecouleMs >= finMs || etapes.isEmpty()) return Etat.Terminee(dureeSeanceSecondes)
        val dansSeanceMs = ecouleMs - departMs
        val etape = trouverEtape(dansSeanceMs)
        return Etat.EnCours(
            etape = etape,
            restantEtapeMs = etape.finSecondes * 1000L - dansSeanceMs,
            totalRestantMs = finMs - ecouleMs,
            ecouleSeanceMs = dansSeanceMs,
        )
    }

    private fun trouverEtape(dansSeanceMs: Long): EtapePlanifiee {
        var bas = 0
        var haut = etapes.lastIndex
        while (bas < haut) {
            val milieu = (bas + haut + 1) / 2
            if (etapes[milieu].debutSecondes * 1000L <= dansSeanceMs) bas = milieu else haut = milieu - 1
        }
        return etapes[bas]
    }

    /** Indice du premier signal à jouer à partir de [ecouleMs] (pour reprendre en cours de route). */
    fun premierSignalApres(ecouleMs: Long): Int {
        val i = signaux.indexOfFirst { it.instantMs > ecouleMs }
        return if (i < 0) signaux.size else i
    }

    sealed interface Etat {
        data class CompteARebours(val restantMs: Long, val totalRestantMs: Long) : Etat
        data class EnCours(
            val etape: EtapePlanifiee,
            val restantEtapeMs: Long,
            val totalRestantMs: Long,
            val ecouleSeanceMs: Long,
        ) : Etat
        data class Terminee(val dureeSecondes: Int) : Etat
    }
}

/** Les phrases dites pendant la sortie. */
object Annonces {
    fun depart() = "Départ dans $COMPTE_A_REBOURS_SECONDES secondes"

    fun partie(type: TypePartie) = type.annonce

    /** « Vite, 1 minute, 3 sur 6 » ; la position seulement si l'étape est dans un bloc. */
    fun etape(e: EtapePlanifiee): String = buildString {
        append(e.allure.libelle)
        append(", ")
        append(Duree.parlee(e.dureeSecondes))
        e.position?.let { append(", ${it.numero} sur ${it.total}") }
    }

    /** « Mi-étape, 5 minutes restantes ». */
    fun miEtape(restantSecondes: Int) = "Mi-étape, ${restantes(restantSecondes)}"

    fun fin(dureeSecondes: Int) = "Séance terminée, ${Duree.parlee(dureeSecondes)}"

    /** Annonce de recalage après un appel : où l'on en est maintenant. */
    fun recalage(etat: Programme.Etat): String? = when (etat) {
        is Programme.Etat.CompteARebours ->
            "Départ dans ${Duree.parlee(((etat.restantMs + 999) / 1000).toInt())}"
        is Programme.Etat.EnCours -> buildString {
            append(etat.etape.allure.libelle)
            append(", ")
            append(restantes(((etat.restantEtapeMs + 999) / 1000).toInt()))
            etat.etape.position?.let { append(", ${it.numero} sur ${it.total}") }
        }
        is Programme.Etat.Terminee -> null
    }

    private fun restantes(secondes: Int): String {
        val texte = Duree.parlee(secondes)
        return if (secondes == 1 || secondes == 60 || secondes == 3600) "$texte restante" else "$texte restantes"
    }
}
