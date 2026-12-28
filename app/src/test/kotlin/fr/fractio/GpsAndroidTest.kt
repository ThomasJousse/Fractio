package fr.fractio

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Looper
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.BoucleFavorite
import fr.fractio.core.BouclesFavorites
import fr.fractio.core.CapCardinal
import fr.fractio.core.Catalogue
import fr.fractio.core.DirectionVirage
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Sortie
import fr.fractio.core.StatsSortie
import fr.fractio.gps.CACHE_TUILES_MAX_OCTETS
import fr.fractio.gps.CACHE_TUILES_TRIM_OCTETS
import fr.fractio.gps.ControleurCarte
import fr.fractio.gps.PartageGpx
import fr.fractio.gps.RouteurBoucle
import fr.fractio.gps.configurerOsmdroid
import fr.fractio.gps.lireFluxBorne
import fr.fractio.ui.DepartBoucleViewModel
import fr.fractio.ui.RequeteBoucle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.config.Configuration
import org.osmdroid.views.MapView
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.time.Duration

/** Tests d'intégration Android pour le routeur (Valhalla/OSRM/ORS), les réglages GPS et la sauvegarde. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class GpsAndroidTest {

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()
    private val paris = PointGps(48.8566, 2.3522)

    @Test
    fun `parsing reponse valhalla`() {
        // Polyligne6 simple : deux points proches
        val json = """
            {
              "trip": {
                "legs": [
                  {
                    "shape": "g~zhzA}g{qC??_ibE_ibE",
                    "maneuvers": [
                      {"type": 1, "begin_shape_index": 0, "street_names": ["Rue de Rivoli"]},
                      {"type": 10, "begin_shape_index": 1, "street_names": ["Rue Victor Hugo"]},
                      {"type": 26, "begin_shape_index": 2, "street_names": ["Avenue Pasteur"], "roundabout_exit_count": 2},
                      {"type": 4, "begin_shape_index": 2}
                    ]
                  }
                ]
              }
            }
        """.trimIndent()
        val p = RouteurBoucle.parserValhalla(json, paris)
        assertTrue(p.points.size >= 2)
        assertEquals("OpenStreetMap (Valhalla)", p.source)
        assertTrue(p.instructions.any { it.direction == DirectionVirage.DROITE && it.nomRue == "Rue Victor Hugo" })
        assertTrue(p.instructions.any { it.direction == DirectionVirage.ROND_POINT && it.sortieRondPoint == 2 })
        assertTrue(p.instructions.any { it.direction == DirectionVirage.ARRIVEE })
    }

    @Test
    fun `parsing reponse osrm`() {
        val json = """
            {
              "routes": [
                {
                  "distance": 2450.0,
                  "geometry": "_p~iF~ps|U_ulLnnqC_mqNvxq`@",
                  "legs": [
                    {
                      "steps": [
                        {"distance": 300.0, "name": "Rue A", "maneuver": {"type": "depart", "location": [2.35, 48.85]}},
                        {"distance": 800.0, "name": "Rue des Lilas", "maneuver": {"type": "turn", "modifier": "left", "location": [2.36, 48.86]}},
                        {"distance": 0.0, "name": "Rue A", "maneuver": {"type": "arrive", "location": [2.35, 48.85]}}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val p = RouteurBoucle.parserOsrm(json, paris)
        assertEquals(2450, p.distanceTotaleMetres)
        assertEquals("OpenStreetMap (OSRM)", p.source)
        assertTrue(p.instructions.any { it.direction == DirectionVirage.GAUCHE && it.nomRue == "Rue des Lilas" })
        assertTrue(p.instructions.any { it.direction == DirectionVirage.ARRIVEE })
    }

    @Test
    fun `parsing reponse openrouteservice`() {
        val json = """
            {
              "routes": [
                {
                  "summary": {"distance": 3120.4},
                  "geometry": "_p~iF~ps|U_ulLnnqC_mqNvxq`@",
                  "segments": [
                    {
                      "steps": [
                        {"type": 11, "name": "Rue de Départ", "way_points": [0, 1]},
                        {"type": 1, "name": "Boulevard Voltaire", "way_points": [1, 2]},
                        {"type": 10, "name": "-", "way_points": [2, 2]}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val p = RouteurBoucle.parserOrs(json, paris)
        assertEquals(3120, p.distanceTotaleMetres)
        assertEquals("OpenRouteService", p.source)
        assertTrue(p.instructions.any { it.direction == DirectionVirage.DROITE && it.nomRue == "Boulevard Voltaire" })
        assertTrue(p.instructions.any { it.direction == DirectionVirage.ARRIVEE && it.nomRue.isEmpty() })
    }

    @Test
    fun `reglages gps, distance au journal et sauvegarde aller-retour`() = runBlocking {
        appli.reglages.changerVitesse(Allure.FOOTING, 9.0)
        assertEquals(9.0, appli.reglages.profilVitesses.value.vitesseKmh(Allure.FOOTING), 0.01)

        appli.reglages.enregistrerDomicile(paris)
        assertEquals(paris, appli.reglages.domicile.value)

        appli.depot.ajouterSortie(
            Sortie(
                debutEpochMs = 1_766_000_000_000L,
                nomSeance = "Sortie GPS",
                terminee = true,
                dureeSecondes = 1500,
                distanceMetres = 3420,
            ),
        )
        val journal = appli.depot.journal.first()
        val sortie = journal.firstOrNull { it.nomSeance == "Sortie GPS" }
        assertNotNull(sortie)
        assertEquals(3420, sortie!!.distanceMetres)

        // Export puis réinitialisation puis import : vitesses et distance restaurées
        val json = appli.depot.exporter(appli.reglages)
        appli.reglages.changerVitesse(Allure.FOOTING, 7.0)
        appli.depot.importer(json, appli.reglages)
        assertEquals(9.0, appli.reglages.profilVitesses.value.vitesseKmh(Allure.FOOTING), 0.01)
    }

    @Test
    fun `controleur carte ne reconstruit pas le trace quand seule la position change`() {
        val mapView = MapView(appli)
        val controleur = ControleurCarte(mapView)
        val p1 = GeometrieGps.deplacer(paris, 300.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 300.0, 90.0)
        val parcours1 = ParcoursBoucle(paris, listOf(paris, p1, p2, paris), emptyList(), 900)
        val parcours2 = ParcoursBoucle(paris, listOf(paris, p2, p1, paris), emptyList(), 950)

        assertTrue(controleur.mettreAJourTrace(parcours1, 1, 2, 3, suivrePosition = true))
        assertTrue(controleur.mettreAJourPosition(paris, aUnParcours = true, suivrePosition = true, 4, 2))
        assertEquals(1, controleur.reconstructionsTrace)
        assertEquals(1, controleur.misesAJourPosition)
        assertEquals(5, mapView.overlays.size)
        val overlayCoureurInitial = mapView.overlays.last()

        // Tick identique (ex. rafraîchissement chrono 250 ms) : zéro travail
        assertFalse(controleur.mettreAJourTrace(parcours1, 1, 2, 3, suivrePosition = true))
        assertFalse(controleur.mettreAJourPosition(paris, aUnParcours = true, suivrePosition = true, 4, 2))
        assertEquals(1, controleur.reconstructionsTrace)
        assertEquals(1, controleur.misesAJourPosition)

        // Déplacements GPS successifs : seul le point coureur est déplacé sur place
        repeat(5) { i ->
            val pos = GeometrieGps.deplacer(paris, (i + 1) * 15.0, 0.0)
            assertFalse(controleur.mettreAJourTrace(parcours1, 1, 2, 3, suivrePosition = true))
            assertTrue(controleur.mettreAJourPosition(pos, aUnParcours = true, suivrePosition = true, 4, 2))
        }
        assertEquals(1, controleur.reconstructionsTrace)
        assertEquals(6, controleur.misesAJourPosition)
        assertEquals(5, mapView.overlays.size)
        assertSame(overlayCoureurInitial, mapView.overlays.last())

        // Recalcul d'un nouveau parcours : tracé reconstruit, point coureur conservé au-dessus
        assertTrue(controleur.mettreAJourTrace(parcours2, 1, 2, 3, suivrePosition = true))
        assertEquals(2, controleur.reconstructionsTrace)
        assertEquals(5, mapView.overlays.size)
        assertSame(overlayCoureurInitial, mapView.overlays.last())
    }

    @Test
    fun `routeur propage CancellationException sans tenter les replis reseau`() = runBlocking {
        val jobAnnule = Job().apply { cancel() }
        var annuleeGeneration = false
        try {
            withContext(jobAnnule) {
                RouteurBoucle.genererBoucle(paris, 3000.0, indexCap = 0, cleOrs = "cle-factice")
            }
        } catch (_: CancellationException) {
            annuleeGeneration = true
        }
        assertTrue(annuleeGeneration)

        var annuleeRecalcul = false
        try {
            withContext(jobAnnule) {
                RouteurBoucle.recalculerRetour(paris, paris, 1500.0, 0.0, cleOrs = "cle-factice")
            }
        } catch (_: CancellationException) {
            annuleeRecalcul = true
        }
        assertTrue(annuleeRecalcul)
    }

    @Test
    fun `lireFluxBorne plafonne la taille des reponses http de routage`() {
        val valide = "{\"routes\":[]}"
        assertEquals(valide, lireFluxBorne(ByteArrayInputStream(valide.toByteArray()), tailleMaxOctets = 64))

        val tropGrand = ByteArray(128) { 'x'.code.toByte() }
        var rejetee = false
        try {
            lireFluxBorne(ByteArrayInputStream(tropGrand), tailleMaxOctets = 64)
        } catch (e: RouteurBoucle.Erreur) {
            rejetee = e.message == "Réponse du service d'itinéraire trop volumineuse."
        }
        assertTrue("Une réponse routage dépassant le plafond doit être rejetée", rejetee)
    }

    @Test
    fun `configuration osmdroid plafonne explicitement le cache disque`() {
        configurerOsmdroid(appli)
        val cfg = Configuration.getInstance()
        assertEquals(CACHE_TUILES_MAX_OCTETS, cfg.tileFileSystemCacheMaxBytes)
        assertEquals(CACHE_TUILES_TRIM_OCTETS, cfg.tileFileSystemCacheTrimBytes)
        assertTrue(cfg.tileFileSystemCacheTrimBytes < cfg.tileFileSystemCacheMaxBytes)
    }

    /** Attend qu'une condition asynchrone (Room + coroutines) devienne vraie (jusqu'à 5 s). */
    private fun attendreCondition(maxMs: Long = 5_000L, condition: () -> Boolean) {
        val limiteNs = System.nanoTime() + maxMs * 1_000_000L
        while (System.nanoTime() < limiteNs) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            if (condition()) return
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
    }

    @Test
    fun `departBoucleViewModel charge la boucle et annule la requete precedente sur double appui`() {
        val seanceId = Catalogue.circuits.first().seance.id
        val premiereRequete = CompletableDeferred<ParcoursBoucle>()
        val deuxiemeRequete = CompletableDeferred<ParcoursBoucle>()
        var appels = 0
        var premiereAnnulee = false

        val boucle1 = ParcoursBoucle(paris, listOf(paris, GeometrieGps.deplacer(paris, 500.0, 0.0), paris), emptyList(), 1000)
        val boucle2 = ParcoursBoucle(paris, listOf(paris, GeometrieGps.deplacer(paris, 700.0, 90.0), paris), emptyList(), 1400)

        val vm = DepartBoucleViewModel(
            appli = appli,
            seanceId = seanceId,
            permissionInitiale = true,
            debounceAjustementMs = 0L,
            lirePositionGps = { paris },
            genererBoucle = { _ ->
                val numero = ++appels
                if (numero == 1) {
                    try {
                        premiereRequete.await()
                    } catch (e: CancellationException) {
                        premiereAnnulee = true
                        throw e
                    }
                } else {
                    deuxiemeRequete.await()
                }
            },
        )

        attendreCondition { appels >= 1 }
        assertEquals(1, appels)
        assertNotNull(vm.etat.value.chargement)

        // Appui sur « Autre boucle » pendant que la 1re requête est en cours
        vm.calculerBoucle(nouveauCap = true)
        attendreCondition { appels >= 2 && premiereAnnulee }
        assertTrue(premiereAnnulee)
        assertEquals(2, appels)

        premiereRequete.complete(boucle1)
        deuxiemeRequete.complete(boucle2)
        attendreCondition { vm.etat.value.parcours != null }

        assertEquals(boucle2, vm.etat.value.parcours)
        assertNull(vm.etat.value.chargement)
        assertNull(vm.etat.value.erreur)
    }

    @Test
    fun `departBoucleViewModel pilote cap cardinal, sens et distance cible par pas de 500 m`() {
        val seanceId = Catalogue.circuits.first().seance.id
        val requetes = mutableListOf<RequeteBoucle>()

        fun attendreRequetes(nb: Int) = attendreCondition { requetes.size >= nb }

        val vm = DepartBoucleViewModel(
            appli = appli,
            seanceId = seanceId,
            permissionInitiale = true,
            debounceAjustementMs = 0L,
            lirePositionGps = { paris },
            genererBoucle = { req ->
                requetes += req
                ParcoursBoucle(paris, listOf(paris, GeometrieGps.deplacer(paris, 500.0, req.capDegres ?: 0.0), paris), emptyList(), req.distanceCibleMetres.toInt())
            },
        )

        attendreRequetes(1)
        val distanceBase = vm.etat.value.distanceCibleMetres
        assertNull(vm.etat.value.capChoisi)
        assertNull(requetes.last().capDegres)

        // Choix du cap Est (90°)
        vm.choisirCap(CapCardinal.EST)
        attendreRequetes(2)
        assertEquals(CapCardinal.EST, vm.etat.value.capChoisi)
        assertEquals(90.0, requetes.last().capDegres!!, 0.01)

        // « Autre boucle » sur cap verrouillé explore une variante (+22° → 112°)
        vm.calculerBoucle(nouveauCap = true)
        attendreRequetes(3)
        assertEquals(CapCardinal.EST, vm.etat.value.capChoisi)
        assertEquals(112.0, requetes.last().capDegres!!, 0.01)

        // Inversion du sens horaire ↔ antihoraire
        val sensAvant = vm.etat.value.sensHoraire
        vm.inverserSens()
        attendreRequetes(4)
        assertEquals(!sensAvant, vm.etat.value.sensHoraire)
        assertEquals(!sensAvant, requetes.last().sensHoraire)

        // Ajustement distance +500 m puis −500 m
        vm.ajusterDistance(+GenerateurWaypoints.PAS_DISTANCE_BOUCLE_METRES)
        attendreRequetes(5)
        assertEquals(distanceBase + 500.0, vm.etat.value.distanceCibleMetres, 1.0)
        assertEquals(distanceBase + 500.0, requetes.last().distanceCibleMetres, 1.0)

        // Réduction répétée : ne descend jamais sous la borne minimale (600 m)
        repeat(20) { vm.ajusterDistance(-GenerateurWaypoints.PAS_DISTANCE_BOUCLE_METRES) }
        attendreRequetes(6)
        assertEquals(GenerateurWaypoints.DISTANCE_BOUCLE_MIN_METRES, vm.etat.value.distanceCibleMetres, 1.0)
        assertFalse(vm.etat.value.peutReduireDistance)
        assertTrue(vm.etat.value.peutAugmenterDistance)

        // Relâcher le cap Est en recliquant dessus repasse en mode libre
        vm.choisirCap(CapCardinal.EST)
        attendreRequetes(7)
        assertNull(vm.etat.value.capChoisi)
        assertNull(requetes.last().capDegres)
    }

    @Test
    fun `boucles favorites se rejouent hors ligne sans reseau et survivent a export import`() = runBlocking {
        val p1 = GeometrieGps.deplacer(paris, 400.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 400.0, 90.0)
        val parcoursSauve = ParcoursBoucle(paris, listOf(paris, p1, p2, paris), emptyList(), 1350, "OpenStreetMap (Valhalla)")
        val favorite = BouclesFavorites.depuisParcours(parcoursSauve, "Tour du quartier", 1_766_000_000_000L)

        appli.depot.enregistrerBoucleFavorite(favorite)
        val favorites = appli.depot.bouclesFavorites.first { liste -> liste.any { it.id == favorite.id } }
        assertTrue(favorites.any { it.nom == "Tour du quartier" })

        // Simule un écran de départ totalement hors-ligne (le routeur échoue)
        val seanceId = Catalogue.circuits.first().seance.id
        val vm = DepartBoucleViewModel(
            appli = appli,
            seanceId = seanceId,
            permissionInitiale = true,
            debounceAjustementMs = 0L,
            lirePositionGps = { paris },
            genererBoucle = { throw IOException("Pas de réseau") },
        )

        attendreCondition { vm.etat.value.erreur != null && vm.etat.value.bouclesFavorites.any { it.id == favorite.id } }
        assertNotNull(vm.etat.value.erreur)
        assertNull(vm.etat.value.parcours)

        // Sélectionner la boucle favorite charge le tracé sans réseau et efface l'erreur
        vm.selectionnerBoucleFavorite(favorite)
        assertEquals(parcoursSauve, vm.etat.value.parcours)
        assertEquals(favorite.id, vm.etat.value.boucleFavoriteActiveId)
        assertNull(vm.etat.value.erreur)
        assertNull(vm.etat.value.chargement)

        // Sauvegarde JSON aller-retour
        val json = appli.depot.exporter(appli.reglages)
        appli.depot.supprimerBoucleFavorite(favorite.id)
        val apresSuppr = appli.depot.bouclesFavorites.first { liste -> liste.none { it.id == favorite.id } }
        assertFalse(apresSuppr.any { it.id == favorite.id })

        val resultat = appli.depot.importer(json, appli.reglages)
        assertTrue(resultat.bouclesFavoritesAjoutees.any { it.id == favorite.id })
        val restaurees = appli.depot.bouclesFavorites.first { liste -> liste.any { it.id == favorite.id } }
        assertTrue(restaurees.any { it.nom == "Tour du quartier" })
        appli.depot.supprimerBoucleFavorite(favorite.id)
    }

    @Test
    fun `partage gpx ecrit le fichier en cache et prepare un intent FileProvider valide`() {
        val p1 = GeometrieGps.deplacer(paris, 350.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 350.0, 90.0)
        val sortie = Sortie(
            debutEpochMs = 1_766_000_000_000L,
            nomSeance = "Sortie GPX",
            terminee = true,
            dureeSecondes = 900,
            distanceMetres = 1050,
            stats = StatsSortie(
                dureePrevueSecondes = 900,
                etapesTerminees = 2,
                etapesTotales = 2,
                trace = listOf(paris, p1, p2, paris),
            ),
        )

        val autorite = "${appli.packageName}.fichiers"
        val provider = appli.packageManager.resolveContentProvider(autorite, PackageManager.GET_META_DATA)
        assertNotNull("FileProvider doit être déclaré dans le manifeste", provider)
        assertFalse(provider!!.exported)
        assertTrue(provider.grantUriPermissions)
        assertEquals(R.xml.chemins_partage, provider.metaData?.getInt("android.support.FILE_PROVIDER_PATHS"))

        // AndroidX FileProvider 1.15 vérifie `rootPath + '/'`, ce qui échoue uniquement sous JVM Windows (`\`).
        val resoudreUri: (android.content.Context, String, File) -> Uri = if (File.separatorChar == '/') {
            FileProvider::getUriForFile
        } else {
            { _, auth, f -> Uri.parse("content://$auth/exports_gpx/${f.name}") }
        }
        val (fichier, chooser) = PartageGpx.preparerIntentPartage(appli, sortie, resoudreUri)
        assertTrue(fichier.exists())
        assertEquals(File(appli.cacheDir, "gpx").canonicalFile, fichier.parentFile?.canonicalFile)
        assertTrue(fichier.name.endsWith(".gpx"))
        val contenu = fichier.readText()
        assertTrue("<gpx version=\"1.1\"" in contenu)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)

        @Suppress("DEPRECATION")
        val envoi = if (Build.VERSION.SDK_INT >= 33) {
            chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            chooser.getParcelableExtra(Intent.EXTRA_INTENT)
        }
        assertNotNull(envoi)
        assertEquals(Intent.ACTION_SEND, envoi!!.action)
        assertEquals("application/gpx+xml", envoi.type)
        assertTrue((envoi.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        @Suppress("DEPRECATION")
        val uri = if (Build.VERSION.SDK_INT >= 33) {
            envoi.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            envoi.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        assertNotNull(uri)
        assertEquals("content", uri!!.scheme)
        assertEquals(autorite, uri.authority)
    }
}
