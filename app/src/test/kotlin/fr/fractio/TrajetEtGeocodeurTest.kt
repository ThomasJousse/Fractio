package fr.fractio

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.gps.ControleurCarte
import fr.fractio.gps.GeocodeurOsm
import fr.fractio.gps.RouteurBoucle
import fr.fractio.gps.lireFluxBorne
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.IOException

/** Tests unitaires et Robolectric pour le géocodeur OSM, le routage A→B et la carte interactive. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TrajetEtGeocodeurTest {

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()
    private val paris = PointGps(48.8566, 2.3522)
    private val destinationNord = GeometrieGps.deplacer(paris, 2_000.0, 0.0)

    // ─── Géocodeur OSM (Photon + Nominatim) ─────────────────────────────────────────────────────

    @Test
    fun `geocodeur photon parse lieux valides, dedoublonne et rejette coordonnees invalides`() {
        val json = """
            {
              "type": "FeatureCollection",
              "features": [
                {
                  "type": "Feature",
                  "geometry": {"type": "Point", "coordinates": [2.3827, 48.8809]},
                  "properties": {
                    "name": "Parc des Buttes-Chaumont",
                    "street": "Rue Botzaris",
                    "postcode": "75019",
                    "city": "Paris",
                    "country": "France"
                  }
                },
                {
                  "type": "Feature",
                  "geometry": {"type": "Point", "coordinates": [2.38271, 48.88091]},
                  "properties": {
                    "name": "Parc des Buttes-Chaumont",
                    "street": "Rue Botzaris",
                    "postcode": "75019",
                    "city": "Paris",
                    "country": "France"
                  }
                },
                {
                  "type": "Feature",
                  "geometry": {"type": "Point", "coordinates": [2.3522, 95.0]},
                  "properties": {"name": "Latitude aberrante"}
                },
                {
                  "type": "Feature",
                  "geometry": {"type": "Point", "coordinates": [2.3522, 48.8566]},
                  "properties": {"housenumber": "12", "street": "Rue de Rivoli", "postcode": "75004", "city": "Paris"}
                },
                {
                  "type": "Feature",
                  "geometry": {"type": "Point", "coordinates": [2.35, 48.85]},
                  "properties": {}
                }
              ]
            }
        """.trimIndent()

        val lieux = GeocodeurOsm.parserPhoton(json, limite = 5)
        assertEquals(2, lieux.size)
        assertEquals("Parc des Buttes-Chaumont", lieux[0].libelle)
        assertEquals("Rue Botzaris, 75019 Paris, France", lieux[0].detail)
        assertEquals(48.8809, lieux[0].point.lat, 1e-4)
        assertEquals(2.3827, lieux[0].point.lon, 1e-4)

        assertEquals("12 Rue de Rivoli", lieux[1].libelle)
        assertEquals("75004 Paris", lieux[1].detail)
    }

    @Test
    fun `geocodeur nominatim parse adresse structuree et repli display_name`() {
        val json = """
            [
              {
                "lat": "48.8809",
                "lon": "2.3827",
                "name": "Parc des Buttes-Chaumont",
                "display_name": "Parc des Buttes-Chaumont, Rue Botzaris, Paris, France",
                "address": {
                  "road": "Rue Botzaris",
                  "postcode": "75019",
                  "city": "Paris",
                  "country": "France"
                }
              },
              {
                "lat": "45.7640",
                "lon": "4.8357",
                "display_name": "Place Bellecour, 2e Arrondissement, Lyon, France"
              },
              {
                "lat": "not-a-number",
                "lon": "2.35",
                "display_name": "Entrée cassée"
              }
            ]
        """.trimIndent()

        val lieux = GeocodeurOsm.parserNominatim(json, limite = 5)
        assertEquals(2, lieux.size)
        assertEquals("Parc des Buttes-Chaumont", lieux[0].libelle)
        assertEquals("Rue Botzaris, 75019 Paris, France", lieux[0].detail)

        assertEquals("Place Bellecour", lieux[1].libelle)
        assertEquals("2e Arrondissement, Lyon, France", lieux[1].detail)
        assertEquals(45.7640, lieux[1].point.lat, 1e-4)
    }

    @Test
    fun `geocodeur nettoie la requete, construit les urls et gere le repli photon vers nominatim`() = runBlocking {
        // Requête trop courte : aucun appel réseau
        var appels = 0
        val vide = GeocodeurOsm.rechercherAvecFournisseurs(
            requete = " a \n ",
            proximite = paris,
            appelerPhoton = { appels++; "" },
            appelerNominatim = { appels++; "" },
        )
        assertTrue(vide.isEmpty())
        assertEquals(0, appels)

        // Nettoyage des caractères de contrôle et plafonnement de longueur
        val nettoyee = GeocodeurOsm.nettoyerRequete("  Rue\tde\u0007  Rivoli  " + "x".repeat(200))
        assertEquals(GeocodeurOsm.LONGUEUR_MAX_REQUETE, nettoyee.length)
        assertFalse('\t' in nettoyee)
        assertFalse('\u0007' in nettoyee)

        // URLs avec et sans proximité valide
        val urlPhotonProx = GeocodeurOsm.construireUrlPhoton("Parc Montsouris", paris, 5)
        assertTrue("lat=48.856600" in urlPhotonProx && "lon=2.352200" in urlPhotonProx)
        val urlPhotonInvalide = GeocodeurOsm.construireUrlPhoton("Parc Montsouris", PointGps(Double.NaN, 2.0), 5)
        assertFalse("lat=" in urlPhotonInvalide)
        val urlNomProx = GeocodeurOsm.construireUrlNominatim("Parc Montsouris", paris, 5)
        assertTrue("viewbox=" in urlNomProx)

        // Repli Photon en erreur -> Nominatim réussit
        var photonAppele = false
        var nominatimAppele = false
        val reponseNominatim = """[{"lat":"48.8222","lon":"2.3382","name":"Parc Montsouris","display_name":"Parc Montsouris, Paris, France"}]"""
        val res = GeocodeurOsm.rechercherAvecFournisseurs(
            requete = "Parc Montsouris",
            proximite = paris,
            appelerPhoton = {
                photonAppele = true
                throw IOException("Timeout Photon")
            },
            appelerNominatim = {
                nominatimAppele = true
                reponseNominatim
            },
        )
        assertTrue(photonAppele)
        assertTrue(nominatimAppele)
        assertEquals(1, res.size)
        assertEquals("Parc Montsouris", res.first().libelle)

        // Échec des deux fournisseurs -> erreur utilisateur claire
        var erreurFinale: GeocodeurOsm.Erreur? = null
        try {
            GeocodeurOsm.rechercherAvecFournisseurs(
                requete = "Parc Montsouris",
                appelerPhoton = { throw IOException("ko") },
                appelerNominatim = { throw IOException("ko") },
            )
        } catch (e: GeocodeurOsm.Erreur) {
            erreurFinale = e
        }
        assertTrue(erreurFinale != null && "connexion internet" in erreurFinale.message.orEmpty())
    }

    @Test
    fun `geocodeur propage CancellationException et plafonne la taille des reponses`() = runBlocking {
        var nominatimAppele = false
        val jobAnnule = Job().apply { cancel() }
        var annule = false
        try {
            withContext(jobAnnule) {
                GeocodeurOsm.rechercherAvecFournisseurs(
                    requete = "Rue de Rivoli",
                    appelerPhoton = { "" },
                    appelerNominatim = {
                        nominatimAppele = true
                        ""
                    },
                )
            }
        } catch (_: CancellationException) {
            annule = true
        }
        assertTrue(annule)
        assertFalse(nominatimAppele)

        val tropGrand = ByteArray(128) { 'a'.code.toByte() }
        var erreurTaille = false
        try {
            lireFluxBorne(ByteArrayInputStream(tropGrand), tailleMaxOctets = 64) {
                GeocodeurOsm.Erreur("Réponse du service de recherche d'adresse trop volumineuse.")
            }
        } catch (e: GeocodeurOsm.Erreur) {
            erreurTaille = "trop volumineuse" in e.message.orEmpty()
        }
        assertTrue(erreurTaille)
    }

    // ─── Routage A→B avec rallonge, variantes et repli fournisseurs ─────────────────────────────

    @Test
    fun `calculerTrajet direct appelle le fournisseur une seule fois avec depart et arrivee`() = runBlocking {
        val appelsWaypoints = mutableListOf<List<PointGps>>()
        val parcours = RouteurBoucle.calculerTrajetAvecFournisseurs(
            depart = paris,
            arrivee = destinationNord,
            rallongeMetres = 0,
            cleOrs = "",
            calculerOrs = { _, _ -> error("ORS ne doit pas être appelé sans clé") },
            calculerValhalla = { wps ->
                appelsWaypoints += wps
                ParcoursBoucle(wps.first(), wps, emptyList(), 2_500, "OpenStreetMap (Valhalla)")
            },
            calculerOsrm = { error("OSRM ne doit pas être appelé si Valhalla réussit") },
        )
        assertEquals(1, appelsWaypoints.size)
        assertEquals(listOf(paris, destinationNord), appelsWaypoints.first())
        assertEquals(2_500, parcours.distanceTotaleMetres)
        assertFalse(parcours.estBoucle)
        assertEquals(destinationNord, parcours.arrivee)
    }

    @Test
    fun `calculerTrajet avec rallonge ajuste le facteur de detour et varie le cote`() = runBlocking {
        val appelsPasse = mutableListOf<List<PointGps>>()
        // Simule un réseau piéton qui allonge de 1,65x les waypoints (écart > 12 % au 1er essai)
        val parcours = RouteurBoucle.calculerTrajetAvecFournisseurs(
            depart = paris,
            arrivee = destinationNord,
            rallongeMetres = 1_500,
            variante = 0,
            distanceDirecteMetres = 2_500,
            cleOrs = "",
            calculerOrs = { _, _ -> error("ORS non attendu") },
            calculerValhalla = { wps ->
                appelsPasse += wps
                val distReelle = (GeometrieGps.longueurTraceMetres(wps) * 1.65).toInt()
                ParcoursBoucle(wps.first(), wps, emptyList(), distReelle, "OpenStreetMap (Valhalla)")
            },
            calculerOsrm = { error("OSRM non attendu") },
        )
        assertEquals("Une seconde passe d'ajustement du facteur de détour doit avoir eu lieu", 2, appelsPasse.size)
        assertTrue(appelsPasse[0].size >= 4)
        assertEquals(paris, appelsPasse[0].first())
        assertEquals(destinationNord, appelsPasse[0].last())
        // Cible = 2500 + 1500 = 4000 m : la 2e passe converge beaucoup plus près de 4000 m
        assertTrue(
            "La distance ajustée (${parcours.distanceTotaleMetres} m) doit converger vers 4000 m",
            kotlin.math.abs(parcours.distanceTotaleMetres - 4_000) < 250,
        )

        // Variante 1 (gauche) produit des waypoints distincts de la variante 0 (droite)
        var wpsGauche: List<PointGps> = emptyList()
        RouteurBoucle.calculerTrajetAvecFournisseurs(
            depart = paris,
            arrivee = destinationNord,
            rallongeMetres = 1_500,
            variante = 1,
            distanceDirecteMetres = 2_500,
            calculerOrs = { _, _ -> error("ORS non attendu") },
            calculerValhalla = { wps ->
                wpsGauche = wps
                ParcoursBoucle(wps.first(), wps, emptyList(), 4_000, "OpenStreetMap (Valhalla)")
            },
            calculerOsrm = { error("OSRM non attendu") },
        )
        assertTrue(appelsPasse[0][1].lon > paris.lon)
        assertTrue(wpsGauche[1].lon < paris.lon)
    }

    @Test
    fun `calculerTrajet converge pres des pas de 500 m meme sur un long trajet rogne par le reseau`() = runBlocking {
        // Trajet long de 6,4 km vol d'oiseau -> 8 000 m direct.
        // Le réseau simulé rogne 320 m sur tout détour (ex. rues droites / coupes de virages),
        // ce qui avant faisait accepter +80 m au lieu de +500 m à cause de la tolérance de ±12 % (±960 m).
        val arriveeLoin = GeometrieGps.deplacer(paris, 6_400.0, 45.0)
        val directeBase = 8_000

        suspend fun simulerRallonge(rallonge: Int): ParcoursBoucle =
            RouteurBoucle.calculerTrajetAvecFournisseurs(
                depart = paris,
                arrivee = arriveeLoin,
                rallongeMetres = rallonge,
                variante = 0,
                distanceDirecteMetres = directeBase,
                calculerOrs = { _, _ -> error("ORS non attendu") },
                calculerValhalla = { wps ->
                    val surplusGeom = (GeometrieGps.longueurTraceMetres(wps) - 6_400.0).coerceAtLeast(0.0)
                    val gainReel = (surplusGeom * 1.18 - 320.0).coerceAtLeast(0.0)
                    val dist = directeBase + gainReel.toInt()
                    ParcoursBoucle(wps.first(), wps, emptyList(), dist, "OpenStreetMap (Valhalla)")
                },
                calculerOsrm = { error("OSRM non attendu") },
            )

        val plus500 = simulerRallonge(500)
        val plus1000 = simulerRallonge(1_000)
        val retour500 = simulerRallonge(500)

        assertTrue(
            "Attendu ~8500 m (±80 m), obtenu ${plus500.distanceTotaleMetres} m",
            kotlin.math.abs(plus500.distanceTotaleMetres - 8_500) <= 80,
        )
        assertTrue(
            "Attendu ~9000 m (±80 m), obtenu ${plus1000.distanceTotaleMetres} m",
            kotlin.math.abs(plus1000.distanceTotaleMetres - 9_000) <= 80,
        )
        assertEquals(plus500.distanceTotaleMetres, retour500.distanceTotaleMetres)
        // L'écart réel entre +500 m et +1000 m est bien proche de 500 m
        assertTrue(
            "Pas réel entre +500 m et +1000 m trop éloigné de 500 m : ${plus1000.distanceTotaleMetres - plus500.distanceTotaleMetres} m",
            kotlin.math.abs((plus1000.distanceTotaleMetres - plus500.distanceTotaleMetres) - 500) <= 120,
        )
    }

    @Test
    fun `calculerItinerairePoints calibre precisement 500 m en multi-points et en boucle fermee`() = runBlocking {
        val p1 = GeometrieGps.deplacer(paris, 2_500.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 2_000.0, 90.0)
        val p3 = GeometrieGps.deplacer(p2, 800.0, 180.0)
        val points = listOf(paris, p1, p2, p3)
        val longueurDirecteOuvert = GeometrieGps.longueurTraceMetres(points)
        val distanceDirecteOuvert = 6_800

        // Multi-points ouvert : le préfixe fixe ne change pas, seul le dernier tronçon s'allonge
        val ouvertPlus500 = RouteurBoucle.calculerItinerairePointsAvecFournisseurs(
            points = points,
            fermerEnBoucle = false,
            rallongeMetres = 500,
            distanceDirecteMetres = distanceDirecteOuvert,
            calculerValhalla = { wps ->
                val surplus = (GeometrieGps.longueurTraceMetres(wps.map { it.point }) - longueurDirecteOuvert).coerceAtLeast(0.0)
                // Simule un réseau où un petit détour est d'abord absorbé puis s'allonge à 1,45x
                val gain = (surplus * 1.45 - 260.0).coerceAtLeast(0.0)
                ParcoursBoucle(wps.first().point, wps.map { it.point }, emptyList(), distanceDirecteOuvert + gain.toInt(), "Valhalla")
            },
        )
        assertTrue(
            "Attendu ~7300 m (±80 m), obtenu ${ouvertPlus500.distanceTotaleMetres} m",
            kotlin.math.abs(ouvertPlus500.distanceTotaleMetres - 7_300) <= 80,
        )

        // Boucle fermée : le calibrage converge aussi à ±80 m sur le tronçon de retour
        val longueurDirecteFerme = GeometrieGps.longueurTraceMetres(points + paris)
        val distanceDirecteFerme = 9_400
        val fermePlus500 = RouteurBoucle.calculerItinerairePointsAvecFournisseurs(
            points = points,
            fermerEnBoucle = true,
            rallongeMetres = 500,
            distanceDirecteMetres = distanceDirecteFerme,
            calculerValhalla = { wps ->
                val surplus = (GeometrieGps.longueurTraceMetres(wps.map { it.point }) - longueurDirecteFerme).coerceAtLeast(0.0)
                val gain = (surplus * 1.60 + 180.0).coerceAtLeast(0.0)
                ParcoursBoucle(wps.first().point, wps.map { it.point }, emptyList(), distanceDirecteFerme + gain.toInt(), "Valhalla")
            },
        )
        assertTrue(
            "Attendu ~9900 m (±80 m), obtenu ${fermePlus500.distanceTotaleMetres} m",
            kotlin.math.abs(fermePlus500.distanceTotaleMetres - 9_900) <= 80,
        )
    }

    @Test
    fun `calculerTrajet enchaine ORS vers Valhalla vers OSRM et rejette les points invalides`() = runBlocking {
        val ordre = mutableListOf<String>()
        val resultat = RouteurBoucle.calculerTrajetAvecFournisseurs(
            depart = paris,
            arrivee = destinationNord,
            cleOrs = "cle-test",
            calculerOrs = { _, _ ->
                ordre += "ORS"
                throw IOException("ORS ko")
            },
            calculerValhalla = {
                ordre += "Valhalla"
                throw IOException("Valhalla ko")
            },
            calculerOsrm = { wps ->
                ordre += "OSRM"
                ParcoursBoucle(wps.first(), wps, emptyList(), 2_400, "OpenStreetMap (OSRM)")
            },
        )
        assertEquals(listOf("ORS", "Valhalla", "OSRM"), ordre)
        assertEquals("OpenStreetMap (OSRM)", resultat.source)

        var invalideRejete = false
        try {
            RouteurBoucle.calculerTrajetAvecFournisseurs(
                depart = PointGps(Double.NaN, 2.0),
                arrivee = destinationNord,
                calculerOrs = { _, _ -> error("non appelé") },
                calculerValhalla = { error("non appelé") },
                calculerOsrm = { error("non appelé") },
            )
        } catch (_: RouteurBoucle.Erreur) {
            invalideRejete = true
        }
        assertTrue(invalideRejete)

        val jobAnnule = Job().apply { cancel() }
        var annule = false
        try {
            withContext(jobAnnule) {
                RouteurBoucle.calculerTrajet(paris, destinationNord, rallongeMetres = 500, cleOrs = "cle-test")
            }
        } catch (_: CancellationException) {
            annule = true
        }
        assertTrue(annule)
    }

    // ─── Carte : marqueurs Départ/Arrivée distincts et appui sur la carte ───────────────────────

    @Test
    fun `controleur carte distingue boucle fermee et trajet ouvert avec marqueur arrivee distinct`() {
        val mapView = MapView(appli)
        val controleur = ControleurCarte(mapView)

        val p1 = GeometrieGps.deplacer(paris, 300.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 300.0, 90.0)
        val boucle = ParcoursBoucle(paris, listOf(paris, p1, p2, paris), emptyList(), 900)
        val trajetOuvert = ParcoursBoucle(paris, listOf(paris, p1, destinationNord), emptyList(), 2_100)

        // Boucle fermée : 1 seul marqueur "Départ / Arrivée"
        assertTrue(controleur.mettreAJourTrace(boucle, 1, 2, 3, suivrePosition = true, couleurArrivee = 9))
        val marqueursBoucle = mapView.overlays.filterIsInstance<Marker>()
        assertEquals(1, marqueursBoucle.size)
        assertEquals(ControleurCarte.TITRE_DEPART_ARRIVEE, marqueursBoucle.single().title)

        // Position coureur au-dessus
        assertTrue(controleur.mettreAJourPosition(paris, aUnParcours = true, suivrePosition = true, 4, 2))
        val coureur = mapView.overlays.last()

        // Trajet A→B ouvert : 2 marqueurs distincts "Départ" et "Arrivée", coureur conservé au-dessus
        assertTrue(controleur.mettreAJourTrace(trajetOuvert, 1, 2, 3, suivrePosition = true, couleurArrivee = 9))
        val marqueursTrajet = mapView.overlays.filterIsInstance<Marker>()
        assertEquals(2, marqueursTrajet.size)
        val mDepart = marqueursTrajet.first { it.title == ControleurCarte.TITRE_DEPART }
        val mArrivee = marqueursTrajet.first { it.title == ControleurCarte.TITRE_ARRIVEE }
        assertEquals(paris.lat, mDepart.position.latitude, 1e-5)
        assertEquals(paris.lon, mDepart.position.longitude, 1e-5)
        assertEquals(destinationNord.lat, mArrivee.position.latitude, 1e-5)
        assertEquals(destinationNord.lon, mArrivee.position.longitude, 1e-5)
        assertNotEquals(mDepart.icon::class, mArrivee.icon::class)
        assertSame("Le point coureur doit rester au-dessus des marqueurs du trajet", coureur, mapView.overlays.last())
    }

    @Test
    fun `controleur carte gere le rappel appui carte et les points de selection avant calcul`() {
        val mapView = MapView(appli)
        val controleur = ControleurCarte(mapView)
        val pointsRecus = mutableListOf<PointGps>()

        // Sans rappel : aucun MapEventsOverlay
        assertFalse(controleur.mettreAJourAppuiCarte(null))
        assertTrue(mapView.overlays.filterIsInstance<MapEventsOverlay>().isEmpty())

        // Activation du rappel d'appui
        assertTrue(controleur.mettreAJourAppuiCarte { pointsRecus += it })
        assertEquals(1, mapView.overlays.filterIsInstance<MapEventsOverlay>().size)

        // Simule un appui valide puis un appui invalide
        assertTrue(controleur.recepteurAppui.singleTapConfirmedHelper(GeoPoint(48.87, 2.34)))
        assertFalse(controleur.recepteurAppui.singleTapConfirmedHelper(GeoPoint(95.0, 2.34)))
        assertEquals(listOf(PointGps(48.87, 2.34)), pointsRecus)

        // Mise à jour du lambda sur place sans recréer le calque
        val pointsRecus2 = mutableListOf<PointGps>()
        assertFalse(controleur.mettreAJourAppuiCarte { pointsRecus2 += it })
        assertTrue(controleur.recepteurAppui.singleTapConfirmedHelper(GeoPoint(48.88, 2.36)))
        assertEquals(listOf(PointGps(48.88, 2.36)), pointsRecus2)

        // Points de sélection autonomes avant qu'un parcours soit disponible
        assertTrue(
            controleur.mettreAJourPointsSelection(
                pointDepart = paris,
                pointArrivee = destinationNord,
                aUnParcours = false,
                couleurDepart = 3,
                couleurArrivee = 9,
                couleurHalo = 2,
            ),
        )
        val marqueursSelection = mapView.overlays.filterIsInstance<Marker>()
        assertEquals(2, marqueursSelection.size)
        assertTrue(marqueursSelection.any { it.title == ControleurCarte.TITRE_DEPART })
        assertTrue(marqueursSelection.any { it.title == ControleurCarte.TITRE_ARRIVEE })

        // Dès qu'un parcours calculé est affiché, les marqueurs autonomes disparaissent
        assertTrue(
            controleur.mettreAJourPointsSelection(
                pointDepart = paris,
                pointArrivee = destinationNord,
                aUnParcours = true,
                couleurDepart = 3,
                couleurArrivee = 9,
                couleurHalo = 2,
            ),
        )
        assertTrue(mapView.overlays.filterIsInstance<Marker>().isEmpty())

        // Désactivation du rappel d'appui retire le MapEventsOverlay
        assertTrue(controleur.mettreAJourAppuiCarte(null))
        assertTrue(mapView.overlays.filterIsInstance<MapEventsOverlay>().isEmpty())
    }
}
