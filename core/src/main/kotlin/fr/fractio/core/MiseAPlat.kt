package fr.fractio.core

/** Position d'une étape dans son bloc : répétition [numero] sur [total]. */
data class Position(val numero: Int, val total: Int) {
    override fun toString() = "$numero / $total"
}

/**
 * Une étape de la séance mise à plat, prête à être jouée.
 *
 * @property index rang dans la liste chronologique, à partir de 0
 * @property debutSecondes heure de début prévue, comptée depuis le début de la première étape
 * @property premiereDeLaPartie vrai pour la première étape jouée de sa partie
 * @property position répétition en cours, seulement si l'étape vient d'un bloc
 */
data class EtapePlanifiee(
    val index: Int,
    val debutSecondes: Int,
    val dureeSecondes: Int,
    val allure: Allure,
    val partie: TypePartie,
    val premiereDeLaPartie: Boolean,
    val position: Position?,
) {
    val finSecondes: Int get() = debutSecondes + dureeSecondes
}

/**
 * Transforme la séance en liste chronologique d'étapes : chaque répétition de bloc
 * est déroulée en entier, la dernière comprise. Fonction pure.
 */
fun Seance.miseAPlat(): List<EtapePlanifiee> {
    val resultat = mutableListOf<EtapePlanifiee>()
    var debut = 0
    for (type in TypePartie.entries) {
        var premiere = true
        fun ajouter(etape: Etape, position: Position?) {
            resultat += EtapePlanifiee(
                index = resultat.size,
                debutSecondes = debut,
                dureeSecondes = etape.dureeSecondes,
                allure = etape.allure,
                partie = type,
                premiereDeLaPartie = premiere,
                position = position,
            )
            premiere = false
            debut += etape.dureeSecondes
        }
        for (element in partie(type)) {
            when (element) {
                is Etape -> ajouter(element, null)
                is Bloc -> for (rep in 1..element.repetitions) {
                    for (etape in element.etapes) ajouter(etape, Position(rep, element.repetitions))
                }
            }
        }
    }
    return resultat
}

/** « Corps · étape 7 sur 14 · Vite 3 / 6 » : décrit l'étape atteinte, pour le journal. */
fun EtapePlanifiee.description(nombreEtapes: Int): String = buildString {
    append(partie.libelle)
    append(" · étape ${index + 1} sur $nombreEtapes · ")
    append(allure.libelle)
    position?.let { append(" $it") }
}
