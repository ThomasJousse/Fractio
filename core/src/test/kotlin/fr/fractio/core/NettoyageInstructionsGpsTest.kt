package fr.fractio.core

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NettoyageInstructionsGpsTest {

    private val depart = PointGps(48.8566, 2.3522)

    /**
     * Construit un tracé réaliste : approche vers le Nord (100 m), entrée dans un rond-point
     * (rayon 18 m, sens antihoraire français), sortie vers [capSortieDegres], puis route de 100 m.
     */
    private fun construireTraceRondPoint(
        capSortieDegres: Double,
        pointsAnneauParQuart: Int = 6,
    ): Triple<List<PointGps>, Double, Double> {
        val approcheDebut = depart
        val entree = GeometrieGps.deplacer(approcheDebut, 100.0, 0.0)
        val rayon = 18.0
        val centre = GeometrieGps.deplacer(entree, rayon, 0.0)

        val points = mutableListOf(approcheDebut)
        // Ajout de points intermédiaires sur l'approche pour simuler un vrai tracé routier
        points += GeometrieGps.deplacer(approcheDebut, 50.0, 0.0)
        points += entree
        val distEntree = GeometrieGps.longueurTraceMetres(points)

        // En France, on tourne dans le sens antihoraire : entrée au Sud (180° du centre).
        // angleParcouru : 90° = sortie Est (droite), 180° = sortie Nord (tout droit),
        // 270° = sortie Ouest (gauche), 360° = sortie Sud (demi-tour).
        val angleParcouru = when (capSortieDegres) {
            90.0 -> 90.0
            0.0 -> 180.0
            270.0 -> 270.0
            180.0 -> 360.0
            else -> ((90.0 - capSortieDegres) + 360.0) % 360.0
        }
        val nbSegments = (angleParcouru / 90.0 * pointsAnneauParQuart).toInt().coerceAtLeast(1)
        for (i in 1..nbSegments) {
            val azimuthDepuisCentre = (180.0 - angleParcouru * i / nbSegments + 360.0) % 360.0
            points += GeometrieGps.deplacer(centre, rayon, azimuthDepuisCentre)
        }
        val distSortie = GeometrieGps.longueurTraceMetres(points)
        val ptSortie = points.last()
        points += GeometrieGps.deplacer(ptSortie, 50.0, capSortieDegres)
        points += GeometrieGps.deplacer(ptSortie, 100.0, capSortieDegres)
        return Triple(points, distEntree, distSortie)
    }

    @Test
    fun `annonces de rond-point combinent direction globale, sortie et nom de rue`() {
        val complet = InstructionGps(
            direction = DirectionVirage.ROND_POINT,
            nomRue = "Boulevard Voltaire",
            point = depart,
            distanceDepuisDepartMetres = 500.0,
            sortieRondPoint = 3,
            directionSortieRondPoint = DirectionVirage.GAUCHE,
        )
        assertEquals(
            "Au rond-point, à gauche, troisième sortie, Boulevard Voltaire",
            AnnoncesGps.annonceDirection(complet),
        )

        val toutDroit = complet.copy(
            nomRue = "Avenue Pasteur",
            sortieRondPoint = 2,
            directionSortieRondPoint = DirectionVirage.TOUT_DROIT,
        )
        assertEquals(
            "Au rond-point, tout droit, deuxième sortie, Avenue Pasteur",
            AnnoncesGps.annonceDirection(toutDroit),
        )

        val demiTour = complet.copy(
            nomRue = "",
            sortieRondPoint = 4,
            directionSortieRondPoint = DirectionVirage.DEMI_TOUR,
        )
        assertEquals("Au rond-point, demi-tour, quatrième sortie", AnnoncesGps.annonceDirection(demiTour))

        val miniRondPoint = complet.copy(
            nomRue = "Rue des Lilas",
            sortieRondPoint = null,
            directionSortieRondPoint = DirectionVirage.DROITE,
        )
        assertEquals("Au rond-point, à droite, Rue des Lilas", AnnoncesGps.annonceDirection(miniRondPoint))

        val sortieInvalide = complet.copy(
            nomRue = "",
            sortieRondPoint = 0,
            directionSortieRondPoint = null,
        )
        assertEquals("Prenez le rond-point", AnnoncesGps.annonceDirection(sortieInvalide))

        val retro = complet.copy(
            nomRue = "Rue Victor Hugo",
            sortieRondPoint = 1,
            directionSortieRondPoint = null,
        )
        assertEquals("Au rond-point, première sortie, Rue Victor Hugo", AnnoncesGps.annonceDirection(retro))
    }

    @Test
    fun `deserialisation JSON conserve la retrocompatibilite de InstructionGps`() {
        val json = Json { ignoreUnknownKeys = true }
        val ancien = """{"direction":"ROND_POINT","nomRue":"Rue A","point":{"lat":48.85,"lon":2.35},"distanceDepuisDepartMetres":120.0,"sortieRondPoint":2}"""
        val reluAncien = json.decodeFromString<InstructionGps>(ancien)
        assertNull(reluAncien.directionSortieRondPoint)
        assertEquals(2, reluAncien.sortieRondPoint)

        val nouveau = reluAncien.copy(directionSortieRondPoint = DirectionVirage.GAUCHE)
        val reluNouveau = json.decodeFromString<InstructionGps>(json.encodeToString(InstructionGps.serializer(), nouveau))
        assertEquals(DirectionVirage.GAUCHE, reluNouveau.directionSortieRondPoint)
    }

    @Test
    fun `direction globale de rond-point detecte droite, tout droit, gauche et demi-tour`() {
        val (ptsDroite, eDroite, sDroite) = construireTraceRondPoint(90.0)
        assertEquals(
            DirectionVirage.DROITE,
            NettoyageInstructionsGps.directionGlobaleRondPoint(ptsDroite, GeometrieGps.distancesCumulees(ptsDroite), eDroite, sDroite),
        )

        val (ptsToutDroit, eToutDroit, sToutDroit) = construireTraceRondPoint(0.0)
        assertEquals(
            DirectionVirage.TOUT_DROIT,
            NettoyageInstructionsGps.directionGlobaleRondPoint(ptsToutDroit, GeometrieGps.distancesCumulees(ptsToutDroit), eToutDroit, sToutDroit),
        )

        val (ptsGauche, eGauche, sGauche) = construireTraceRondPoint(270.0)
        assertEquals(
            DirectionVirage.GAUCHE,
            NettoyageInstructionsGps.directionGlobaleRondPoint(ptsGauche, GeometrieGps.distancesCumulees(ptsGauche), eGauche, sGauche),
        )

        val (ptsDemiTour, eDemiTour, sDemiTour) = construireTraceRondPoint(180.0)
        assertEquals(
            DirectionVirage.DEMI_TOUR,
            NettoyageInstructionsGps.directionGlobaleRondPoint(ptsDemiTour, GeometrieGps.distancesCumulees(ptsDemiTour), eDemiTour, sDemiTour),
        )

        // Mini rond-point ponctuel (entrée == sortie)
        val p1 = GeometrieGps.deplacer(depart, 80.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 80.0, 270.0)
        val mini = listOf(depart, p1, p2)
        assertEquals(
            DirectionVirage.GAUCHE,
            NettoyageInstructionsGps.directionGlobaleRondPoint(mini, GeometrieGps.distancesCumulees(mini), 80.0, 80.0),
        )

        // Géométrie insuffisante (< 3 m) -> null
        val minuscule = listOf(depart, GeometrieGps.deplacer(depart, 1.0, 0.0))
        assertNull(
            NettoyageInstructionsGps.directionGlobaleRondPoint(minuscule, GeometrieGps.distancesCumulees(minuscule), 0.5, 0.5),
        )
    }

    @Test
    fun `absorbe les annonces faibles autour du rond-point et recupere le nom de rue de sortie`() {
        val (points, dEntree, dSortie) = construireTraceRondPoint(270.0)
        val brutes = listOf(
            InstructionBruteGps(InstructionGps(DirectionVirage.DEPART, "", points.first(), 0.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_DROITE, "Rue d'Approche", depart, dEntree - 15.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.ROND_POINT, "", depart, dEntree, sortieRondPoint = 3), dSortie),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_GAUCHE, "Anneau", depart, (dEntree + dSortie) / 2.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_DROITE, "Rue de Sortie", depart, dSortie + 10.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.DROITE, "Impasse Vraie", depart, dSortie + 25.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.ARRIVEE, "", points.last(), GeometrieGps.longueurTraceMetres(points))),
        )

        val nettoyees = NettoyageInstructionsGps.nettoyer(brutes, points)
        assertEquals(4, nettoyees.size)
        assertEquals(DirectionVirage.DEPART, nettoyees[0].direction)
        val rp = nettoyees[1]
        assertEquals(DirectionVirage.ROND_POINT, rp.direction)
        assertEquals(DirectionVirage.GAUCHE, rp.directionSortieRondPoint)
        assertEquals(3, rp.sortieRondPoint)
        assertEquals("Rue de Sortie", rp.nomRue)
        assertEquals(DirectionVirage.DROITE, nettoyees[2].direction)
        assertEquals("Impasse Vraie", nettoyees[2].nomRue)
        assertEquals(DirectionVirage.ARRIVEE, nettoyees[3].direction)
    }

    @Test
    fun `supprime une fausse annonce legere en courbe douce mais garde une vraie bifurcation`() {
        val p1 = GeometrieGps.deplacer(depart, 100.0, 0.0)
        val p2Doux = GeometrieGps.deplacer(p1, 100.0, 12.0)
        val traceDouce = listOf(depart, p1, p2Doux)
        val brutesDouces = listOf(
            InstructionBruteGps(InstructionGps(DirectionVirage.DEPART, "", depart, 0.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_DROITE, "Rue Courbe", p1, 100.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.ARRIVEE, "", p2Doux, 200.0)),
        )
        val nettoyeesDouces = NettoyageInstructionsGps.nettoyer(brutesDouces, traceDouce)
        assertEquals(listOf(DirectionVirage.DEPART, DirectionVirage.ARRIVEE), nettoyeesDouces.map { it.direction })

        val p2Fork = GeometrieGps.deplacer(p1, 100.0, 35.0)
        val traceFork = listOf(depart, p1, p2Fork)
        val brutesFork = listOf(
            InstructionBruteGps(InstructionGps(DirectionVirage.DEPART, "", depart, 0.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_DROITE, "Allée du Bois", p1, 100.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.ARRIVEE, "", p2Fork, 200.0)),
        )
        val nettoyeesFork = NettoyageInstructionsGps.nettoyer(brutesFork, traceFork)
        assertEquals(listOf(DirectionVirage.DEPART, DirectionVirage.LEGER_DROITE, DirectionVirage.ARRIVEE), nettoyeesFork.map { it.direction })
    }

    @Test
    fun `supprime une chicane legere qui s'annule et fusionne deux virages legers cumules`() {
        // Chicane gauche / droite qui revient tout droit vers le Nord
        val c1 = GeometrieGps.deplacer(depart, 80.0, 0.0)
        val c2 = GeometrieGps.deplacer(c1, 20.0, 340.0)
        val c3 = GeometrieGps.deplacer(c2, 20.0, 20.0)
        val c4 = GeometrieGps.deplacer(c3, 80.0, 0.0)
        val traceChicane = listOf(depart, c1, c2, c3, c4)
        val cumChicane = GeometrieGps.distancesCumulees(traceChicane)
        val brutesChicane = listOf(
            InstructionBruteGps(InstructionGps(DirectionVirage.DEPART, "", depart, 0.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_GAUCHE, "Passage", c1, cumChicane[1])),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_DROITE, "Rue Principale", c3, cumChicane[3])),
            InstructionBruteGps(InstructionGps(DirectionVirage.ARRIVEE, "", c4, cumChicane[4])),
        )
        val apresChicane = NettoyageInstructionsGps.nettoyer(brutesChicane, traceChicane)
        assertEquals(listOf(DirectionVirage.DEPART, DirectionVirage.ARRIVEE), apresChicane.map { it.direction })

        // Deux virages légers à droite rapprochés formant un vrai virage à 90° vers l'Est
        val v1 = GeometrieGps.deplacer(depart, 80.0, 0.0)
        val v2 = GeometrieGps.deplacer(v1, 25.0, 45.0)
        val v3 = GeometrieGps.deplacer(v2, 80.0, 90.0)
        val traceVirage = listOf(depart, v1, v2, v3)
        val cumVirage = GeometrieGps.distancesCumulees(traceVirage)
        val brutesVirage = listOf(
            InstructionBruteGps(InstructionGps(DirectionVirage.DEPART, "", depart, 0.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_DROITE, "Virage 1", v1, cumVirage[1])),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_DROITE, "Avenue de l'Est", v2, cumVirage[2])),
            InstructionBruteGps(InstructionGps(DirectionVirage.ARRIVEE, "", v3, cumVirage[3])),
        )
        val apresVirage = NettoyageInstructionsGps.nettoyer(brutesVirage, traceVirage)
        assertEquals(3, apresVirage.size)
        assertEquals(DirectionVirage.DROITE, apresVirage[1].direction)
        assertEquals("Avenue de l'Est", apresVirage[1].nomRue)
        assertTrue(apresVirage.none { it.direction == DirectionVirage.LEGER_DROITE })
    }

    @Test
    fun `empeche l'absorption inter-ronds-points lorsque deux ronds-points sont distants de moins de 60 m`() {
        val finTrace = GeometrieGps.deplacer(depart, 300.0, 0.0)
        val trace = listOf(depart, GeometrieGps.deplacer(depart, 150.0, 0.0), finTrace)

        // Deux ronds-points espacés de 35 m (fin RP1 = 140 m, entrée RP2 = 175 m) :
        // une annonce d'approche du second rond-point à 165 m ne doit pas être rattachée au premier.
        val brutes = listOf(
            InstructionBruteGps(InstructionGps(DirectionVirage.DEPART, "", depart, 0.0)),
            InstructionBruteGps(
                InstructionGps(DirectionVirage.ROND_POINT, "", depart, 100.0, sortieRondPoint = 2),
                distanceSortieMetres = 140.0,
            ),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_DROITE, "Approche RP2", depart, 165.0)),
            InstructionBruteGps(
                InstructionGps(DirectionVirage.ROND_POINT, "", depart, 175.0, sortieRondPoint = 1),
                distanceSortieMetres = 215.0,
            ),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_GAUCHE, "Anneau RP2", depart, 195.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_DROITE, "Boulevard Final", depart, 225.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.ARRIVEE, "", finTrace, 300.0)),
        )

        val nettoyees = NettoyageInstructionsGps.nettoyer(brutes, trace)
        val rondsPoints = nettoyees.filter { it.direction == DirectionVirage.ROND_POINT }
        assertEquals(2, rondsPoints.size)
        assertEquals("", rondsPoints[0].nomRue)
        assertEquals("Boulevard Final", rondsPoints[1].nomRue)
        assertEquals(
            listOf(DirectionVirage.DEPART, DirectionVirage.ROND_POINT, DirectionVirage.ROND_POINT, DirectionVirage.ARRIVEE),
            nettoyees.map { it.direction },
        )

        // Deux mini-ronds-points espacés de 20 m (100 m et 120 m) : une sortie à 125 m
        // (dans la marge +30 m du premier) doit bien être rattachée au second rond-point.
        val brutesMini = listOf(
            InstructionBruteGps(InstructionGps(DirectionVirage.DEPART, "", depart, 0.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.ROND_POINT, "", depart, 100.0, sortieRondPoint = 1)),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_DROITE, "Déport RP2", depart, 115.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.ROND_POINT, "", depart, 120.0, sortieRondPoint = 2)),
            InstructionBruteGps(InstructionGps(DirectionVirage.LEGER_DROITE, "Avenue Finale", depart, 125.0)),
            InstructionBruteGps(InstructionGps(DirectionVirage.ARRIVEE, "", finTrace, 300.0)),
        )

        val nettoyeesMini = NettoyageInstructionsGps.nettoyer(brutesMini, trace)
        val rpsMini = nettoyeesMini.filter { it.direction == DirectionVirage.ROND_POINT }
        assertEquals(2, rpsMini.size)
        assertEquals("", rpsMini[0].nomRue)
        assertEquals("Avenue Finale", rpsMini[1].nomRue)
    }
}
