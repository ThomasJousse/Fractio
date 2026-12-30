package fr.fractio.core

import kotlin.math.abs
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class GenerateurWaypointsTest {

    private val paris = PointGps(48.8566, 2.3522)

    private fun ecartAngulaireMin(a: Double, b: Double): Double {
        val diff = abs(a - b) % 360.0
        return min(diff, 360.0 - diff)
    }

    @Test
    fun `seize orientations bien dispersees et au moins sept variantes par cap cardinal`() {
        assertEquals(16, GenerateurWaypoints.NOMBRE_ORIENTATIONS)
        val caps = (0 until 16).map { GenerateurWaypoints.capPourIndex(it) }
        assertEquals(16, caps.toSet().size, "16 orientations distinctes attendues : $caps")
        assertTrue(caps.all { it in 0.0..<360.0 })

        // Deux index consécutifs sautent franchement autour du compas (>= 90°)
        for (i in 0 until 16) {
            val ecart = ecartAngulaireMin(caps[i], caps[(i + 1) % 16])
            assertTrue(ecart >= 90.0, "Saut angulaire trop faible entre $i et ${i + 1} : $ecart°")
        }

        // Normalisation d'index négatifs et périodicité
        assertEquals(GenerateurWaypoints.capPourIndex(15), GenerateurWaypoints.capPourIndex(-1))
        assertEquals(GenerateurWaypoints.capPourIndex(0), GenerateurWaypoints.capPourIndex(16))

        // Au moins 7 variantes distinctes par cap cardinal, toutes dans le secteur ±45°
        assertTrue(GenerateurWaypoints.NOMBRE_VARIANTES_CAP >= 7)
        for (cardinal in CapCardinal.entries) {
            val variantes = (0 until GenerateurWaypoints.NOMBRE_VARIANTES_CAP).map { v ->
                GenerateurWaypoints.capPourChoix(cardinal, indexCap = 0, variante = v)
            }
            assertEquals(GenerateurWaypoints.NOMBRE_VARIANTES_CAP, variantes.toSet().size)
            for (angle in variantes) {
                assertTrue(
                    ecartAngulaireMin(angle, cardinal.degres) <= 45.0,
                    "Variante $angle° hors secteur pour $cardinal",
                )
            }
            assertEquals(
                GenerateurWaypoints.capPourChoix(cardinal, 0, GenerateurWaypoints.NOMBRE_VARIANTES_CAP - 1),
                GenerateurWaypoints.capPourChoix(cardinal, 0, -1),
            )
        }
    }

    @Test
    fun `cinq gabarits geometriques distincts calibres et reversibles`() {
        assertEquals(5, FormeBoucle.entries.size)
        assertEquals(FormeBoucle.entries.last(), GenerateurWaypoints.formePourIndex(-1))

        val distanceCible = 4000.0
        val parForme = FormeBoucle.entries.associateWith { forme ->
            GenerateurWaypoints.boucle(
                depart = paris,
                distanceCibleMetres = distanceCible,
                capDegres = 0.0,
                sensHoraire = true,
                forme = forme,
            )
        }

        // Nombre de sommets : 4 points (5 éléments) sauf pentagone à 5 points (6 éléments)
        assertEquals(5, parForme.getValue(FormeBoucle.CERCLE).size)
        assertEquals(5, parForme.getValue(FormeBoucle.ELLIPSE_ALLONGEE).size)
        assertEquals(5, parForme.getValue(FormeBoucle.ASYMETRIQUE_GAUCHE).size)
        assertEquals(5, parForme.getValue(FormeBoucle.ASYMETRIQUE_DROITE).size)
        assertEquals(6, parForme.getValue(FormeBoucle.PENTAGONE).size)

        // Toutes fermées, calibrées autour de 4000 / 1,32 * 0,90 ≈ 2727 m et propres
        for ((forme, pts) in parForme) {
            assertEquals(paris, pts.first())
            assertEquals(paris, pts.last())
            val longueur = GeometrieGps.longueurTraceMetres(pts)
            assertTrue(longueur in 2300.0..3300.0, "Longueur $forme hors plage : $longueur")
            assertTrue(QualiteParcours.tauxAutoChevauchement(pts) < 0.05)

            // Sens antihoraire inverse exactement les sommets intermédiaires
            val antihoraire = GenerateurWaypoints.boucle(
                depart = paris,
                distanceCibleMetres = distanceCible,
                capDegres = 0.0,
                sensHoraire = false,
                forme = forme,
            )
            assertEquals(pts.size, antihoraire.size)
            assertEquals(pts[1].lat, antihoraire[antihoraire.lastIndex - 1].lat, 1e-4)
            assertEquals(pts[1].lon, antihoraire[antihoraire.lastIndex - 1].lon, 1e-4)
        }

        // L'ellipse allongée va plus loin au Nord que le cercle
        val maxLatCercle = parForme.getValue(FormeBoucle.CERCLE).maxOf { it.lat }
        val maxLatEllipse = parForme.getValue(FormeBoucle.ELLIPSE_ALLONGEE).maxOf { it.lat }
        assertTrue(maxLatEllipse > maxLatCercle, "Ellipse doit être plus allongée dans l'axe")

        // Asymétrique gauche décale le barycentre à l'Ouest (lon < depart), droite à l'Est (lon > depart)
        val barycentreGaucheLon = parForme.getValue(FormeBoucle.ASYMETRIQUE_GAUCHE).drop(1).dropLast(1).map { it.lon }.average()
        val barycentreDroiteLon = parForme.getValue(FormeBoucle.ASYMETRIQUE_DROITE).drop(1).dropLast(1).map { it.lon }.average()
        assertTrue(barycentreGaucheLon < paris.lon, "Asymétrique gauche doit pencher à l'Ouest")
        assertTrue(barycentreDroiteLon > paris.lon, "Asymétrique droite doit pencher à l'Est")

        // Pentagone régulier : 5 côtés de longueur quasi identique
        val pentagone = parForme.getValue(FormeBoucle.PENTAGONE)
        val cotes = (0 until 5).map { i -> GeometrieGps.distanceMetres(pentagone[i], pentagone[i + 1]) }
        val moyenneCote = cotes.average()
        assertTrue(cotes.all { abs(it - moyenneCote) < 25.0 }, "Côtés pentagone inégaux : $cotes")
    }

    @Test
    fun `boucleAvecPoints passe par tous les points et calibre le retour si distance superieure`() {
        val p1 = GeometrieGps.deplacer(paris, 800.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 800.0, 90.0)
        val p3 = GeometrieGps.deplacer(p2, 600.0, 180.0)

        // Sans points de passage et sans distance : boucle triviale
        assertEquals(listOf(paris, paris), GenerateurWaypoints.boucleAvecPoints(paris, emptyList()))

        // Sans points de passage mais avec distance : génère une boucle automatique variée
        val auto = GenerateurWaypoints.boucleAvecPoints(paris, emptyList(), distanceCibleMetres = 3000.0, variante = 4)
        assertEquals(6, auto.size) // variante 4 -> PENTAGONE
        assertEquals(paris, auto.first())
        assertEquals(paris, auto.last())

        // Avec N points de passage sans distance cible : passe exactement par tous les points puis revient au départ
        val directe = GenerateurWaypoints.boucleAvecPoints(paris, listOf(p1, p2, p3))
        assertEquals(listOf(paris, p1, p2, p3, paris), directe)

        // Avec distance cible déjà couverte par la boucle directe : aucun détour inutile
        val directeCourte = GenerateurWaypoints.boucleAvecPoints(
            depart = paris,
            pointsPassage = listOf(p1, p2, p3),
            distanceCibleMetres = 2000.0,
        )
        assertEquals(listOf(paris, p1, p2, p3, paris), directeCourte)

        // Avec distance cible supérieure (6000 m → ~4545 m vol d'oiseau vs ~3025 m direct) :
        // conserve tous les points dans l'ordre et ajoute un détour calibré sur le retour p3 → paris
        val rallongee = GenerateurWaypoints.boucleAvecPoints(
            depart = paris,
            pointsPassage = listOf(p1, p2, p3),
            distanceCibleMetres = 6000.0,
            variante = 0,
            facteurDetour = 1.32,
        )
        assertTrue(rallongee.size > 5, "Un détour calibré doit être inséré sur le retour")
        assertEquals(listOf(paris, p1, p2, p3), rallongee.take(4))
        assertEquals(paris, rallongee.last())
        val cibleVolOiseau = 6000.0 / 1.32
        val longueur = GeometrieGps.longueurTraceMetres(rallongee)
        assertTrue(
            abs(longueur - cibleVolOiseau) < 60.0,
            "Longueur attendue ~$cibleVolOiseau m, obtenue $longueur m",
        )
        // La variante 0 part vers l'extérieur (au Sud de paris/p3) pour éviter de retraverser la boucle
        val detourRetour = rallongee.drop(4).dropLast(1)
        assertTrue(detourRetour.all { it.lat < p1.lat }, "Détour extérieur attendu au Sud de p1")

        // Variante 1 explore l'autre côté du retour
        val varianteAutre = GenerateurWaypoints.boucleAvecPoints(
            depart = paris,
            pointsPassage = listOf(p1, p2, p3),
            distanceCibleMetres = 6000.0,
            variante = 1,
            facteurDetour = 1.32,
        )
        assertEquals(listOf(paris, p1, p2, p3), varianteAutre.take(4))
        assertEquals(paris, varianteAutre.last())
        assertNotEquals(rallongee[4], varianteAutre[4])

        // Cas limite : 1 seul point de passage avec grande rallonge + variante négative
        val unPointRallonge = GenerateurWaypoints.boucleAvecPoints(
            depart = paris,
            pointsPassage = listOf(p1),
            distanceCibleMetres = 5000.0,
            variante = -3,
            facteurDetour = 1.25,
        )
        assertEquals(paris, unPointRallonge[0])
        assertEquals(p1, unPointRallonge[1])
        assertEquals(paris, unPointRallonge.last())
        assertTrue(abs(GeometrieGps.longueurTraceMetres(unPointRallonge) - 4000.0) < 80.0)

        // Cas limite : dernier point de passage confondu avec le départ + rallonge
        val confondu = GenerateurWaypoints.boucleAvecPoints(
            depart = paris,
            pointsPassage = listOf(p1, paris),
            distanceCibleMetres = 4000.0,
        )
        assertEquals(listOf(paris, p1, paris), confondu.take(3))
        assertEquals(paris, confondu.last())
        assertTrue(confondu.size > 4)
    }

    @Test
    fun `trajetMultiPoints conserve tous les points dans l ordre et rallonge uniquement le dernier troncon`() {
        val p1 = GeometrieGps.deplacer(paris, 700.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 900.0, 90.0)
        val p3 = GeometrieGps.deplacer(p2, 1000.0, 180.0)
        val points = listOf(paris, p1, p2, p3)

        // Cas limites : 0, 1 et 2 points
        assertEquals(emptyList(), GenerateurWaypoints.trajetMultiPoints(emptyList(), 3000.0))
        assertEquals(listOf(paris), GenerateurWaypoints.trajetMultiPoints(listOf(paris), 3000.0))
        assertEquals(
            GenerateurWaypoints.trajet(paris, p3, 4000.0, variante = 2),
            GenerateurWaypoints.trajetMultiPoints(listOf(paris, p3), 4000.0, variante = 2),
        )

        // Sans cible ou cible déjà couverte : exactement les points d'origine
        assertEquals(points, GenerateurWaypoints.trajetMultiPoints(points))
        assertEquals(points, GenerateurWaypoints.trajetMultiPoints(points, distanceCibleMetres = 2500.0))

        // Rallonge modérée (5000 m / 1.28 = 3906 m vol d'oiseau vs 2600 m direct → +1306 m sur p2 → p3)
        val rallonge0 = GenerateurWaypoints.trajetMultiPoints(
            points = points,
            distanceCibleMetres = 5000.0,
            variante = 0,
            facteurDetour = 1.28,
        )
        val rallonge1 = GenerateurWaypoints.trajetMultiPoints(
            points = points,
            distanceCibleMetres = 5000.0,
            variante = 1,
            facteurDetour = 1.28,
        )

        // Tous les points d'origine préservés dans l'ordre exact
        assertEquals(listOf(paris, p1, p2), rallonge0.take(3))
        assertEquals(p3, rallonge0.last())
        assertEquals(listOf(paris, p1, p2), rallonge1.take(3))
        assertEquals(p3, rallonge1.last())
        assertTrue(rallonge0.size > points.size)

        // Variantes 0 et 1 explorent les deux côtés opposés du dernier tronçon (p2 -> p3 plein Sud)
        assertTrue(rallonge0[3].lon < p2.lon, "Droite en allant plein Sud = Ouest")
        assertTrue(rallonge1[3].lon > p2.lon, "Gauche en allant plein Sud = Est")

        // Calibrage précis de la longueur totale à vol d'oiseau
        val cibleVolOiseau = 5000.0 / 1.28
        assertTrue(
            abs(GeometrieGps.longueurTraceMetres(rallonge0) - cibleVolOiseau) < 60.0,
            "Longueur obtenue=${GeometrieGps.longueurTraceMetres(rallonge0)}, attendue=$cibleVolOiseau",
        )

        // Grande rallonge déclenche une grande arche sur le dernier tronçon sans perdre aucun point
        val grandeRallonge = GenerateurWaypoints.trajetMultiPoints(
            points = points,
            distanceCibleMetres = 8000.0,
            variante = -2,
            facteurDetour = 1.28,
        )
        assertEquals(listOf(paris, p1, p2), grandeRallonge.take(3))
        assertEquals(p3, grandeRallonge.last())
        assertEquals(points.size + 3, grandeRallonge.size)
        assertTrue(abs(GeometrieGps.longueurTraceMetres(grandeRallonge) - 8000.0 / 1.28) < 80.0)
    }

    @Test
    fun `trajetAvecSurplusVolOiseau et itineraireAvecSurplusDetour restent actifs meme sur un tres long trajet`() {
        // Trajet de 20 km à vol d'oiseau : un surplus de 350 m (< 2 %) doit bien créer un détour calibré
        val loin = GeometrieGps.deplacer(paris, 20_000.0, 90.0)
        val detourLong = GenerateurWaypoints.trajetAvecSurplusVolOiseau(
            depart = paris,
            arrivee = loin,
            surplusVolOiseauMetres = 350.0,
            variante = 0,
        )
        assertTrue(detourLong.size > 2, "Un détour doit être généré même sur 20 km")
        val longueurLong = GeometrieGps.longueurTraceMetres(detourLong)
        assertTrue(
            abs(longueurLong - 20_350.0) < 35.0,
            "Longueur attendue ~20350 m, obtenue $longueurLong m",
        )

        // Points confondus : génère une petite boucle calibrée sur le surplus demandé
        val boucleConfondue = GenerateurWaypoints.trajetAvecSurplusVolOiseau(
            depart = paris,
            arrivee = paris,
            surplusVolOiseauMetres = 400.0,
            variante = 0,
        )
        assertEquals(5, boucleConfondue.size)
        assertTrue(
            abs(GeometrieGps.longueurTraceMetres(boucleConfondue) - 400.0) < 30.0,
            "Boucle confondue mal calibrée : ${GeometrieGps.longueurTraceMetres(boucleConfondue)} m",
        )

        // Multi-points ouvert et fermé : conserve tous les points et applique exactement le surplus
        val p1 = GeometrieGps.deplacer(paris, 3_000.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 1_000.0, 90.0)
        val points = listOf(paris, p1, p2)
        val baseOuvert = GeometrieGps.longueurTraceMetres(points)
        val ouvertSurplus = GenerateurWaypoints.itineraireAvecSurplusDetour(
            points = points,
            fermerEnBoucle = false,
            surplusVolOiseauMetres = 380.0,
            variante = 0,
        )
        assertEquals(listOf(paris, p1), ouvertSurplus.take(2))
        assertEquals(p2, ouvertSurplus.last())
        assertTrue(abs(GeometrieGps.longueurTraceMetres(ouvertSurplus) - (baseOuvert + 380.0)) < 35.0)

        val baseFerme = GeometrieGps.longueurTraceMetres(points + paris)
        val fermeSurplus = GenerateurWaypoints.itineraireAvecSurplusDetour(
            points = points,
            fermerEnBoucle = true,
            surplusVolOiseauMetres = 420.0,
            variante = 0,
        )
        assertEquals(points, fermeSurplus.take(3))
        assertEquals(paris, fermeSurplus.last())
        assertTrue(abs(GeometrieGps.longueurTraceMetres(fermeSurplus) - (baseFerme + 420.0)) < 35.0)
    }
}
