package fr.fractio.gps

import android.util.Log
import fr.fractio.core.EvaluationBoucle
import fr.fractio.core.FiltreDeplacementGps
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.QualiteParcours
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Calcule des itinéraires et boucles piétons gratuits sur OpenStreetMap :
 * 1. OpenRouteService (`round_trip` natif ou itinéraire dirigé, gratuit avec clé) si une clé est renseignée.
 * 2. Valhalla OpenStreetMap public (`pedestrian`, zéro clé, privilégie chemins et rues calmes).
 * 3. Repli automatique sur OSRM piéton OpenStreetMap (zéro clé).
 */
object RouteurBoucle {

    /** Nombre maximal de points posés manuellement dans un itinéraire ou une boucle. */
    const val MAX_POINTS_ROUTAGE = 25

    private const val TAG = "FractioRouteur"
    private const val FACTEUR_DETOUR_BOUCLE_DEFAUT = 1.32
    private const val FACTEUR_DETOUR_TRAJET_DEFAUT = 1.28
    private const val SEUIL_POINTS_CONFONDUS_METRES = 50.0
    private const val MAX_ESSAIS_QUALITE = 3

    class Erreur(message: String, cause: Throwable? = null) : Exception(message, cause)

    /**
     * Génère une boucle partant et revenant à [depart] pour environ [distanceCibleMetres].
     *
     * - Si [pointsPassage] est non vide, la boucle passe obligatoirement par tous ces points dans
     *   l'ordre (rayon de routage serré ~25 m) puis revient au départ avec détour éventuel.
     * - [tracesDejaVues] sert à sélectionner la meilleure boucle non répétitive et sans allers-retours
     *   via [QualiteParcours.scoreBoucle] sur plusieurs essais.
     */
    suspend fun genererBoucle(
        depart: PointGps,
        distanceCibleMetres: Double,
        indexCap: Int = 0,
        cleOrs: String = "",
        capDegres: Double? = null,
        sensHoraire: Boolean? = null,
        pointsPassage: List<PointGps> = emptyList(),
        tracesDejaVues: List<List<PointGps>> = emptyList(),
    ): ParcoursBoucle = withContext(Dispatchers.IO) {
        genererBoucleAvecFournisseurs(
            depart = depart,
            distanceCibleMetres = distanceCibleMetres,
            indexCap = indexCap,
            cleOrs = cleOrs,
            capDegres = capDegres,
            sensHoraire = sensHoraire,
            pointsPassage = pointsPassage,
            tracesDejaVues = tracesDejaVues,
        )
    }

    internal suspend fun genererBoucleAvecFournisseurs(
        depart: PointGps,
        distanceCibleMetres: Double,
        indexCap: Int = 0,
        cleOrs: String = "",
        capDegres: Double? = null,
        sensHoraire: Boolean? = null,
        pointsPassage: List<PointGps> = emptyList(),
        tracesDejaVues: List<List<PointGps>> = emptyList(),
        calculerOrsRoundTrip: suspend (PointGps, Double, Int, String) -> ParcoursBoucle = ::boucleOrs,
        calculerOrs: suspend (List<WaypointRoutage>, String) -> ParcoursBoucle = ::itineraireOrs,
        calculerValhalla: suspend (List<WaypointRoutage>) -> ParcoursBoucle = ::itineraireValhalla,
        calculerOsrm: suspend (List<WaypointRoutage>) -> ParcoursBoucle = ::itineraireOsrm,
    ): ParcoursBoucle {
        if (!FiltreDeplacementGps.estPointValide(depart)) {
            throw Erreur("Coordonnées de départ invalides.")
        }
        if (pointsPassage.size >= MAX_POINTS_ROUTAGE) {
            throw Erreur("Maximum ${MAX_POINTS_ROUTAGE - 1} points de passage autorisés pour une boucle.")
        }
        if (pointsPassage.any { !FiltreDeplacementGps.estPointValide(it) }) {
            throw Erreur("Coordonnées d'un point de passage invalides.")
        }

        val cible = distanceCibleMetres.coerceIn(
            GenerateurWaypoints.DISTANCE_BOUCLE_MIN_METRES,
            GenerateurWaypoints.DISTANCE_BOUCLE_MAX_METRES,
        )
        val pilotageExplicite = capDegres != null || sensHoraire != null || pointsPassage.isNotEmpty()

        // 1. OpenRouteService si clé fournie (waypoints dirigés si cap/sens/points imposés, sinon round_trip natif)
        if (cleOrs.isNotBlank()) {
            currentCoroutineContext().ensureActive()
            try {
                return if (pilotageExplicite) {
                    boucleSelectionnee(depart, cible, indexCap, capDegres, sensHoraire, pointsPassage, tracesDejaVues) { wps ->
                        calculerOrs(wps, cleOrs)
                    }
                } else {
                    boucleOrsSelectionnee(cible, indexCap, tracesDejaVues) { seed ->
                        calculerOrsRoundTrip(depart, cible, seed, cleOrs)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                journaliserRepli("Génération de boucle", "OpenRouteService", "Valhalla", e)
            }
        }

        // 2. Valhalla piéton (zéro clé) avec sélection multi-essais qualité et calibration de distance
        currentCoroutineContext().ensureActive()
        try {
            return boucleSelectionnee(depart, cible, indexCap, capDegres, sensHoraire, pointsPassage, tracesDejaVues) { wps ->
                calculerValhalla(wps)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            journaliserRepli("Génération de boucle", "Valhalla", "OSRM", e)
        }

        // 3. OSRM piéton (zéro clé)
        currentCoroutineContext().ensureActive()
        try {
            return boucleSelectionnee(depart, cible, indexCap, capDegres, sensHoraire, pointsPassage, tracesDejaVues) { wps ->
                calculerOsrm(wps)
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

    /**
     * Calcule un itinéraire piéton passant par tous les [points] dans l'ordre (jusqu'à [MAX_POINTS_ROUTAGE]),
     * ouvert ou fermé en boucle ([fermerEnBoucle]), direct ou rallongé de [rallongeMetres] mètres.
     *
     * Les points posés par l'utilisateur utilisent un rayon serré (~25 m) pour suivre fidèlement
     * les rues/chemins cliqués, tandis que les éventuels points de détour automatiques conservent
     * un rayon large (120 m). Chaîne de repli : ORS → Valhalla → OSRM.
     */
    suspend fun calculerItinerairePoints(
        points: List<PointGps>,
        fermerEnBoucle: Boolean = false,
        rallongeMetres: Int = 0,
        variante: Int = 0,
        cleOrs: String = "",
        distanceDirecteMetres: Int? = null,
    ): ParcoursBoucle = withContext(Dispatchers.IO) {
        calculerItinerairePointsAvecFournisseurs(
            points = points,
            fermerEnBoucle = fermerEnBoucle,
            rallongeMetres = rallongeMetres,
            variante = variante,
            cleOrs = cleOrs,
            distanceDirecteMetres = distanceDirecteMetres,
            calculerOrs = ::itineraireOrs,
            calculerValhalla = ::itineraireValhalla,
            calculerOsrm = ::itineraireOsrm,
        )
    }

    internal suspend fun calculerItinerairePointsAvecFournisseurs(
        points: List<PointGps>,
        fermerEnBoucle: Boolean = false,
        rallongeMetres: Int = 0,
        variante: Int = 0,
        cleOrs: String = "",
        distanceDirecteMetres: Int? = null,
        calculerOrs: suspend (List<WaypointRoutage>, String) -> ParcoursBoucle = ::itineraireOrs,
        calculerValhalla: suspend (List<WaypointRoutage>) -> ParcoursBoucle = ::itineraireValhalla,
        calculerOsrm: suspend (List<WaypointRoutage>) -> ParcoursBoucle = ::itineraireOsrm,
    ): ParcoursBoucle {
        if (points.size < 2) {
            throw Erreur("Au moins 2 points sont nécessaires pour calculer un itinéraire.")
        }
        if (points.size > MAX_POINTS_ROUTAGE) {
            throw Erreur("Maximum $MAX_POINTS_ROUTAGE points autorisés pour un itinéraire.")
        }
        if (points.any { !FiltreDeplacementGps.estPointValide(it) }) {
            throw Erreur("Coordonnées d'itinéraire invalides.")
        }
        val rallonge = rallongeMetres.coerceAtLeast(0)

        return executerAvecRepli(
            operation = "Calcul d'itinéraire",
            cleOrs = cleOrs,
            messageErreur = "Impossible de calculer le trajet (vérifie ta connexion internet).",
            executerOrs = {
                itineraireMultiPointsAjuste(points, fermerEnBoucle, rallonge, variante, distanceDirecteMetres) { wps ->
                    calculerOrs(wps, cleOrs)
                }
            },
            executerValhalla = {
                itineraireMultiPointsAjuste(points, fermerEnBoucle, rallonge, variante, distanceDirecteMetres) { wps ->
                    calculerValhalla(wps)
                }
            },
            executerOsrm = {
                itineraireMultiPointsAjuste(points, fermerEnBoucle, rallonge, variante, distanceDirecteMetres) { wps ->
                    calculerOsrm(wps)
                }
            },
        )
    }

    /**
     * Calcule un itinéraire piéton de [depart] vers [arrivee], direct ([rallongeMetres] <= 0)
     * ou rallongé de [rallongeMetres] mètres avec variante de détour ([variante]).
     *
     * Si [distanceDirecteMetres] est connu (issu d'un premier calcul direct), il sert à calibrer
     * la distance cible et le facteur de détour initial afin de converger plus vite.
     */
    suspend fun calculerTrajet(
        depart: PointGps,
        arrivee: PointGps,
        rallongeMetres: Int = 0,
        variante: Int = 0,
        cleOrs: String = "",
        distanceDirecteMetres: Int? = null,
    ): ParcoursBoucle = calculerItinerairePoints(
        points = listOf(depart, arrivee),
        fermerEnBoucle = false,
        rallongeMetres = rallongeMetres,
        variante = variante,
        cleOrs = cleOrs,
        distanceDirecteMetres = distanceDirecteMetres,
    )

    internal suspend fun calculerTrajetAvecFournisseurs(
        depart: PointGps,
        arrivee: PointGps,
        rallongeMetres: Int = 0,
        variante: Int = 0,
        cleOrs: String = "",
        distanceDirecteMetres: Int? = null,
        calculerOrs: suspend (List<PointGps>, String) -> ParcoursBoucle,
        calculerValhalla: suspend (List<PointGps>) -> ParcoursBoucle,
        calculerOsrm: suspend (List<PointGps>) -> ParcoursBoucle,
    ): ParcoursBoucle {
        if (!FiltreDeplacementGps.estPointValide(depart) || !FiltreDeplacementGps.estPointValide(arrivee)) {
            throw Erreur("Coordonnées de départ ou d'arrivée invalides.")
        }
        return calculerItinerairePointsAvecFournisseurs(
            points = listOf(depart, arrivee),
            fermerEnBoucle = false,
            rallongeMetres = rallongeMetres,
            variante = variante,
            cleOrs = cleOrs,
            distanceDirecteMetres = distanceDirecteMetres,
            calculerOrs = { wps, cle -> calculerOrs(wps.map { it.point }, cle) },
            calculerValhalla = { wps -> calculerValhalla(wps.map { it.point }) },
            calculerOsrm = { wps -> calculerOsrm(wps.map { it.point }) },
        )
    }

    /**
     * Recalcule un itinéraire de [position] vers [destination] (point de départ pour une boucle,
     * ou destination finale pour un trajet A→B) calibré sur [distanceRestanteCibleMetres].
     */
    suspend fun recalculerRetour(
        position: PointGps,
        destination: PointGps,
        distanceRestanteCibleMetres: Double,
        capActuelDegres: Double,
        cleOrs: String = "",
    ): ParcoursBoucle = withContext(Dispatchers.IO) {
        val waypoints = GenerateurWaypoints.retourAjuste(
            position = position,
            domicile = destination,
            distanceRestanteCibleMetres = distanceRestanteCibleMetres,
            capActuelDegres = capActuelDegres,
        ).map { WaypointRoutage(it, manuel = false) }

        executerAvecRepli(
            operation = "Recalcul du retour",
            cleOrs = cleOrs,
            messageErreur = "Recalcul impossible hors réseau.",
            separateurDetail = " : ",
            executerOrs = { itineraireOrs(waypoints, cleOrs) },
            executerValhalla = { itineraireValhalla(waypoints) },
            executerOsrm = { itineraireOsrm(waypoints) },
        )
    }

    /**
     * Recalcule un itinéraire depuis [position] pour rejoindre la suite de [parcoursActif] jusqu'à
     * [destination] en échantillonnant les points restants devant le coureur, au lieu de couper
     * en ligne droite vers la fin.
     */
    suspend fun recalculerSuiteParcours(
        position: PointGps,
        parcoursActif: ParcoursBoucle,
        destination: PointGps,
        avancementParcoursMetres: Double = 0.0,
        cleOrs: String = "",
    ): ParcoursBoucle = withContext(Dispatchers.IO) {
        recalculerSuiteParcoursAvecFournisseurs(
            position = position,
            parcoursActif = parcoursActif,
            destination = destination,
            avancementParcoursMetres = avancementParcoursMetres,
            cleOrs = cleOrs,
        )
    }

    internal suspend fun recalculerSuiteParcoursAvecFournisseurs(
        position: PointGps,
        parcoursActif: ParcoursBoucle,
        destination: PointGps,
        avancementParcoursMetres: Double = 0.0,
        cleOrs: String = "",
        calculerOrs: suspend (List<WaypointRoutage>, String) -> ParcoursBoucle = ::itineraireOrs,
        calculerValhalla: suspend (List<WaypointRoutage>) -> ParcoursBoucle = ::itineraireValhalla,
        calculerOsrm: suspend (List<WaypointRoutage>) -> ParcoursBoucle = ::itineraireOsrm,
    ): ParcoursBoucle {
        if (!FiltreDeplacementGps.estPointValide(position) || !FiltreDeplacementGps.estPointValide(destination)) {
            throw Erreur("Coordonnées de recalcul invalides.")
        }
        val waypoints = echantillonnerSuiteParcours(
            position = position,
            parcoursActif = parcoursActif,
            destination = destination,
            avancementMinMetres = avancementParcoursMetres,
        ).map { WaypointRoutage(it, manuel = true) }

        return executerAvecRepli(
            operation = "Recalcul suite du parcours",
            cleOrs = cleOrs,
            messageErreur = "Recalcul impossible hors réseau.",
            separateurDetail = " : ",
            executerOrs = { calculerOrs(waypoints, cleOrs) },
            executerValhalla = { calculerValhalla(waypoints) },
            executerOsrm = { calculerOsrm(waypoints) },
        )
    }

    private suspend fun executerAvecRepli(
        operation: String,
        cleOrs: String,
        messageErreur: String,
        separateurDetail: String = " ",
        executerOrs: suspend () -> ParcoursBoucle,
        executerValhalla: suspend () -> ParcoursBoucle,
        executerOsrm: suspend () -> ParcoursBoucle,
    ): ParcoursBoucle {
        if (cleOrs.isNotBlank()) {
            currentCoroutineContext().ensureActive()
            try {
                return executerOrs()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                journaliserRepli(operation, "OpenRouteService", "Valhalla", e)
            }
        }
        currentCoroutineContext().ensureActive()
        try {
            return executerValhalla()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            journaliserRepli(operation, "Valhalla", "OSRM", e)
        }
        currentCoroutineContext().ensureActive()
        try {
            return executerOsrm()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Erreur) {
            journaliserRepli(operation, "OSRM", null, e)
            val base = messageErreur.removeSuffix(".")
            val detail = e.message.orEmpty().takeIf { it.isNotBlank() }?.let { "$separateurDetail$it" } ?: "."
            throw Erreur("$base$detail", e)
        } catch (e: Exception) {
            journaliserRepli(operation, "OSRM", null, e)
            throw Erreur(messageErreur, e)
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

    private suspend fun boucleOrsSelectionnee(
        cibleMetres: Double,
        indexCap: Int,
        tracesDejaVues: List<List<PointGps>>,
        calculer: suspend (Int) -> ParcoursBoucle,
    ): ParcoursBoucle {
        var meilleur: ParcoursBoucle? = null
        var evalMeilleur: EvaluationBoucle? = null
        var derniereErreur: Exception? = null

        for (essai in 0 until MAX_ESSAIS_QUALITE) {
            currentCoroutineContext().ensureActive()
            try {
                val candidat = calculer(indexCap + 1 + essai)
                val eval = QualiteParcours.evaluerBoucle(
                    points = candidat.points,
                    distanceReelleMetres = candidat.distanceTotaleMetres.toDouble(),
                    distanceCibleMetres = cibleMetres,
                    tracesDejaVues = tracesDejaVues,
                )
                if (evalMeilleur == null || eval.score > evalMeilleur.score) {
                    meilleur = candidat
                    evalMeilleur = eval
                }
                if (estBoucleSatisfaisante(eval)) return candidat
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                derniereErreur = e
                if (meilleur == null && essai == 0) break
            }
        }
        return meilleur ?: throw (derniereErreur ?: Erreur("Impossible de calculer la boucle."))
    }

    private suspend fun boucleSelectionnee(
        depart: PointGps,
        cibleMetres: Double,
        indexCap: Int,
        capDegres: Double?,
        sensHoraire: Boolean?,
        pointsPassage: List<PointGps>,
        tracesDejaVues: List<List<PointGps>>,
        calculer: suspend (List<WaypointRoutage>) -> ParcoursBoucle,
    ): ParcoursBoucle {
        if (pointsPassage.isNotEmpty()) {
            return boucleAvecPointsSelectionnee(depart, pointsPassage, cibleMetres, indexCap, tracesDejaVues, calculer)
        }

        var meilleur: ParcoursBoucle? = null
        var evalMeilleur: EvaluationBoucle? = null
        var derniereErreur: Exception? = null

        for (essai in 0 until MAX_ESSAIS_QUALITE) {
            currentCoroutineContext().ensureActive()
            val idx = indexCap + essai
            val cap = if (capDegres == null) {
                GenerateurWaypoints.capPourIndex(idx)
            } else {
                val decalage = when (essai) {
                    0 -> 0.0
                    1 -> 18.0
                    else -> -18.0
                }
                (capDegres + decalage + 360.0) % 360.0
            }
            val horaire = sensHoraire ?: (((idx / GenerateurWaypoints.NOMBRE_ORIENTATIONS) % 2) == 0)
            val forme = GenerateurWaypoints.formePourIndex(idx)

            try {
                var facteur = FACTEUR_DETOUR_BOUCLE_DEFAUT
                val wps1 = GenerateurWaypoints.boucle(depart, cibleMetres, cap, facteur, horaire, forme)
                    .map { WaypointRoutage(it, manuel = false) }
                var candidat = calculer(wps1)
                var eval = QualiteParcours.evaluerBoucle(
                    points = candidat.points,
                    distanceReelleMetres = candidat.distanceTotaleMetres.toDouble(),
                    distanceCibleMetres = cibleMetres,
                    tracesDejaVues = tracesDejaVues,
                )

                // Si la géométrie est propre et nouvelle mais la distance dérive de > 12 %, on calibre le facteur.
                if (eval.ecartRelatifDistance > SEUIL_ECART_DISTANCE_ACCEPTABLE &&
                    eval.tauxAutoChevauchement <= SEUIL_AUTO_CHEVAUCHEMENT_ACCEPTABLE &&
                    eval.tauxRecouvrement <= SEUIL_RECOUVREMENT_ACCEPTABLE
                ) {
                    currentCoroutineContext().ensureActive()
                    val ratio = candidat.distanceTotaleMetres / cibleMetres
                    facteur = (facteur * ratio).coerceIn(1.05, 2.2)
                    val wps2 = GenerateurWaypoints.boucle(depart, cibleMetres, cap, facteur, horaire, forme)
                        .map { WaypointRoutage(it, manuel = false) }
                    val ajuste = calculer(wps2)
                    val evalAjuste = QualiteParcours.evaluerBoucle(
                        points = ajuste.points,
                        distanceReelleMetres = ajuste.distanceTotaleMetres.toDouble(),
                        distanceCibleMetres = cibleMetres,
                        tracesDejaVues = tracesDejaVues,
                    )
                    if (evalAjuste.score > eval.score) {
                        candidat = ajuste
                        eval = evalAjuste
                    }
                }

                if (evalMeilleur == null || eval.score > evalMeilleur.score) {
                    meilleur = candidat
                    evalMeilleur = eval
                }
                if (estBoucleSatisfaisante(eval)) return candidat
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                derniereErreur = e
                if (meilleur == null && essai == 0) break
            }
        }
        return meilleur ?: throw (derniereErreur ?: Erreur("Impossible de calculer la boucle."))
    }

    private suspend fun boucleAvecPointsSelectionnee(
        depart: PointGps,
        pointsPassage: List<PointGps>,
        cibleMetres: Double,
        varianteInitiale: Int,
        tracesDejaVues: List<List<PointGps>>,
        calculer: suspend (List<WaypointRoutage>) -> ParcoursBoucle,
    ): ParcoursBoucle {
        var facteur = FACTEUR_DETOUR_BOUCLE_DEFAUT
        val wps1 = construireWaypointsBoucleAvecPoints(depart, pointsPassage, cibleMetres, varianteInitiale, facteur)
        var meilleur = calculer(wps1)
        var evalMeilleur = QualiteParcours.evaluerBoucle(
            points = meilleur.points,
            distanceReelleMetres = meilleur.distanceTotaleMetres.toDouble(),
            distanceCibleMetres = cibleMetres,
            tracesDejaVues = tracesDejaVues,
        )

        val aDetour = wps1.size > pointsPassage.size + 2
        if (!aDetour) return meilleur

        if (evalMeilleur.ecartRelatifDistance > SEUIL_ECART_DISTANCE_ACCEPTABLE) {
            currentCoroutineContext().ensureActive()
            val ratio = meilleur.distanceTotaleMetres / cibleMetres
            facteur = (facteur * ratio).coerceIn(1.05, 2.2)
            try {
                val wps2 = construireWaypointsBoucleAvecPoints(depart, pointsPassage, cibleMetres, varianteInitiale, facteur)
                val essai2 = calculer(wps2)
                val eval2 = QualiteParcours.evaluerBoucle(
                    points = essai2.points,
                    distanceReelleMetres = essai2.distanceTotaleMetres.toDouble(),
                    distanceCibleMetres = cibleMetres,
                    tracesDejaVues = tracesDejaVues,
                )
                if (eval2.score > evalMeilleur.score) {
                    meilleur = essai2
                    evalMeilleur = eval2
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Calibration de boucle avec points ignorée (${e::class.simpleName})")
            }
        }

        if (!estBoucleSatisfaisante(evalMeilleur)) {
            currentCoroutineContext().ensureActive()
            try {
                val wpsAlt = construireWaypointsBoucleAvecPoints(depart, pointsPassage, cibleMetres, varianteInitiale + 1, facteur)
                val essaiAlt = calculer(wpsAlt)
                val evalAlt = QualiteParcours.evaluerBoucle(
                    points = essaiAlt.points,
                    distanceReelleMetres = essaiAlt.distanceTotaleMetres.toDouble(),
                    distanceCibleMetres = cibleMetres,
                    tracesDejaVues = tracesDejaVues,
                )
                if (evalAlt.score > evalMeilleur.score) {
                    meilleur = essaiAlt
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Variante alternative de boucle avec points ignorée (${e::class.simpleName})")
            }
        }
        return meilleur
    }

    private suspend fun itineraireMultiPointsAjuste(
        points: List<PointGps>,
        fermerEnBoucle: Boolean,
        rallongeMetres: Int,
        variante: Int,
        distanceDirecteMetres: Int?,
        calculer: suspend (List<WaypointRoutage>) -> ParcoursBoucle,
    ): ParcoursBoucle {
        if (rallongeMetres <= 0) {
            return calculer(
                construireWaypointsItineraire(
                    points = points,
                    fermerEnBoucle = fermerEnBoucle,
                    distanceCibleMetres = null,
                    variante = variante,
                    facteurDetour = FACTEUR_DETOUR_TRAJET_DEFAUT,
                ),
            )
        }

        val traceBase = if (fermerEnBoucle) points + points.first() else points
        val directeVolOiseau = GeometrieGps.longueurTraceMetres(traceBase)
        val distanceBase = when {
            distanceDirecteMetres != null && distanceDirecteMetres > 0 -> distanceDirecteMetres.toDouble()
            directeVolOiseau < SEUIL_POINTS_CONFONDUS_METRES -> 0.0
            else -> directeVolOiseau * FACTEUR_DETOUR_TRAJET_DEFAUT
        }
        val cibleMetres = (distanceBase + rallongeMetres).coerceIn(
            GenerateurWaypoints.DISTANCE_BOUCLE_MIN_METRES,
            GenerateurWaypoints.DISTANCE_BOUCLE_MAX_METRES,
        )
        var facteur = if (distanceDirecteMetres != null && distanceDirecteMetres > 0 && directeVolOiseau >= SEUIL_POINTS_CONFONDUS_METRES) {
            (distanceDirecteMetres / directeVolOiseau).coerceIn(1.05, 2.2)
        } else {
            FACTEUR_DETOUR_TRAJET_DEFAUT
        }

        val waypoints1 = construireWaypointsItineraire(points, fermerEnBoucle, cibleMetres, variante, facteur)
        var meilleur = calculer(waypoints1)
        val ratio = meilleur.distanceTotaleMetres / cibleMetres
        if (ratio !in 0.88..1.12) {
            currentCoroutineContext().ensureActive()
            facteur = (facteur * ratio).coerceIn(1.05, 2.2)
            val waypoints2 = construireWaypointsItineraire(points, fermerEnBoucle, cibleMetres, variante, facteur)
            val essai2 = calculer(waypoints2)
            if (abs(essai2.distanceTotaleMetres - cibleMetres) < abs(meilleur.distanceTotaleMetres - cibleMetres)) {
                meilleur = essai2
            }
        }
        return meilleur
    }
}
