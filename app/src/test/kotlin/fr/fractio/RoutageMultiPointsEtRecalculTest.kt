package fr.fractio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.DirectionVirage
import fr.fractio.core.Etape
import fr.fractio.core.GeometrieGps
import fr.fractio.core.GuidageGps
import fr.fractio.core.InstructionGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Programme
import fr.fractio.core.Seance
import fr.fractio.core.miseAPlat
import fr.fractio.gps.ControleurCarte
import fr.fractio.gps.MesureGps
import fr.fractio.gps.PastilleNumeroteeDrawable
import fr.fractio.gps.RAYON_WAYPOINT_AUTO_METRES
import fr.fractio.gps.RAYON_WAYPOINT_MANUEL_METRES
import fr.fractio.gps.RouteurBoucle
import fr.fractio.gps.WaypointRoutage
import fr.fractio.gps.construireCorpsOrs
import fr.fractio.gps.construireCorpsValhalla
import fr.fractio.gps.construireUrlOsrm
import fr.fractio.gps.echantillonnerSuiteParcours
import fr.fractio.gps.pastilleNumeroteeDrawable
import fr.fractio.sortie.RepriseSortie
import fr.fractio.sortie.SortieGpsControleur
import fr.fractio.sortie.creerSortieActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Duration

/** Tests du Lot 2 : routage fidèle multi-points, sélection anti-répétition, pastilles numérotées et recalcul respectueux. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RoutageMultiPointsEtRecalculTest {

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()
    private val paris = PointGps(48.8566, 2.3522)

    private fun bouclePropre(centre: PointGps, rayonMetres: Double, capDepart: Double = 0.0): List<PointGps> {
        val c = GeometrieGps.deplacer(centre, rayonMetres, capDepart)
        val n = 24
        return buildList(n + 1) {
            for (i in 0..n) {
                val angle = (capDepart + 180.0 + 360.0 * i / n) % 360.0
                add(GeometrieGps.deplacer(c, rayonMetres, angle))
            }
        }
    }

    private fun allerRetour(depart: PointGps, longueurAllerMetres: Double, cap: Double = 0.0): List<PointGps> {
        val nb = 12
        val aller = (0..nb).map { i -> GeometrieGps.deplacer(depart, longueurAllerMetres * i / nb, cap) }
        return aller + aller.dropLast(1).asReversed()
    }

    // ─── RouteurRequetes : rayons manuel (25 m) vs auto (45 m) et plafond 25 points ─────────────

    @Test
    fun `requete valhalla applique rayon 25 m aux points manuels et 45 m aux waypoints automatiques`() {
        val p1 = GeometrieGps.deplacer(paris, 400.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 400.0, 90.0)
        val p3 = GeometrieGps.deplacer(p2, 400.0, 180.0)

        val corps = construireCorpsValhalla(
            listOf(
                WaypointRoutage(paris, manuel = true),
                WaypointRoutage(p1, manuel = true),
                WaypointRoutage(p2, manuel = false),
                WaypointRoutage(p3, manuel = true),
            ),
        )
        val locations = Json.parseToJsonElement(corps).jsonObject["locations"]!!.jsonArray
        assertEquals(4, locations.size)

        // Départ et arrivée : type "break" sans radius
        assertEquals("break", locations[0].jsonObject["type"]!!.jsonPrimitive.content)
        assertNull(locations[0].jsonObject["radius"])
        assertEquals("break", locations[3].jsonObject["type"]!!.jsonPrimitive.content)
        assertNull(locations[3].jsonObject["radius"])

        // Point intermédiaire posé manuellement : type "through", radius = 25 m
        assertEquals("through", locations[1].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(RAYON_WAYPOINT_MANUEL_METRES, locations[1].jsonObject["radius"]!!.jsonPrimitive.int)

        // Waypoint intermédiaire automatique : type "through", radius = 45 m
        assertEquals("through", locations[2].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(RAYON_WAYPOINT_AUTO_METRES, locations[2].jsonObject["radius"]!!.jsonPrimitive.int)
        assertTrue(RAYON_WAYPOINT_AUTO_METRES in 30..60)

        // OSRM et ORS acceptent la même liste et préservent l'ordre
        val urlOsrm = construireUrlOsrm(listOf(WaypointRoutage(paris, true), WaypointRoutage(p1, true)))
        assertTrue(urlOsrm.contains("continue_straight=true"))
        val corpsOrs = construireCorpsOrs(listOf(WaypointRoutage(paris, true), WaypointRoutage(p1, true)))
        assertEquals(2, Json.parseToJsonElement(corpsOrs).jsonObject["coordinates"]!!.jsonArray.size)
    }

    @Test
    fun `routeur requetes applique le plafond de securite a 25 points manuels`() {
        val vingtCinq = List(25) { i ->
            WaypointRoutage(GeometrieGps.deplacer(paris, (i + 1) * 80.0, 45.0), manuel = true)
        }
        // 25 points manuels + fermeture retour (auto) : accepté
        val valideFerme = vingtCinq + WaypointRoutage(vingtCinq.first().point, manuel = false)
        val locations = Json.parseToJsonElement(construireCorpsValhalla(valideFerme)).jsonObject["locations"]!!.jsonArray
        assertEquals(26, locations.size)

        // 26 points manuels : rejeté
        val vingtSix = vingtCinq + WaypointRoutage(GeometrieGps.deplacer(paris, 3000.0, 45.0), manuel = true)
        var rejete = false
        try {
            construireCorpsValhalla(vingtSix)
        } catch (e: RouteurBoucle.Erreur) {
            rejete = "25" in e.message.orEmpty()
        }
        assertTrue("Plus de 25 points manuels doit être rejeté", rejete)

        // Moins de 2 points : rejeté
        var tropCourt = false
        try {
            construireCorpsValhalla(listOf(WaypointRoutage(paris, manuel = true)))
        } catch (_: RouteurBoucle.Erreur) {
            tropCourt = true
        }
        assertTrue(tropCourt)
    }

    // ─── RouteurBoucle.calculerItinerairePoints ─────────────────────────────────────────────────

    @Test
    fun `calculerItinerairePoints gere itineraire ouvert, ferme en boucle et rallonge sans perdre de point`() = runBlocking {
        val p1 = GeometrieGps.deplacer(paris, 500.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 500.0, 90.0)
        val p3 = GeometrieGps.deplacer(p2, 500.0, 180.0)
        val points = listOf(paris, p1, p2, p3)

        // 1. Ouvert direct : tous les points sont manuels dans l'ordre
        var recuOuvert: List<WaypointRoutage> = emptyList()
        RouteurBoucle.calculerItinerairePointsAvecFournisseurs(
            points = points,
            fermerEnBoucle = false,
            calculerValhalla = { wps ->
                recuOuvert = wps
                ParcoursBoucle(wps.first().point, wps.map { it.point }, emptyList(), 1_900, "OpenStreetMap (Valhalla)")
            },
        )
        assertEquals(points, recuOuvert.map { it.point })
        assertTrue(recuOuvert.all { it.manuel })

        // 2. Fermé en boucle direct : revient au départ après le dernier point
        var recuFerme: List<WaypointRoutage> = emptyList()
        RouteurBoucle.calculerItinerairePointsAvecFournisseurs(
            points = points,
            fermerEnBoucle = true,
            calculerValhalla = { wps ->
                recuFerme = wps
                ParcoursBoucle(wps.first().point, wps.map { it.point }, emptyList(), 2_500, "OpenStreetMap (Valhalla)")
            },
        )
        assertEquals(points + paris, recuFerme.map { it.point })
        assertTrue(recuFerme.take(4).all { it.manuel })
        assertFalse(recuFerme.last().manuel)

        // 3. Ouvert avec rallonge : conserve tous les points saisis en manuel + détour auto sur le dernier tronçon
        var recuRallonge: List<WaypointRoutage> = emptyList()
        RouteurBoucle.calculerItinerairePointsAvecFournisseurs(
            points = points,
            fermerEnBoucle = false,
            rallongeMetres = 1_500,
            distanceDirecteMetres = 1_900,
            calculerValhalla = { wps ->
                recuRallonge = wps
                ParcoursBoucle(wps.first().point, wps.map { it.point }, emptyList(), 3_400, "OpenStreetMap (Valhalla)")
            },
        )
        assertTrue("La rallonge doit insérer des waypoints de détour", recuRallonge.size > points.size)
        // Les 3 premiers points et le dernier sont les points manuels d'origine
        assertEquals(points.dropLast(1), recuRallonge.take(3).map { it.point })
        assertTrue(recuRallonge.take(3).all { it.manuel })
        assertEquals(p3, recuRallonge.last().point)
        assertTrue(recuRallonge.last().manuel)
        // Les points de détour insérés entre p2 et p3 sont automatiques (radius 120 m)
        val detours = recuRallonge.subList(3, recuRallonge.lastIndex)
        assertTrue(detours.isNotEmpty() && detours.all { !it.manuel })

        // 4. Fermé en boucle avec rallonge : conserve tous les points saisis en manuel + détour auto sur le retour
        var recuBoucleRallonge: List<WaypointRoutage> = emptyList()
        RouteurBoucle.calculerItinerairePointsAvecFournisseurs(
            points = points,
            fermerEnBoucle = true,
            rallongeMetres = 1_500,
            distanceDirecteMetres = 2_500,
            calculerValhalla = { wps ->
                recuBoucleRallonge = wps
                ParcoursBoucle(wps.first().point, wps.map { it.point }, emptyList(), 4_000, "OpenStreetMap (Valhalla)")
            },
        )
        assertEquals(points, recuBoucleRallonge.take(4).map { it.point })
        assertTrue(recuBoucleRallonge.take(4).all { it.manuel })
        assertEquals(paris, recuBoucleRallonge.last().point)
        assertTrue(recuBoucleRallonge.size > points.size + 1)
        assertTrue(recuBoucleRallonge.drop(4).all { !it.manuel })
    }

    @Test
    fun `calculerItinerairePoints enchaine ORS vers Valhalla vers OSRM et rejette depassement 25 points`() = runBlocking {
        val p1 = GeometrieGps.deplacer(paris, 400.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 400.0, 90.0)
        val ordre = mutableListOf<String>()

        val res = RouteurBoucle.calculerItinerairePointsAvecFournisseurs(
            points = listOf(paris, p1, p2),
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
                ParcoursBoucle(wps.first().point, wps.map { it.point }, emptyList(), 1_100, "OpenStreetMap (OSRM)")
            },
        )
        assertEquals(listOf("ORS", "Valhalla", "OSRM"), ordre)
        assertEquals("OpenStreetMap (OSRM)", res.source)

        // > 25 points rejeté avant tout appel réseau
        val tropDePoints = List(26) { i -> GeometrieGps.deplacer(paris, i * 100.0, 0.0) }
        var rejete = false
        try {
            RouteurBoucle.calculerItinerairePointsAvecFournisseurs(
                points = tropDePoints,
                calculerValhalla = { error("Ne doit pas appeler Valhalla") },
            )
        } catch (_: RouteurBoucle.Erreur) {
            rejete = true
        }
        assertTrue(rejete)

        // CancellationException propagée
        val jobAnnule = Job().apply { cancel() }
        var annule = false
        try {
            withContext(jobAnnule) {
                RouteurBoucle.calculerItinerairePoints(listOf(paris, p1, p2))
            }
        } catch (_: CancellationException) {
            annule = true
        }
        assertTrue(annule)
    }

    // ─── RouteurBoucle.genererBoucle : anti-répétition, anti-aller-retour, pointsPassage ────────

    @Test
    fun `genererBoucle ecarte un aller retour et une boucle deja vue pour choisir la meilleure boucle`() = runBlocking {
        val boucleDejaVue = bouclePropre(paris, rayonMetres = 480.0, capDepart = 0.0)
        val allerRetourTrace = allerRetour(paris, longueurAllerMetres = 1_500.0, cap = 135.0)
        val boucleNeuve = bouclePropre(paris, rayonMetres = 480.0, capDepart = 270.0)

        var essai = 0
        val choisie = RouteurBoucle.genererBoucleAvecFournisseurs(
            depart = paris,
            distanceCibleMetres = 3_000.0,
            indexCap = 0,
            tracesDejaVues = listOf(boucleDejaVue),
            calculerValhalla = {
                essai++
                when (essai) {
                    // Essai 1 : recouvre complètement une boucle déjà vue
                    1 -> ParcoursBoucle(paris, boucleDejaVue, emptyList(), 3_000, "Valhalla-vu")
                    // Essai 2 : aller-retour (fort auto-chevauchement)
                    2 -> ParcoursBoucle(paris, allerRetourTrace, emptyList(), 3_000, "Valhalla-aller-retour")
                    // Essai 3 : boucle propre et inédite
                    else -> ParcoursBoucle(paris, boucleNeuve, emptyList(), 3_000, "Valhalla-neuve")
                }
            },
        )
        assertEquals(3, essai)
        assertEquals("Valhalla-neuve", choisie.source)
    }

    @Test
    fun `genererBoucle sarrete des le premier essai si la boucle est deja propre et nouvelle`() = runBlocking {
        val boucleNeuve = bouclePropre(paris, rayonMetres = 480.0, capDepart = 90.0)
        var appels = 0
        val choisie = RouteurBoucle.genererBoucleAvecFournisseurs(
            depart = paris,
            distanceCibleMetres = 3_000.0,
            tracesDejaVues = listOf(bouclePropre(paris, rayonMetres = 480.0, capDepart = 270.0)),
            calculerValhalla = {
                appels++
                ParcoursBoucle(paris, boucleNeuve, emptyList(), 3_050, "Valhalla-1")
            },
        )
        assertEquals(1, appels)
        assertEquals("Valhalla-1", choisie.source)
    }

    @Test
    fun `genererBoucle avec pointsPassage passe par tous les points en manuel et ignore round_trip ORS`() = runBlocking {
        val p1 = GeometrieGps.deplacer(paris, 400.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 400.0, 90.0)
        var roundTripAppele = false
        val appelsOrs = mutableListOf<List<WaypointRoutage>>()

        RouteurBoucle.genererBoucleAvecFournisseurs(
            depart = paris,
            distanceCibleMetres = 3_000.0,
            cleOrs = "cle-ors-test",
            pointsPassage = listOf(p1, p2),
            calculerOrsRoundTrip = { _, _, _, _ ->
                roundTripAppele = true
                error("round_trip ne doit pas être utilisé quand pointsPassage est non vide")
            },
            calculerOrs = { wps, _ ->
                appelsOrs += wps
                ParcoursBoucle(paris, bouclePropre(paris, 480.0, 45.0), emptyList(), 3_000, "OpenRouteService")
            },
        )
        assertFalse(roundTripAppele)
        assertTrue(appelsOrs.isNotEmpty())
        val premier = appelsOrs.first()
        // Départ + p1 + p2 en manuel, suivis du détour retour automatique jusqu'au départ
        assertEquals(listOf(paris, p1, p2), premier.take(3).map { it.point })
        assertTrue(premier.take(3).all { it.manuel })
        assertEquals(paris, premier.last().point)
        assertTrue(premier.size > 4)
        assertTrue(premier.drop(3).all { !it.manuel })
    }

    @Test
    fun `genererBoucle calibre finement la distance a 100 m pres sur une grande boucle`() = runBlocking {
        // Simule un réseau piéton plus direct (facteur 1,05 au lieu de 1,32) sur une cible de 8 000 m :
        // sans calibrage fin, l'écart serait > 1 500 m ; le calibrage multi-passes doit converger <= 100 m.
        val boucle = RouteurBoucle.genererBoucleAvecFournisseurs(
            depart = paris,
            distanceCibleMetres = 8_000.0,
            capDegres = 0.0,
            sensHoraire = true,
            calculerValhalla = { wps ->
                val pts = wps.map { it.point }
                val dist = (GeometrieGps.longueurTraceMetres(pts) * 1.05).toInt()
                ParcoursBoucle(paris, pts, emptyList(), dist, "Valhalla-calibre")
            },
        )
        assertTrue(
            "Boucle attendue ~8000 m (±100 m), obtenue ${boucle.distanceTotaleMetres} m",
            kotlin.math.abs(boucle.distanceTotaleMetres - 8_000) <= 100,
        )
    }

    // ─── Carte : pastilles numérotées 1, 2, 3… par-dessus le tracé ─────────────────────────────

    @Test
    fun `controleur carte affiche des pastilles numerotees au dessus du trace tout en gardant depart arrivee et coureur`() {
        val mapView = MapView(appli)
        val controleur = ControleurCarte(mapView)

        val p1 = GeometrieGps.deplacer(paris, 400.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 400.0, 90.0)
        val p3 = GeometrieGps.deplacer(p2, 400.0, 180.0)
        val arrivee = GeometrieGps.deplacer(paris, 1_500.0, 45.0)
        val trajet = ParcoursBoucle(paris, listOf(paris, p1, p2, p3, arrivee), emptyList(), 2_200)

        // Vérifie que PastilleNumeroteeDrawable se dessine proprement sur Canvas (1 et 2 chiffres)
        val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val d1 = pastilleNumeroteeDrawable(1, 0xFF3A3238.toInt(), 0xFFFBF7F0.toInt(), 0xFFFFFDF8.toInt())
        d1.setBounds(0, 0, d1.intrinsicWidth, d1.intrinsicHeight)
        d1.draw(canvas)
        val d12 = pastilleNumeroteeDrawable(12, 0xFF3A3238.toInt(), 0xFFFBF7F0.toInt(), 0xFFFFFDF8.toInt())
        d12.setBounds(0, 0, d12.intrinsicWidth, d12.intrinsicHeight)
        d12.draw(canvas)
        assertEquals(1, d1.numero)
        assertEquals(12, d12.numero)
        bmp.recycle()

        // 1. Tracé ouvert (Départ + Arrivée) + position coureur + 3 points intermédiaires (et 1 point invalide filtré)
        assertTrue(controleur.mettreAJourTrace(trajet, 1, 2, 3, suivrePosition = true, couleurArrivee = 9))
        assertTrue(controleur.mettreAJourPosition(paris, aUnParcours = true, suivrePosition = true, 4, 2))
        val coureur = mapView.overlays.last()

        assertTrue(
            controleur.mettreAJourPointsPassage(
                pointsPassage = listOf(p1, p2, PointGps(Double.NaN, 2.0), p3),
                couleurFond = 10,
                couleurHalo = 2,
                couleurTexte = 11,
            ),
        )
        // Appel identique -> no-op
        assertFalse(
            controleur.mettreAJourPointsPassage(
                pointsPassage = listOf(p1, p2, p3),
                couleurFond = 10,
                couleurHalo = 2,
                couleurTexte = 11,
            ),
        )

        val marqueurs = mapView.overlays.filterIsInstance<Marker>()
        assertEquals(5, marqueurs.size) // Départ + Arrivée + Point 1 + Point 2 + Point 3
        val idxDepart = mapView.overlays.indexOfFirst { it is Marker && it.title == ControleurCarte.TITRE_DEPART }
        val idxArrivee = mapView.overlays.indexOfFirst { it is Marker && it.title == ControleurCarte.TITRE_ARRIVEE }
        val idxP1 = mapView.overlays.indexOfFirst { it is Marker && it.title == ControleurCarte.titrePointPassage(1) }
        val idxP2 = mapView.overlays.indexOfFirst { it is Marker && it.title == ControleurCarte.titrePointPassage(2) }
        val idxP3 = mapView.overlays.indexOfFirst { it is Marker && it.title == ControleurCarte.titrePointPassage(3) }

        assertTrue("Départ et Arrivée doivent rester distincts", idxDepart >= 0 && idxArrivee >= 0)
        assertTrue("Les pastilles numérotées doivent s'afficher par-dessus le tracé", idxP1 > idxArrivee && idxP2 > idxP1 && idxP3 > idxP2)
        assertSame("Le point coureur reste toujours tout en haut", coureur, mapView.overlays.last())

        val numeros = listOf(idxP1, idxP2, idxP3).map { (mapView.overlays[it] as Marker).icon as PastilleNumeroteeDrawable }.map { it.numero }
        assertEquals(listOf(1, 2, 3), numeros)

        // 2. Recalcul du tracé (boucle fermée) : les pastilles numérotées restent par-dessus et le coureur reste au sommet
        val boucle = ParcoursBoucle(paris, listOf(paris, p1, p2, p3, paris), emptyList(), 1_900)
        assertTrue(controleur.mettreAJourTrace(boucle, 1, 2, 3, suivrePosition = true, couleurArrivee = 9))
        val idxDepartBoucle = mapView.overlays.indexOfFirst { it is Marker && it.title == ControleurCarte.TITRE_DEPART_ARRIVEE }
        val idxP1Apres = mapView.overlays.indexOfFirst { it is Marker && it.title == ControleurCarte.titrePointPassage(1) }
        assertTrue(idxDepartBoucle >= 0 && idxP1Apres > idxDepartBoucle)
        assertSame(coureur, mapView.overlays.last())

        // 3. Effacement des points de passage
        assertTrue(controleur.mettreAJourPointsPassage(emptyList(), 10, 2, 11))
        assertEquals(1, mapView.overlays.filterIsInstance<Marker>().size)
    }

    // ─── Recalcul hors-parcours respectueux de la suite de l'itinéraire ────────────────────────

    @Test
    fun `echantillonnerSuiteParcours rejoint la suite du parcours devant le coureur sans couper vers la fin`() {
        val b = GeometrieGps.deplacer(paris, 500.0, 0.0)
        val c = GeometrieGps.deplacer(b, 500.0, 90.0)
        val d = GeometrieGps.deplacer(c, 500.0, 180.0)
        val boucle = ParcoursBoucle(paris, listOf(paris, b, c, d, paris), emptyList(), 2_000)

        // 1. Hors parcours dès le début (100 m à l'ouest du départ) : doit suivre la boucle, pas rentrer direct à paris
        val horsDebut = GeometrieGps.deplacer(paris, 100.0, 270.0)
        val suiteDebut = echantillonnerSuiteParcours(horsDebut, boucle, destination = paris, avancementMinMetres = 0.0)
        assertEquals(horsDebut, suiteDebut.first())
        assertEquals(paris, suiteDebut.last())
        assertTrue("Doit échantillonner plusieurs points le long de la boucle (reçu ${suiteDebut.size})", suiteDebut.size >= 5)
        // Doit contenir au moins un point vers la partie éloignée de la boucle (nord-est)
        assertTrue(suiteDebut.any { GeometrieGps.distanceMetres(it, c) < 250.0 })

        // 2. Hors parcours à mi-boucle (~1000 m, près de C) : ne doit pas revenir en arrière vers B, mais suivre C->D->paris
        val horsMilieu = GeometrieGps.deplacer(c, 80.0, 45.0)
        val suiteMilieu = echantillonnerSuiteParcours(horsMilieu, boucle, destination = paris, avancementMinMetres = 980.0)
        assertEquals(horsMilieu, suiteMilieu.first())
        assertEquals(paris, suiteMilieu.last())
        assertTrue("Doit échantillonner la fin de boucle C->D->paris", suiteMilieu.size >= 3)
        // Aucun point ne doit se trouver près de B (qui est derrière le coureur)
        assertTrue(suiteMilieu.drop(1).dropLast(1).none { GeometrieGps.distanceMetres(it, b) < 200.0 })
        // Au moins un point doit passer près du tronçon D
        assertTrue(suiteMilieu.any { GeometrieGps.distanceMetres(it, d) < 250.0 })

        // 3. Très proche de l'arrivée (< 150 m restants) : rentre directement à destination
        val presFin = GeometrieGps.deplacer(paris, 90.0, 90.0)
        val suiteFin = echantillonnerSuiteParcours(presFin, boucle, destination = paris, avancementMinMetres = 1_900.0)
        assertEquals(listOf(presFin, paris), suiteFin)
    }

    @Test
    fun `recalculerSuiteParcours et SortieGpsControleur transmettent les points restants et lavancement`() = runBlocking {
        val p1 = GeometrieGps.deplacer(paris, 400.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 400.0, 90.0)
        val arrivee = GeometrieGps.deplacer(p2, 400.0, 180.0)
        val parcours = ParcoursBoucle(
            depart = paris,
            points = listOf(paris, p1, p2, arrivee),
            distanceTotaleMetres = 1_200,
            instructions = listOf(
                InstructionGps(DirectionVirage.DEPART, "Rue 1", paris, 0.0),
                InstructionGps(DirectionVirage.DROITE, "Rue 2", p1, 400.0),
                InstructionGps(DirectionVirage.ARRIVEE, "Rue 3", arrivee, 1_200.0),
            ),
        )

        // 1. Vérification directe de recalculerSuiteParcoursAvecFournisseurs (chaîne ORS -> Valhalla -> OSRM)
        val horsTrace = GeometrieGps.deplacer(paris, 120.0, 270.0)
        val ordre = mutableListOf<String>()
        var wpsRecus: List<WaypointRoutage> = emptyList()
        val recalcule = RouteurBoucle.recalculerSuiteParcoursAvecFournisseurs(
            position = horsTrace,
            parcoursActif = parcours,
            destination = arrivee,
            avancementParcoursMetres = 50.0,
            cleOrs = "cle-test",
            calculerOrs = { _, _ ->
                ordre += "ORS"
                throw IOException("ORS ko")
            },
            calculerValhalla = { wps ->
                ordre += "Valhalla"
                wpsRecus = wps
                ParcoursBoucle(horsTrace, wps.map { it.point }, emptyList(), 1_300, "OpenStreetMap (Valhalla)")
            },
            calculerOsrm = { error("OSRM non attendu") },
        )
        assertEquals(listOf("ORS", "Valhalla"), ordre)
        assertEquals(horsTrace, wpsRecus.first().point)
        assertEquals(arrivee, wpsRecus.last().point)
        assertTrue("Doit passer par la suite du tracé et non couper directement vers l'arrivée", wpsRecus.size >= 4)
        assertTrue(wpsRecus.all { it.manuel })

        // 2. Intégration dans SortieGpsControleur : hors-parcours appelle recalculerSuite avec avancement réel
        val seance = Seance(
            id = "lot2-recalcul",
            nom = "Test recalcul suite",
            corps = listOf(Etape(dureeSecondes = 900, allure = Allure.FOOTING)),
        )
        val programme = Programme(seance.miseAPlat())
        val reprise = RepriseSortie(
            seance = seance,
            departElapsedMs = SystemClock.elapsedRealtime() - 30_000L,
            debutEpochMs = 1_765_000_000_000L,
            parcours = parcours,
        )
        val guidage = GuidageGps(parcours)
        val active = creerSortieActive(reprise, programme, guidage)
        val flux = MutableSharedFlow<MesureGps>(extraBufferCapacity = 16)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val pm = appli.getSystemService(PowerManager::class.java)!!

        var avancementRecu = -1.0
        var parcoursRecu: ParcoursBoucle? = null
        var destinationRecue: PointGps? = null

        val controleur = SortieGpsControleur(
            context = appli,
            scope = scope,
            reglages = appli.reglages,
            powerManager = pm,
            estActive = { it === active },
            enAppel = { false },
            direSecondaire = {},
            reveiller = {},
            fluxGps = { flux },
            recalculerRetour = { _, _, _, _, _ -> error("recalculerRetour ne doit pas être appelé sur hors-parcours") },
            recalculerSuite = { _, pActif, dest, avancement, _ ->
                parcoursRecu = pActif
                destinationRecue = dest
                avancementRecu = avancement
                recalcule
            },
        )
        try {
            controleur.demarrer(active, guidage)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))

            // Le coureur avance de 160 m sur le tracé, puis s'écarte à l'ouest
            val t0 = SystemClock.elapsedRealtime()
            val a160m = GeometrieGps.deplacer(paris, 160.0, 0.0)
            val ecart = GeometrieGps.deplacer(a160m, 100.0, 270.0)
            assertTrue(flux.tryEmit(MesureGps(paris, 5f, t0)))
            assertTrue(flux.tryEmit(MesureGps(GeometrieGps.deplacer(paris, 80.0, 0.0), 5f, t0 + 25_000L)))
            assertTrue(flux.tryEmit(MesureGps(a160m, 5f, t0 + 50_000L)))
            assertTrue(flux.tryEmit(MesureGps(ecart, 5f, t0 + 80_000L)))
            assertTrue(flux.tryEmit(MesureGps(ecart, 5f, t0 + 80_000L + GuidageGps.DELAI_HORS_PARCOURS_MS + 1_000L)))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))

            assertEquals(parcours, parcoursRecu)
            assertEquals(arrivee, destinationRecue)
            assertTrue("L'avancement transmis doit refléter la progression (~160 m, reçu $avancementRecu)", avancementRecu in 120.0..200.0)
            assertEquals(recalcule, active.parcoursActif)
        } finally {
            controleur.arreter()
            scope.cancel()
        }
    }
}
