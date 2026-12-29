package fr.fractio

import android.Manifest
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.AnnoncesGps
import fr.fractio.core.DirectionVirage
import fr.fractio.core.Etape
import fr.fractio.core.GeometrieGps
import fr.fractio.core.GuidageGps
import fr.fractio.core.InstructionGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Programme
import fr.fractio.core.Seance
import fr.fractio.core.Sortie
import fr.fractio.core.miseAPlat
import fr.fractio.gps.MesureGps
import fr.fractio.sortie.RepriseSortie
import fr.fractio.sortie.SortieActive
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.sortie.SortieGpsControleur
import fr.fractio.sortie.SortieService
import fr.fractio.sortie.creerSortieActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.time.Duration

/** Tests unitaires et d'intégration dédiés au suivi GPS dans [SortieService] et [SortieGpsControleur]. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SortieGpsSuiviTest {

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()
    private val depart = PointGps(48.8566, 2.3522)

    @Before
    fun preparer() {
        appli.reglages.sortieEnCours = null
        appli.reglages.parcoursADemarrer = null
        SortieEnDirect.acquitter()
    }

    @After
    fun nettoyer() {
        appli.reglages.sortieEnCours = null
        appli.reglages.parcoursADemarrer = null
        SortieEnDirect.acquitter()
    }

    private fun parcoursSimple(distanceTotaleMetres: Int = 500): ParcoursBoucle {
        val p1 = GeometrieGps.deplacer(depart, 150.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 150.0, 90.0)
        val p3 = GeometrieGps.deplacer(p2, 200.0, 180.0)
        return ParcoursBoucle(
            depart = depart,
            points = listOf(depart, p1, p2, p3),
            distanceTotaleMetres = distanceTotaleMetres,
            instructions = listOf(
                InstructionGps(DirectionVirage.DEPART, "Rue du Départ", depart, 0.0),
                InstructionGps(DirectionVirage.DROITE, "Avenue du Parc", p1, 150.0),
                InstructionGps(DirectionVirage.ARRIVEE, "Rue du Départ", p3, distanceTotaleMetres.toDouble()),
            ),
        )
    }

    private fun creerActive(
        parcours: ParcoursBoucle,
        ecouleSeanceSecondes: Long = 20L,
        dureeSecondes: Int = 900,
    ): Pair<SortieActive, GuidageGps> {
        val seance = Seance(
            id = "gps-test-seance",
            nom = "Sortie GPS",
            corps = listOf(Etape(dureeSecondes = dureeSecondes, allure = Allure.FOOTING)),
        )
        val programme = Programme(seance.miseAPlat())
        val reprise = RepriseSortie(
            seance = seance,
            departElapsedMs = SystemClock.elapsedRealtime() - (10L + ecouleSeanceSecondes) * 1_000L,
            debutEpochMs = 1_765_000_000_000L,
            parcours = parcours,
        )
        val guidage = GuidageGps(parcours)
        return creerSortieActive(reprise, programme, guidage) to guidage
    }

    private fun viderMainLooper() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
    }

    @Test
    fun `suivi gps met a jour stats calibration reprise et annonce virage`() {
        val parcours = parcoursSimple()
        val (active, guidage) = creerActive(parcours, ecouleSeanceSecondes = 20L)
        val flux = MutableSharedFlow<MesureGps>(extraBufferCapacity = 16)
        val annonces = mutableListOf<String>()
        var reveils = 0
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val pm = appli.getSystemService(PowerManager::class.java)!!
        shadowOf(pm).turnScreenOn(true)

        val controleur = SortieGpsControleur(
            context = appli,
            scope = scope,
            reglages = appli.reglages,
            powerManager = pm,
            estActive = { it === active },
            enAppel = { false },
            direSecondaire = { annonces += it },
            reveiller = { reveils++ },
            fluxGps = { flux },
        )
        try {
            controleur.demarrer(active, guidage)
            viderMainLooper()

            val t0 = SystemClock.elapsedRealtime()
            val p1 = GeometrieGps.deplacer(depart, 40.0, 0.0)
            val p2 = GeometrieGps.deplacer(depart, 80.0, 0.0)
            val p3 = GeometrieGps.deplacer(depart, 120.0, 0.0)

            assertTrue(flux.tryEmit(MesureGps(depart, 6f, t0, altitudeMetres = 50.0)))
            viderMainLooper()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(14))
            assertTrue(flux.tryEmit(MesureGps(p1, 6f, SystemClock.elapsedRealtime(), altitudeMetres = 55.0)))
            viderMainLooper()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(14))
            assertTrue(flux.tryEmit(MesureGps(p2, 6f, SystemClock.elapsedRealtime(), altitudeMetres = 60.0)))
            viderMainLooper()
            // Avance l'horloge de > 15 s pour déclencher la sauvegarde périodique de la reprise.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(16))
            assertTrue(flux.tryEmit(MesureGps(p3, 6f, SystemClock.elapsedRealtime(), altitudeMetres = 62.0)))
            viderMainLooper()

            assertTrue("Distance parcourue attendue > 100 m (reçu ${active.stats.distanceParcourueMetres})", active.stats.distanceParcourueMetres > 100)
            assertTrue("Annonce de virage vers Avenue du Parc attendue (reçu $annonces)", annonces.any { "Avenue du Parc" in it })
            assertTrue("Le réveil de boucle doit être demandé écran allumé", reveils >= 4)
            assertNotNull("La reprise doit être sauvegardée après l'intervalle périodique", appli.reglages.sortieEnCours)
            assertTrue(
                "La calibration doit avoir enregistré des segments",
                active.calibration.exporterEtat().distanceParAllure.isNotEmpty(),
            )
        } finally {
            controleur.arreter()
            scope.cancel()
        }
    }

    @Test
    fun `suivi gps ignore les mesures si sortie inactive et coupe les annonces en appel`() {
        val parcours = parcoursSimple()
        val (active, guidage) = creerActive(parcours, ecouleSeanceSecondes = 20L)
        val flux = MutableSharedFlow<MesureGps>(extraBufferCapacity = 8)
        val annonces = mutableListOf<String>()
        var sortieEncoreActive = false
        var enAppel = true
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val pm = appli.getSystemService(PowerManager::class.java)!!

        val controleur = SortieGpsControleur(
            context = appli,
            scope = scope,
            reglages = appli.reglages,
            powerManager = pm,
            estActive = { sortieEncoreActive && it === active },
            enAppel = { enAppel },
            direSecondaire = { annonces += it },
            reveiller = {},
            fluxGps = { flux },
        )
        try {
            controleur.demarrer(active, guidage)
            viderMainLooper()

            val t0 = SystemClock.elapsedRealtime()
            val presDuVirage = GeometrieGps.deplacer(depart, 120.0, 0.0)
            // Sortie inactive : la mesure doit être ignorée.
            assertTrue(flux.tryEmit(MesureGps(presDuVirage, 5f, t0)))
            viderMainLooper()
            assertEquals(0, active.stats.distanceParcourueMetres)
            assertTrue(annonces.isEmpty())

            // Sortie active mais en appel : les stats avancent, l'annonce vocale secondaire est coupée.
            sortieEncoreActive = true
            assertTrue(flux.tryEmit(MesureGps(depart, 5f, t0 + 1_000L)))
            assertTrue(flux.tryEmit(MesureGps(presDuVirage, 5f, t0 + 35_000L)))
            viderMainLooper()
            assertTrue("Les annonces vocales secondaires doivent être muettes pendant un appel", annonces.isEmpty())
            assertTrue(active.stats.distanceParcourueMetres > 0)
        } finally {
            controleur.arreter()
            scope.cancel()
        }
    }

    @Test
    fun `suivi gps hors parcours recalcule le retour et remplace le parcours actif`() {
        val parcours = parcoursSimple()
        val (active, guidage) = creerActive(parcours, ecouleSeanceSecondes = 20L)
        val flux = MutableSharedFlow<MesureGps>(extraBufferCapacity = 8)
        val annonces = mutableListOf<String>()
        var appelsRecalcul = 0
        val horsTrace = GeometrieGps.deplacer(depart, 120.0, 270.0)
        val nouveauParcours = ParcoursBoucle(
            depart = horsTrace,
            points = listOf(horsTrace, depart),
            distanceTotaleMetres = 420,
            instructions = listOf(InstructionGps(DirectionVirage.ARRIVEE, "Rue du Départ", depart, 420.0)),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val pm = appli.getSystemService(PowerManager::class.java)!!

        val controleur = SortieGpsControleur(
            context = appli,
            scope = scope,
            reglages = appli.reglages,
            powerManager = pm,
            estActive = { it === active },
            enAppel = { false },
            direSecondaire = { annonces += it },
            reveiller = {},
            fluxGps = { flux },
            recalculerRetour = { _, _, _, _, _ -> error("recalculerRetour non attendu sur hors-parcours") },
            recalculerSuite = { _, parcoursRecu, _, _, _ ->
                assertEquals(parcours, parcoursRecu)
                appelsRecalcul++
                nouveauParcours
            },
        )
        try {
            controleur.demarrer(active, guidage)
            viderMainLooper()

            val t0 = SystemClock.elapsedRealtime()
            assertTrue(flux.tryEmit(MesureGps(horsTrace, 5f, t0)))
            assertTrue(flux.tryEmit(MesureGps(horsTrace, 5f, t0 + GuidageGps.DELAI_HORS_PARCOURS_MS + 1_000L)))
            viderMainLooper()

            assertEquals(1, appelsRecalcul)
            assertEquals(nouveauParcours, active.parcoursActif)
            assertFalse(guidage.recalculEnCours)
            assertEquals(1, active.stats.construire(20, false, null, nouveauParcours).recalculsGps)
            assertTrue(AnnoncesGps.parcoursRecalcule() in annonces)
            assertNotNull(appli.reglages.sortieEnCours)
        } finally {
            controleur.arreter()
            scope.cancel()
        }
    }

    @Test
    fun `suivi gps hors parcours en echec annonce hors ligne et libere recalculEnCours`() {
        val parcours = parcoursSimple()
        val (active, guidage) = creerActive(parcours, ecouleSeanceSecondes = 20L)
        val flux = MutableSharedFlow<MesureGps>(extraBufferCapacity = 8)
        val annonces = mutableListOf<String>()
        val horsTrace = GeometrieGps.deplacer(depart, 120.0, 270.0)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val pm = appli.getSystemService(PowerManager::class.java)!!

        val controleur = SortieGpsControleur(
            context = appli,
            scope = scope,
            reglages = appli.reglages,
            powerManager = pm,
            estActive = { it === active },
            enAppel = { false },
            direSecondaire = { annonces += it },
            reveiller = {},
            fluxGps = { flux },
            recalculerSuite = { _, _, _, _, _ -> error("Réseau indisponible") },
        )
        try {
            controleur.demarrer(active, guidage)
            viderMainLooper()

            val t0 = SystemClock.elapsedRealtime()
            assertTrue(flux.tryEmit(MesureGps(horsTrace, 5f, t0)))
            assertTrue(flux.tryEmit(MesureGps(horsTrace, 5f, t0 + GuidageGps.DELAI_HORS_PARCOURS_MS + 1_000L)))
            viderMainLooper()

            assertEquals(parcours, active.parcoursActif)
            assertFalse(guidage.recalculEnCours)
            assertTrue(AnnoncesGps.horsParcoursHorsLigne() in annonces)
        } finally {
            controleur.arreter()
            scope.cancel()
        }
    }

    @Test
    fun `suivi gps ajuste la fin de boucle a mi parcours quand ecart depasse 15 pour cent`() {
        val parcoursLong = parcoursSimple(distanceTotaleMetres = 2_400)
        val (active, guidage) = creerActive(parcoursLong, ecouleSeanceSecondes = 450L, dureeSecondes = 900)
        val flux = MutableSharedFlow<MesureGps>(extraBufferCapacity = 8)
        val annonces = mutableListOf<String>()
        var appelsAjustement = 0
        val parcoursAjuste = parcoursSimple(distanceTotaleMetres = 1_250)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val pm = appli.getSystemService(PowerManager::class.java)!!

        val controleur = SortieGpsControleur(
            context = appli,
            scope = scope,
            reglages = appli.reglages,
            powerManager = pm,
            estActive = { it === active },
            enAppel = { false },
            direSecondaire = { annonces += it },
            reveiller = {},
            fluxGps = { flux },
            recalculerRetour = { _, _, _, _, _ ->
                appelsAjustement++
                parcoursAjuste
            },
        )
        try {
            controleur.demarrer(active, guidage)
            viderMainLooper()

            val t0 = SystemClock.elapsedRealtime()
            assertTrue(flux.tryEmit(MesureGps(depart, 5f, t0)))
            viderMainLooper()

            assertEquals(1, appelsAjustement)
            assertEquals(parcoursAjuste, active.parcoursActif)
            assertFalse(guidage.recalculEnCours)
            assertTrue(AnnoncesGps.ajustementFinBoucle() in annonces)
        } finally {
            controleur.arreter()
            scope.cancel()
        }
    }

    @Test
    fun `sortie service avec suivi gps reel enregistre distance trace et ignore mesures perimees`() {
        shadowOf(appli).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val lm = appli.getSystemService(LocationManager::class.java)!!
        val shadowLm = shadowOf(lm)
        shadowLm.setProviderEnabled(LocationManager.GPS_PROVIDER, true)

        val seance = Seance(
            id = "gps-service-e2e",
            nom = "Sortie GPS service",
            corps = listOf(Etape(dureeSecondes = 30, allure = Allure.FOOTING)),
        )
        val parcours = parcoursSimple(distanceTotaleMetres = 500)
        runBlocking { appli.depot.enregistrer(seance) }

        SortieService.demarrer(appli, seance.id, parcours)
        val intent = shadowOf(appli).nextStartedService
        val controller = Robolectric.buildService(SortieService::class.java, intent).create().startCommand(0, 1)
        try {
            // Attendre que le compte à rebours soit terminé et qu'on soit dans Programme.Etat.EnCours.
            repeat(80) {
                val vue = SortieEnDirect.vue.value as? SortieEnDirect.Vue.EnCours
                if (vue?.etat is Programme.Etat.EnCours) return@repeat
                Thread.sleep(5)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
                ShadowTextToSpeech.getLastTextToSpeechInstance()?.let { tts ->
                    shadowOf(tts).onInitListener?.onInit(TextToSpeech.SUCCESS)
                }
            }
            val enCours = SortieEnDirect.vue.value as? SortieEnDirect.Vue.EnCours
            assertTrue("La sortie doit être en cours avec guidage GPS ($enCours)", enCours?.etat is Programme.Etat.EnCours && enCours.guidage != null)

            fun envoyerPosition(point: PointGps, accuracy: Float, ageMs: Long = 0L, altitude: Double = 45.0) {
                val loc = Location(LocationManager.GPS_PROVIDER).apply {
                    latitude = point.lat
                    longitude = point.lon
                    this.accuracy = accuracy
                    this.altitude = altitude
                    elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() - ageMs * 1_000_000L
                    time = System.currentTimeMillis()
                }
                shadowLm.simulateLocation(loc)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            }

            // Mesures invalides (précision nulle et fix périmé) : doivent être écartées.
            envoyerPosition(GeometrieGps.deplacer(depart, 500.0, 90.0), accuracy = 0f)
            envoyerPosition(GeometrieGps.deplacer(depart, 500.0, 90.0), accuracy = 5f, ageMs = 20_000L)
            // Laisse passer minUpdateIntervalMillis (1 s) avant le premier fix frais pour éviter le filtrage Android.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))

            // Mesures fraîches le long du parcours (espacées de 8 s pour rester à vitesse réaliste).
            envoyerPosition(depart, accuracy = 5f, altitude = 40.0)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8))
            envoyerPosition(GeometrieGps.deplacer(depart, 20.0, 0.0), accuracy = 5f, altitude = 41.0)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8))
            envoyerPosition(GeometrieGps.deplacer(depart, 40.0, 0.0), accuracy = 5f, altitude = 42.0)

            // Laisse la boucle de publication mettre à jour le bandeau GPS.
            repeat(20) {
                val dist = (SortieEnDirect.vue.value as? SortieEnDirect.Vue.EnCours)?.guidage?.distanceParcourueMetres ?: 0
                if (dist >= 30) return@repeat
                Thread.sleep(5)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            }
            val vueApresGps = SortieEnDirect.vue.value as? SortieEnDirect.Vue.EnCours
            assertTrue(
                "Le bandeau GPS doit refléter la distance parcourue (reçu ${vueApresGps?.guidage?.distanceParcourueMetres})",
                (vueApresGps?.guidage?.distanceParcourueMetres ?: 0) >= 30,
            )

            SortieService.arreter(appli)
            controller.get().onStartCommand(shadowOf(appli).nextStartedService, 0, 2)

            var sortie: Sortie? = null
            repeat(100) {
                sortie = runBlocking { appli.depot.journal.first() }.firstOrNull { it.nomSeance == "Sortie GPS service" }
                if (sortie != null) return@repeat
                Thread.sleep(5)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            }
            assertNotNull("La sortie GPS doit être enregistrée au journal", sortie)
            assertTrue("La distance enregistrée doit refléter les points valides (${sortie!!.distanceMetres})", (sortie!!.distanceMetres ?: 0) in 30..60)
            assertEquals(3, sortie!!.stats?.trace?.size)
            assertEquals(3, sortie!!.stats?.traceAllures?.size)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `recalcul hors parcours et ajustement ciblent la vraie arrivee sur un trajet ouvert`() {
        val arrivee = GeometrieGps.deplacer(depart, 1_500.0, 45.0)
        val milieu = GeometrieGps.deplacer(depart, 750.0, 45.0)
        val trajetOuvert = ParcoursBoucle(
            depart = depart,
            points = listOf(depart, milieu, arrivee),
            distanceTotaleMetres = 2_400,
            instructions = listOf(
                InstructionGps(DirectionVirage.DEPART, "Rue du Départ", depart, 0.0),
                InstructionGps(DirectionVirage.ARRIVEE, "Place d'Arrivée", arrivee, 2_400.0),
            ),
        )
        assertFalse(trajetOuvert.estBoucle)

        // 1. Recalcul hors-parcours : la destination transmise doit être `arrivee` et non `depart`
        val (activeHors, guidageHors) = creerActive(trajetOuvert, ecouleSeanceSecondes = 20L)
        assertEquals(arrivee, activeHors.destination)
        val fluxHors = MutableSharedFlow<MesureGps>(extraBufferCapacity = 8)
        val destinationsRecues = mutableListOf<PointGps>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val pm = appli.getSystemService(PowerManager::class.java)!!
        val horsTrace = GeometrieGps.deplacer(depart, 140.0, 270.0)
        val nouveauParcours = ParcoursBoucle(
            depart = horsTrace,
            points = listOf(horsTrace, arrivee),
            distanceTotaleMetres = 1_600,
            instructions = listOf(InstructionGps(DirectionVirage.ARRIVEE, "Place d'Arrivée", arrivee, 1_600.0)),
        )

        val controleurHors = SortieGpsControleur(
            context = appli,
            scope = scope,
            reglages = appli.reglages,
            powerManager = pm,
            estActive = { it === activeHors },
            enAppel = { false },
            direSecondaire = {},
            reveiller = {},
            fluxGps = { fluxHors },
            recalculerSuite = { _, parcoursRecu, destination, _, _ ->
                assertEquals(trajetOuvert, parcoursRecu)
                destinationsRecues += destination
                nouveauParcours
            },
        )
        try {
            controleurHors.demarrer(activeHors, guidageHors)
            viderMainLooper()
            val t0 = SystemClock.elapsedRealtime()
            assertTrue(fluxHors.tryEmit(MesureGps(horsTrace, 5f, t0)))
            assertTrue(fluxHors.tryEmit(MesureGps(horsTrace, 5f, t0 + GuidageGps.DELAI_HORS_PARCOURS_MS + 1_000L)))
            viderMainLooper()
            assertEquals(listOf(arrivee), destinationsRecues)
        } finally {
            controleurHors.arreter()
        }

        // 2. Ajustement de fin de parcours à mi-séance : cible également `arrivee`
        val (activeAjust, guidageAjust) = creerActive(trajetOuvert, ecouleSeanceSecondes = 450L, dureeSecondes = 900)
        val fluxAjust = MutableSharedFlow<MesureGps>(extraBufferCapacity = 8)
        val destinationsAjust = mutableListOf<PointGps>()
        val controleurAjust = SortieGpsControleur(
            context = appli,
            scope = scope,
            reglages = appli.reglages,
            powerManager = pm,
            estActive = { it === activeAjust },
            enAppel = { false },
            direSecondaire = {},
            reveiller = {},
            fluxGps = { fluxAjust },
            recalculerRetour = { _, destination, _, _, _ ->
                destinationsAjust += destination
                nouveauParcours
            },
        )
        try {
            controleurAjust.demarrer(activeAjust, guidageAjust)
            viderMainLooper()
            assertTrue(fluxAjust.tryEmit(MesureGps(depart, 5f, SystemClock.elapsedRealtime())))
            viderMainLooper()
            assertEquals(listOf(arrivee), destinationsAjust)
        } finally {
            controleurAjust.arreter()
            scope.cancel()
        }
    }

    @Test
    fun `boucle fermee conserve depart comme destination et reprise apres recalcul preserve la vraie cible`() {
        val p1 = GeometrieGps.deplacer(depart, 300.0, 0.0)
        val p2 = GeometrieGps.deplacer(p1, 300.0, 90.0)
        // Boucle fermée dont le dernier point est à ~20 m du départ (tolérance de snapping routier)
        val quasiDepart = GeometrieGps.deplacer(depart, 20.0, 180.0)
        val boucleFermee = ParcoursBoucle(
            depart = depart,
            points = listOf(depart, p1, p2, quasiDepart),
            distanceTotaleMetres = 1_200,
            instructions = listOf(InstructionGps(DirectionVirage.ARRIVEE, "Rue du Départ", quasiDepart, 1_200.0)),
        )
        assertTrue(boucleFermee.estBoucle)

        val (activeBoucle, guidageBoucle) = creerActive(boucleFermee, ecouleSeanceSecondes = 20L)
        assertEquals(depart, activeBoucle.destination)

        val flux = MutableSharedFlow<MesureGps>(extraBufferCapacity = 8)
        val destinationsRecues = mutableListOf<PointGps>()
        val horsTrace = GeometrieGps.deplacer(depart, 150.0, 270.0)
        val retourRecalcule = ParcoursBoucle(
            depart = horsTrace,
            points = listOf(horsTrace, depart),
            distanceTotaleMetres = 200,
            instructions = listOf(InstructionGps(DirectionVirage.ARRIVEE, "Rue du Départ", depart, 200.0)),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val pm = appli.getSystemService(PowerManager::class.java)!!
        val controleur = SortieGpsControleur(
            context = appli,
            scope = scope,
            reglages = appli.reglages,
            powerManager = pm,
            estActive = { it === activeBoucle },
            enAppel = { false },
            direSecondaire = {},
            reveiller = {},
            fluxGps = { flux },
            recalculerSuite = { _, parcoursRecu, destination, _, _ ->
                assertEquals(boucleFermee, parcoursRecu)
                destinationsRecues += destination
                retourRecalcule
            },
        )
        try {
            controleur.demarrer(activeBoucle, guidageBoucle)
            viderMainLooper()
            val t0 = SystemClock.elapsedRealtime()
            assertTrue(flux.tryEmit(MesureGps(horsTrace, 5f, t0)))
            assertTrue(flux.tryEmit(MesureGps(horsTrace, 5f, t0 + GuidageGps.DELAI_HORS_PARCOURS_MS + 1_000L)))
            viderMainLooper()
            assertEquals(listOf(depart), destinationsRecues)

            // Si Android relance le service depuis la reprise après recalcul, la destination reste `depart`
            val repriseApresRecalcul = activeBoucle.versReprise()
            val activeReprise = creerSortieActive(repriseApresRecalcul, activeBoucle.programme, GuidageGps(retourRecalcule))
            assertEquals(depart, activeReprise.destination)
        } finally {
            controleur.arreter()
            scope.cancel()
        }
    }
}
