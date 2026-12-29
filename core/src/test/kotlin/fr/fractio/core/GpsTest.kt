package fr.fractio.core

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class GpsTest {

    private val paris = PointGps(48.8566, 2.3522)

    @Test
    fun `geometrie haversine, deplacement et cap`() {
        val nord = GeometrieGps.deplacer(paris, 1000.0, 0.0)
        assertTrue(abs(GeometrieGps.distanceMetres(paris, nord) - 1000.0) < 1.0)
        assertTrue(abs(GeometrieGps.capDegres(paris, nord) - 0.0) < 0.5)

        val est = GeometrieGps.deplacer(paris, 500.0, 90.0)
        assertTrue(abs(GeometrieGps.distanceMetres(paris, est) - 500.0) < 1.0)
        assertTrue(abs(GeometrieGps.capDegres(paris, est) - 90.0) < 0.5)
    }

    @Test
    fun `projection sur trace et formatage distance`() {
        val a = paris
        val b = GeometrieGps.deplacer(a, 200.0, 90.0)
        val c = GeometrieGps.deplacer(b, 200.0, 0.0)
        val trace = listOf(a, b, c)
        val milieu = GeometrieGps.deplacer(a, 100.0, 90.0)
        val decale = GeometrieGps.deplacer(milieu, 25.0, 180.0)

        val proj = GeometrieGps.projeterSurTrace(decale, trace)
        assertTrue(abs(proj.distanceAuTraceMetres - 25.0) < 1.0)
        assertTrue(abs(proj.distanceDepuisDepartMetres - 100.0) < 1.0)
        assertEquals(0, proj.indiceSegment)

        assertEquals("850 m", GeometrieGps.formaterDistance(850))
        assertEquals("3,4 km", GeometrieGps.formaterDistance(3420))
    }

    @Test
    fun `decodage polyline precision 5 et 6`() {
        // Polyligne Google classique (precision 5) : (38.5, -120.2), (40.7, -120.95), (43.252, -126.453)
        val pts = GeometrieGps.decoderPolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@", precision = 5)
        assertEquals(3, pts.size)
        assertTrue(abs(pts[0].lat - 38.5) < 1e-4)
        assertTrue(abs(pts[0].lon - (-120.2)) < 1e-4)
        assertTrue(abs(pts[2].lat - 43.252) < 1e-4)
        assertTrue(abs(pts[2].lon - (-126.453)) < 1e-4)
    }

    @Test
    fun `profil de vitesses estime la distance et se calibre`() {
        val profil = ProfilVitesses()
        // 6 min Marche (5 km/h = 500 m) + 6 min Footing (8 km/h = 800 m) = 1300 m
        val seance = Seance(
            nom = "Test",
            echauffement = listOf(Etape(dureeSecondes = 360, allure = Allure.MARCHE)),
            corps = listOf(Etape(dureeSecondes = 360, allure = Allure.FOOTING)),
        )
        val etapes = seance.miseAPlat()
        assertTrue(abs(profil.distanceEstimeeMetres(etapes) - 1300.0) < 1.0)
        // Après 6 min, il reste 800 m de footing
        assertTrue(abs(profil.distanceEstimeeMetres(etapes, depuisSecondes = 360) - 800.0) < 1.0)

        // Calibration par moyenne glissante (poids 0,25 : 0,75 * 8 + 0,25 * 10 = 8,5 km/h)
        val calibre = profil.calibrer(mapOf(Allure.FOOTING to 10.0, Allure.MARCHE to 99.0))
        assertEquals(8.5, calibre.vitesseKmh(Allure.FOOTING))
        // Mesure aberrante (99 km/h en marche) ignorée
        assertEquals(5.0, calibre.vitesseKmh(Allure.MARCHE))
    }

    @Test
    fun `accumulateur calibration exige assez de temps propre`() {
        val acc = AccumulateurCalibration()
        // 10 segments de 5 s à 9 km/h (12,5 m / 5 s) = 50 s propres
        repeat(10) { acc.enregistrerSegment(Allure.FOOTING, 12.5, 5.0, precisionMetres = 8f) }
        // Segment bruité (précision 40 m) ignoré
        acc.enregistrerSegment(Allure.MARCHE, 20.0, 5.0, precisionMetres = 40f)
        val obs = acc.vitessesObservees()
        assertTrue(Allure.FOOTING in obs)
        assertTrue(abs(obs.getValue(Allure.FOOTING) - 9.0) < 0.01)
        assertFalse(Allure.MARCHE in obs)
    }

    @Test
    fun `annonces de direction avec nom de rue et sans distance`() {
        val droiteRue = InstructionGps(DirectionVirage.DROITE, "Rue Victor Hugo", paris, 250.0)
        assertEquals("À droite, Rue Victor Hugo", AnnoncesGps.annonceDirection(droiteRue))

        val gaucheSansRue = InstructionGps(DirectionVirage.LEGER_GAUCHE, "", paris, 400.0)
        assertEquals("Légèrement à gauche", AnnoncesGps.annonceDirection(gaucheSansRue))

        val rondPoint = InstructionGps(DirectionVirage.ROND_POINT, "Avenue Pasteur", paris, 600.0, sortieRondPoint = 2)
        assertEquals("Au rond-point, deuxième sortie, Avenue Pasteur", AnnoncesGps.annonceDirection(rondPoint))

        val arrivee = InstructionGps(DirectionVirage.ARRIVEE, "Rue Victor Hugo", paris, 2000.0)
        assertEquals("Vous approchez de l'arrivée", AnnoncesGps.annonceDirection(arrivee))
    }

    @Test
    fun `generateur de waypoints forme une boucle fermee et des retours ajustes`() {
        val pts = GenerateurWaypoints.boucle(paris, distanceCibleMetres = 3000.0, capDegres = 0.0)
        assertEquals(5, pts.size)
        assertEquals(paris, pts.first())
        assertEquals(paris, pts.last())
        assertTrue(GeometrieGps.longueurTraceMetres(pts) in 1800.0..2800.0)

        // Retour direct quand la cible est proche de la distance directe
        val loin = GeometrieGps.deplacer(paris, 800.0, 0.0)
        assertEquals(2, GenerateurWaypoints.retourAjuste(loin, paris, 1000.0, 180.0).size)
        // Retour avec détour latéral quand la cible restante est nettement plus longue
        val avecDetour = GenerateurWaypoints.retourAjuste(loin, paris, 2200.0, 90.0)
        assertEquals(3, avecDetour.size)
        assertEquals(loin, avecDetour.first())
        assertEquals(paris, avecDetour.last())
    }

    @Test
    fun `cap cardinal et sens horaire ou antihoraire orientent les waypoints`() {
        assertEquals(0.0, GenerateurWaypoints.capPourChoix(CapCardinal.NORD, indexCap = 3, variante = 0))
        assertEquals(22.0, GenerateurWaypoints.capPourChoix(CapCardinal.NORD, indexCap = 3, variante = 1))
        assertEquals(338.0, GenerateurWaypoints.capPourChoix(CapCardinal.NORD, indexCap = 3, variante = 2))
        assertEquals(90.0, GenerateurWaypoints.capPourChoix(CapCardinal.EST, indexCap = 0, variante = 0))
        assertEquals(180.0, GenerateurWaypoints.capPourChoix(CapCardinal.SUD, indexCap = 0, variante = 0))
        assertEquals(270.0, GenerateurWaypoints.capPourChoix(CapCardinal.OUEST, indexCap = 0, variante = 0))

        // Mode libre (capChoisi == null) reprend le cycle indexCap
        assertEquals(GenerateurWaypoints.capPourIndex(5), GenerateurWaypoints.capPourChoix(null, indexCap = 5))

        // Horaire vs antihoraire inverse P1 et P3 autour du centre
        val horaire = GenerateurWaypoints.boucle(paris, 3000.0, capDegres = 0.0, sensHoraire = true)
        val antihoraire = GenerateurWaypoints.boucle(paris, 3000.0, capDegres = 0.0, sensHoraire = false)
        assertEquals(horaire[2], antihoraire[2]) // sommet opposé identique
        assertTrue(horaire[1].lon < paris.lon) // P1 à l'ouest en sens horaire vers le Nord
        assertTrue(antihoraire[1].lon > paris.lon) // P1 à l'est en sens antihoraire vers le Nord
    }

    @Test
    fun `guidage annonce les virages, detecte le hors parcours et ajuste a mi-parcours`() {
        val p0 = paris
        val p1 = GeometrieGps.deplacer(p0, 300.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 2000.0, 90.0)
        val parcours = ParcoursBoucle(
            depart = p0,
            points = listOf(p0, p1, p2),
            instructions = listOf(
                InstructionGps(DirectionVirage.DEPART, "", p0, 0.0),
                InstructionGps(DirectionVirage.DROITE, "Rue des Lilas", p1, 300.0),
                InstructionGps(DirectionVirage.ARRIVEE, "", p2, 2300.0),
            ),
            distanceTotaleMetres = 2300,
        )
        val prog = Programme(
            Seance(nom = "Endurance", corps = listOf(Etape(dureeSecondes = 1200, allure = Allure.FOOTING))).miseAPlat(),
        )
        val vitesses = ProfilVitesses() // 8 km/h → 2667 m sur 20 min ; à 10 min reste 1333 m
        val guidage = GuidageGps(parcours)

        // Approche du virage à 265 m (35 m avant p1) → annonce sans distance
        val procheVirage = GeometrieGps.deplacer(p0, 265.0, 0.0)
        val ev1 = guidage.mettreAJour(procheVirage, 8f, 10_000L, 60, prog, vitesses)
        assertEquals(listOf(GuidageGps.Evenement.Annonce("À droite, Rue des Lilas")), ev1)

        // À mi-parcours (600 s), il reste ~2035 m sur le tracé vs 1333 m estimés (> 15 %) → ajustement dynamique !
        val evAjust = guidage.mettreAJour(GeometrieGps.deplacer(p0, 275.0, 0.0), 8f, 600_000L, 600, prog, vitesses)
        assertTrue(evAjust.any { it is GuidageGps.Evenement.AjusterFinBoucle }, "Ajustement attendu : $evAjust")

        // Simulation remplacement de parcours puis sortie hors parcours (> 35 m pendant 5 s)
        guidage.remplacerParcours(parcours, instantMs = 605_000L)
        val hors = GeometrieGps.deplacer(p0, 60.0, 270.0)
        assertTrue(guidage.mettreAJour(hors, 8f, 630_000L, 630, prog, vitesses).isEmpty())
        val evHors = guidage.mettreAJour(hors, 8f, 636_000L, 636, prog, vitesses)
        assertEquals(2, evHors.size)
        assertIs<GuidageGps.Evenement.Annonce>(evHors[0])
        assertEquals("Hors parcours, recalcul", (evHors[0] as GuidageGps.Evenement.Annonce).texte)
        assertIs<GuidageGps.Evenement.RecalculHorsParcours>(evHors[1])
    }

    @Test
    fun `guidage et accumulateur stats produisent la meme distance et etatCourant accepte la distance unifiee`() {
        val p0 = paris
        val p1 = GeometrieGps.deplacer(p0, 500.0, 0.0)
        val parcours = ParcoursBoucle(
            depart = p0,
            points = listOf(p0, p1),
            instructions = listOf(
                InstructionGps(DirectionVirage.DEPART, "", p0, 0.0),
                InstructionGps(DirectionVirage.ARRIVEE, "", p1, 500.0),
            ),
            distanceTotaleMetres = 500,
        )
        val prog = Programme(Seance(nom = "Test", corps = listOf(Etape(dureeSecondes = 300, allure = Allure.MARCHE))).miseAPlat())
        val vitesses = ProfilVitesses()
        val guidage = GuidageGps(parcours)
        val stats = AccumulateurStatsSortie(prog, avecGuidageGps = true)

        var pos = p0
        for (sec in 0..100) {
            if (sec > 0) pos = GeometrieGps.deplacer(pos, 2.2, 0.0) // entre 2,0 m et 2,5 m : anciennement perdu par GuidageGps
            val tMs = 10_000L + sec * 1_000L
            stats.enregistrerPoint(pos, 6f, null, tMs, sec.toDouble(), Allure.MARCHE)
            guidage.mettreAJour(pos, 6f, tMs, sec, prog, vitesses)
        }
        assertEquals(stats.distanceParcourueMetres, guidage.distanceParcourueMetres)
        assertTrue(stats.distanceParcourueMetres in 215..225, "dist=${stats.distanceParcourueMetres}")
        assertEquals(1234, guidage.etatCourant(distanceParcourueMetres = 1234).distanceParcourueMetres)
    }

    @Test
    fun `parcours boucle expose arrivee et estBoucle sans modifier la serialisation json`() {
        val arriveeProche = GeometrieGps.deplacer(paris, 35.0, 90.0)
        val arriveeLoin = GeometrieGps.deplacer(paris, 1500.0, 45.0)

        val boucleFermee = ParcoursBoucle(
            depart = paris,
            points = listOf(paris, GeometrieGps.deplacer(paris, 400.0, 0.0), arriveeProche),
            instructions = emptyList(),
            distanceTotaleMetres = 900,
        )
        assertEquals(arriveeProche, boucleFermee.arrivee)
        assertTrue(boucleFermee.estBoucle)

        val trajetOuvert = ParcoursBoucle(
            depart = paris,
            points = listOf(paris, arriveeLoin),
            instructions = emptyList(),
            distanceTotaleMetres = 1800,
        )
        assertEquals(arriveeLoin, trajetOuvert.arrivee)
        assertFalse(trajetOuvert.estBoucle)

        val vide = ParcoursBoucle(
            depart = paris,
            points = emptyList(),
            instructions = emptyList(),
            distanceTotaleMetres = 0,
        )
        assertEquals(paris, vide.arrivee)
        assertTrue(vide.estBoucle)

        val json = Json.encodeToString(trajetOuvert)
        assertFalse("\"arrivee\"" in json, "arrivee ne doit pas être sérialisé : $json")
        assertFalse("\"estBoucle\"" in json, "estBoucle ne doit pas être sérialisé : $json")
        assertEquals(trajetOuvert, Json.decodeFromString<ParcoursBoucle>(json))
    }

    @Test
    fun `generateur waypoints trajet gere direct, rallonge calibree et variantes gauche droite`() {
        val destination = GeometrieGps.deplacer(paris, 2000.0, 0.0) // plein Nord, 2 km à vol d'oiseau

        // Trajet direct sans cible ou avec cible inférieure au direct estimé
        assertEquals(listOf(paris, destination), GenerateurWaypoints.trajet(paris, destination))
        assertEquals(listOf(paris, destination), GenerateurWaypoints.trajet(paris, destination, distanceCibleMetres = 2200.0))

        // Rallonge modérée (~4 km cible => ~3125 m à vol d'oiseau)
        val droite = GenerateurWaypoints.trajet(paris, destination, distanceCibleMetres = 4000.0, variante = 0)
        val gauche = GenerateurWaypoints.trajet(paris, destination, distanceCibleMetres = 4000.0, variante = 1)
        assertEquals(4, droite.size)
        assertEquals(paris, droite.first())
        assertEquals(destination, droite.last())
        assertEquals(paris, gauche.first())
        assertEquals(destination, gauche.last())

        // Vers le Nord : variante paire part à l'Est (droite), variante impaire à l'Ouest (gauche)
        assertTrue(droite[1].lon > paris.lon, "Variante 0 doit dévier à droite (Est)")
        assertTrue(gauche[1].lon < paris.lon, "Variante 1 doit dévier à gauche (Ouest)")

        // Longueur à vol d'oiseau calibrée sur cible / facteurDetour (4000 / 1.28 = 3125 m)
        val longueurDroite = GeometrieGps.longueurTraceMetres(droite)
        val longueurGauche = GeometrieGps.longueurTraceMetres(gauche)
        assertTrue(abs(longueurDroite - 3125.0) < 40.0, "longueurDroite=$longueurDroite")
        assertTrue(abs(longueurGauche - 3125.0) < 40.0, "longueurGauche=$longueurGauche")

        // Variantes 2 et 4 offrent des profils décalés distincts
        val debut = GenerateurWaypoints.trajet(paris, destination, distanceCibleMetres = 4000.0, variante = 2)
        val fin = GenerateurWaypoints.trajet(paris, destination, distanceCibleMetres = 4000.0, variante = 4)
        assertNotEquals(droite[1], debut[1])
        assertNotEquals(debut[1], fin[1])
        assertTrue(debut[1].lat < fin[1].lat)

        // Grande rallonge (> 1,75x vol d'oiseau) : grande arche à 3 points intermédiaires (5 points)
        val grandeArche = GenerateurWaypoints.trajet(paris, destination, distanceCibleMetres = 6400.0, variante = 0)
        assertEquals(5, grandeArche.size)
        assertEquals(paris, grandeArche.first())
        assertEquals(destination, grandeArche.last())
        val longueurArche = GeometrieGps.longueurTraceMetres(grandeArche)
        assertTrue(abs(longueurArche - 5000.0) < 60.0, "longueurArche=$longueurArche")

        // Variante négative normalisée sans erreur
        assertEquals(gauche, GenerateurWaypoints.trajet(paris, destination, distanceCibleMetres = 4000.0, variante = -5))

        // Départ et arrivée confondus avec rallonge : se rabat sur une boucle vers arrivee
        val boucleRepli = GenerateurWaypoints.trajet(paris, paris, distanceCibleMetres = 3000.0, variante = 0)
        assertEquals(5, boucleRepli.size)
        assertEquals(paris, boucleRepli.first())
        assertEquals(paris, boucleRepli.last())
    }
}
