package fr.fractio.gps

import android.util.Log
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Calcule des boucles piétonnes gratuites sur OpenStreetMap :
 * 1. OpenRouteService (`round_trip` natif, gratuit avec clé) si une clé est renseignée.
 * 2. Valhalla OpenStreetMap public (`pedestrian`, zéro clé, privilégie chemins et rues calmes).
 * 3. Repli automatique sur OSRM piéton OpenStreetMap (zéro clé).
 */
object RouteurBoucle {

    private const val TAG = "FractioRouteur"

    class Erreur(message: String, cause: Throwable? = null) : Exception(message, cause)

    /** Génère une boucle partant et revenant à [depart] pour environ [distanceCibleMetres]. */
    suspend fun genererBoucle(
        depart: PointGps,
        distanceCibleMetres: Double,
        indexCap: Int = 0,
        cleOrs: String = "",
        capDegres: Double? = null,
        sensHoraire: Boolean? = null,
    ): ParcoursBoucle = withContext(Dispatchers.IO) {
        val cible = distanceCibleMetres.coerceIn(
            GenerateurWaypoints.DISTANCE_BOUCLE_MIN_METRES,
            GenerateurWaypoints.DISTANCE_BOUCLE_MAX_METRES,
        )
        val cap = capDegres ?: GenerateurWaypoints.capPourIndex(indexCap)
        val horaire = sensHoraire ?: ((indexCap / 8) % 2 == 0)
        val pilotageExplicite = capDegres != null || sensHoraire != null

        // 1. OpenRouteService si clé fournie (waypoints dirigés si cap/sens imposés, sinon round_trip natif)
        if (cleOrs.isNotBlank()) {
            ensureActive()
            try {
                return@withContext if (pilotageExplicite) {
                    boucleAjustee(depart, cible, cap, horaire) { waypoints ->
                        itineraireOrs(waypoints, cleOrs)
                    }
                } else {
                    boucleOrs(depart, cible, seed = indexCap + 1, cle = cleOrs)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                journaliserRepli("Génération de boucle", "OpenRouteService", "Valhalla", e)
            }
        }

        // 2. Valhalla piéton (zéro clé) avec ajustement du facteur de détour si écart > 12 %
        ensureActive()
        try {
            return@withContext boucleAjustee(depart, cible, cap, horaire) { waypoints ->
                itineraireValhalla(waypoints)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            journaliserRepli("Génération de boucle", "Valhalla", "OSRM", e)
        }

        // 3. OSRM piéton (zéro clé)
        ensureActive()
        try {
            return@withContext boucleAjustee(depart, cible, cap, horaire) { waypoints ->
                itineraireOsrm(waypoints)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Erreur) {
            journaliserRepli("Génération de boucle", "OSRM", null, e)
            val detail = e.message.orEmpty().takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
            throw Erreur("Impossible de calculer la boucle (vérifie ta connexion internet).$detail", e)
        } catch (e: Exception) {
            journaliserRepli("Génération de boucle", "OSRM", null, e)
            throw Erreur("Impossible de calculer la boucle (vérifie ta connexion internet).", e)
        }
    }

    /** Recalcule un retour de [position] vers [domicile] calibré sur [distanceRestanteCibleMetres]. */
    suspend fun recalculerRetour(
        position: PointGps,
        domicile: PointGps,
        distanceRestanteCibleMetres: Double,
        capActuelDegres: Double,
        cleOrs: String = "",
    ): ParcoursBoucle = withContext(Dispatchers.IO) {
        val waypoints = GenerateurWaypoints.retourAjuste(
            position = position,
            domicile = domicile,
            distanceRestanteCibleMetres = distanceRestanteCibleMetres,
            capActuelDegres = capActuelDegres,
        )
        if (cleOrs.isNotBlank()) {
            ensureActive()
            try {
                return@withContext itineraireOrs(waypoints, cleOrs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                journaliserRepli("Recalcul du retour", "OpenRouteService", "Valhalla", e)
            }
        }
        ensureActive()
        try {
            return@withContext itineraireValhalla(waypoints)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            journaliserRepli("Recalcul du retour", "Valhalla", "OSRM", e)
        }
        ensureActive()
        try {
            return@withContext itineraireOsrm(waypoints)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Erreur) {
            journaliserRepli("Recalcul du retour", "OSRM", null, e)
            val detail = e.message.orEmpty().takeIf { it.isNotBlank() }?.let { " : $it" } ?: "."
            throw Erreur("Recalcul impossible hors réseau$detail", e)
        } catch (e: Exception) {
            journaliserRepli("Recalcul du retour", "OSRM", null, e)
            throw Erreur("Recalcul impossible hors réseau.", e)
        }
    }

    private fun journaliserRepli(operation: String, fournisseur: String, repli: String?, erreur: Exception) {
        val detail = if (erreur is Erreur) erreur.message.orEmpty() else erreur::class.simpleName.orEmpty()
        val suite = if (repli != null) ", repli vers $repli" else ""
        Log.w(TAG, "$operation : échec $fournisseur ($detail)$suite")
    }

    internal fun parserValhalla(corps: String, departDefaut: PointGps): ParcoursBoucle =
        parserReponseValhalla(corps, departDefaut)

    internal fun parserOsrm(corps: String, departDefaut: PointGps): ParcoursBoucle =
        parserReponseOsrm(corps, departDefaut)

    internal fun parserOrs(corps: String): ParcoursBoucle =
        parserReponseOrs(corps)

    private suspend fun boucleAjustee(
        depart: PointGps,
        cibleMetres: Double,
        capDegres: Double,
        sensHoraire: Boolean,
        calculer: (List<PointGps>) -> ParcoursBoucle,
    ): ParcoursBoucle {
        var facteur = 1.32
        var meilleur = calculer(GenerateurWaypoints.boucle(depart, cibleMetres, capDegres, facteur, sensHoraire))
        val ratio = meilleur.distanceTotaleMetres / cibleMetres
        if (ratio !in 0.88..1.12) {
            currentCoroutineContext().ensureActive()
            facteur = (facteur * ratio).coerceIn(1.05, 2.2)
            val essai2 = calculer(GenerateurWaypoints.boucle(depart, cibleMetres, capDegres, facteur, sensHoraire))
            if (abs(essai2.distanceTotaleMetres - cibleMetres) < abs(meilleur.distanceTotaleMetres - cibleMetres)) {
                meilleur = essai2
            }
        }
        return meilleur
    }
}
