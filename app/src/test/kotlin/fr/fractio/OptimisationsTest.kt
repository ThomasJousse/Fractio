package fr.fractio

import android.Manifest
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.AnalyseurProgression
import fr.fractio.core.Catalogue
import fr.fractio.core.DirectionVirage
import fr.fractio.core.Etape
import fr.fractio.core.EtatStatsSortie
import fr.fractio.core.InstructionGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PassageKm
import fr.fractio.core.PointGps
import fr.fractio.core.Sauvegarde
import fr.fractio.core.Seance
import fr.fractio.core.Sortie
import fr.fractio.donnees.Depot
import fr.fractio.donnees.Reglages
import fr.fractio.maj.MiseAJour
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.sortie.SortieService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Tests de non-régression pour le catalogue, la sauvegarde, les mises à jour et la reprise du service. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class OptimisationsTest {

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()

    /** Attend que l'écriture asynchrone Room apparaisse dans le journal (jusqu'à 5 s). */
    private fun attendreJournal(condition: (List<Sortie>) -> Boolean): List<Sortie> {
        val limiteNs = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < limiteNs) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            val sorties = runBlocking { appli.depot.journal.first() }
            if (condition(sorties)) return sorties
            Thread.sleep(20)
        }
        return runBlocking { appli.depot.journal.first() }
    }

    /** Attend que la finalisation lancée sur scopeAppli ait publié la vue de fin (après nettoyage et décoches). */
    private fun attendreVueFinie() {
        val limiteNs = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < limiteNs) {
            if (SortieEnDirect.vue.value is SortieEnDirect.Vue.Finie) return
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            Thread.sleep(20)
        }
    }

    @Test
    fun `depot resout le catalogue et copie avec nom unique`() = runBlocking {
        val seanceCat = appli.depot.seance("cat-circuit-decouverte-30-90")
        assertNotNull(seanceCat)
        assertEquals("Circuit Découverte 30/90", seanceCat!!.nom)

        val copie1 = appli.depot.copierDepuisCatalogue(seanceCat)
        val copie2 = appli.depot.copierDepuisCatalogue(seanceCat)
        assertNotEquals(seanceCat.id, copie1.id)
        assertNotEquals(copie1.id, copie2.id)
        assertEquals("Circuit Découverte 30/90", copie1.nom)
        assertEquals("Circuit Découverte 30/90 (2)", copie2.nom)
    }

    @Test
    fun `coches de programme et export import conservent la progression`() = runBlocking {
        val id1 = "cat-plan-premiers-pas-s1-1"
        val id2 = "cat-plan-premiers-pas-s1-2"

        appli.reglages.basculerSeanceProgramme(id1, faiteParJournal = false)
        assertTrue(id1 in appli.reglages.seancesCochees.value)

        // Une séance déjà au journal qu'on décoche passe dans seancesDecochees
        appli.reglages.basculerSeanceProgramme(id2, faiteParJournal = true)
        assertTrue(id2 in appli.reglages.seancesDecochees.value)

        // Export puis réinitialisation puis import
        val json = appli.depot.exporter(appli.reglages)
        appli.reglages.appliquerProgressionProgramme(emptySet(), emptySet())
        assertTrue(appli.reglages.seancesCochees.value.isEmpty())

        appli.depot.importer(json, appli.reglages)
        assertTrue(id1 in appli.reglages.seancesCochees.value)
        assertTrue(id2 in appli.reglages.seancesDecochees.value)

        // Refaire la séance réinitialise sa décoche
        appli.reglages.reinitialiserDecoche(id2)
        assertFalse(id2 in appli.reglages.seancesDecochees.value)
    }

    @Test
    fun `reprise apres la fin enregistre la sortie sans boucler`() {
        val seance = Seance(nom = "Reprise finie", corps = listOf(Etape(dureeSecondes = 10, allure = Allure.FOOTING)))
        // finMs = (10 + 10) * 1000 = 20 000 ms ; on simule une reprise 5 s après la fin (25 000 ms).
        val maintenant = SystemClock.elapsedRealtime()
        val departPasse = maintenant - 25_000L
        val repriseJson = """{"seance":${fr.fractio.core.Sauvegarde.jsonCompact.encodeToString(Seance.serializer(), seance)},"departElapsedMs":$departPasse,"debutEpochMs":1765000000000}"""
        appli.reglages.sortieEnCours = repriseJson

        val service = Robolectric.buildService(SortieService::class.java, Intent(appli, SortieService::class.java))
            .create()
            .startCommand(0, 1)
        assertNotNull(service.get())

        val sorties = attendreJournal { liste -> liste.any { it.nomSeance == "Reprise finie" && it.terminee } }
        attendreVueFinie()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))

        assertTrue("La sortie reprise après fin doit être enregistrée", sorties.any { it.nomSeance == "Reprise finie" && it.terminee })
        assertNull(appli.reglages.sortieEnCours)
        assertTrue(SortieEnDirect.vue.value is SortieEnDirect.Vue.Finie)
        SortieEnDirect.acquitter()
    }

    @Test
    fun `parsing release github et comparaison de version`() {
        val json = """
            {
              "tag_name": "v14",
              "name": "Fractio 1.0.14",
              "assets": [
                {"name": "notes.txt", "url": "https://api.github.com/a/1", "size": 12},
                {"name": "fractio-1.0.14.apk", "url": "https://api.github.com/a/2", "size": 3456789}
              ]
            }
        """.trimIndent()
        val v = MiseAJour.parserRelease(json)
        assertEquals(14, v.code)
        assertEquals("Fractio 1.0.14", v.nom)
        assertEquals("https://api.github.com/a/2", v.urlApk)
        assertEquals(3_456_789L, v.taille)
        assertTrue(MiseAJour.estPlusRecente(v, codeCourant = 13))
        assertFalse(MiseAJour.estPlusRecente(v, codeCourant = 14))

        // Vérifie que le catalogue a bien une séance correspondante pour le smoke test
        assertNotNull(Catalogue.planParId("cat-plan-objectif-30"))
    }

    @Test
    fun `preference de theme persiste dans reglages`() {
        assertEquals(fr.fractio.donnees.ModeTheme.SYSTEME, appli.reglages.modeTheme.value)
        appli.reglages.changerModeTheme(fr.fractio.donnees.ModeTheme.SOMBRE)
        assertEquals(fr.fractio.donnees.ModeTheme.SOMBRE, appli.reglages.modeTheme.value)
        appli.reglages.changerModeTheme(fr.fractio.donnees.ModeTheme.CLAIR)
        assertEquals(fr.fractio.donnees.ModeTheme.CLAIR, appli.reglages.modeTheme.value)
        appli.reglages.changerModeTheme(fr.fractio.donnees.ModeTheme.SYSTEME)
    }

    @Test
    fun `seance adaptee et parcours en attente survivent a une recreation du processus`() = runBlocking {
        val base = Catalogue.plans.first().toutesLesSeances.first().seance
        val adaptee = AnalyseurProgression.adapterSeance(base, 1.15)
        appli.depot.enregistrerTemporaire(adaptee)

        // Simule un nouveau Depot (comme après redémarrage du processus)
        val nouveauDepot = Depot(appli)
        val relue = try {
            nouveauDepot.seance(adaptee.id)
        } finally {
            nouveauDepot.fermer()
        }
        assertEquals(adaptee, relue)

        val parcours = ParcoursBoucle(
            depart = PointGps(48.8566, 2.3522),
            points = listOf(PointGps(48.8566, 2.3522), PointGps(48.8600, 2.3560), PointGps(48.8566, 2.3522)),
            distanceTotaleMetres = 1200,
            instructions = listOf(InstructionGps(DirectionVirage.DEPART, "Rue Test", PointGps(48.8566, 2.3522), 0.0)),
        )
        appli.reglages.parcoursADemarrer = parcours
        val nouveauxReglages = Reglages(appli)
        assertEquals(parcours, nouveauxReglages.parcoursADemarrer)
        nouveauxReglages.parcoursADemarrer = null
        assertNull(appli.reglages.parcoursADemarrer)
    }

    @Test
    fun `export et import conservent domicile et calibrationAuto sans ecraser sur ancien fichier`() = runBlocking {
        val dom = PointGps(48.8566, 2.3522)
        appli.reglages.enregistrerDomicile(dom)
        appli.reglages.changerCalibrationAuto(false)

        val json = appli.depot.exporter(appli.reglages)
        appli.reglages.enregistrerDomicile(null)
        appli.reglages.changerCalibrationAuto(true)

        appli.depot.importer(json, appli.reglages)
        assertEquals(dom, appli.reglages.domicile.value)
        assertFalse(appli.reglages.calibrationAuto.value)

        // Un ancien fichier sans domicile ni calibrationAuto ne doit pas écraser les réglages actuels
        val ancienJson = """{"format":"fractio","version":1,"exporteLeEpochMs":1,"seances":[],"journal":[]}"""
        appli.depot.importer(ancienJson, appli.reglages)
        assertEquals(dom, appli.reglages.domicile.value)
        assertFalse(appli.reglages.calibrationAuto.value)

        appli.reglages.enregistrerDomicile(null)
        appli.reglages.changerCalibrationAuto(true)
    }

    @Test
    fun `reprise apres fin preserve distance stats et enregistre seanceId et seanceOriginaleId`() {
        val originale = Catalogue.plans.first().toutesLesSeances.first().seance
        val adaptee = AnalyseurProgression.adapterSeance(originale, 1.15).copy(
            echauffement = emptyList(),
            corps = listOf(Etape(dureeSecondes = 10, allure = Allure.FOOTING)),
            retourAuCalme = emptyList(),
        )
        appli.reglages.basculerSeanceProgramme(originale.id, faiteParJournal = true)
        assertTrue(originale.id in appli.reglages.seancesDecochees.value)

        val etatStats = EtatStatsSortie(
            distanceTotaleM = 2340.0,
            vitesseMaxKmh = 12.6,
            altitudeLissee = 62.0,
            altitudeReference = 62.0,
            denivelePositif = 24.0,
            deniveleNegatif = 10.0,
            prochainKm = 3,
            tempsDebutKmS = 680.0,
            kilometres = listOf(PassageKm(1, 340, 10.6, 12), PassageKm(2, 340, 10.6, 12)),
            pointsTrace = listOf(PointGps(48.8566, 2.3522), PointGps(48.8650, 2.3620)),
            recalculsGps = 1,
        )
        val parcours = ParcoursBoucle(
            depart = PointGps(48.8566, 2.3522),
            points = listOf(PointGps(48.8566, 2.3522), PointGps(48.8650, 2.3620)),
            distanceTotaleMetres = 2400,
            instructions = emptyList(),
        )
        val departPasse = SystemClock.elapsedRealtime() - 25_000L
        val repriseJson = buildString {
            append("{")
            append("\"seance\":${Sauvegarde.jsonCompact.encodeToString(Seance.serializer(), adaptee)},")
            append("\"departElapsedMs\":$departPasse,")
            append("\"debutEpochMs\":1765000000123,")
            append("\"parcours\":${Sauvegarde.jsonCompact.encodeToString(ParcoursBoucle.serializer(), parcours)},")
            append("\"etatStats\":${Sauvegarde.jsonCompact.encodeToString(EtatStatsSortie.serializer(), etatStats)}")
            append("}")
        }
        appli.reglages.sortieEnCours = repriseJson

        Robolectric.buildService(SortieService::class.java, Intent(appli, SortieService::class.java))
            .create()
            .startCommand(0, 1)

        val sorties = attendreJournal { liste -> liste.any { it.debutEpochMs == 1765000000123L } }
        attendreVueFinie()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))

        val sortie = sorties.firstOrNull { it.debutEpochMs == 1765000000123L }
        assertNotNull("La sortie reprise avec stats doit être enregistrée", sortie)
        assertEquals(2340, sortie!!.distanceMetres)
        assertEquals(2, sortie.stats?.kilometres?.size)
        assertEquals(24, sortie.stats?.denivelePositifMetres)
        assertEquals(1, sortie.stats?.recalculsGps)
        assertEquals(adaptee.id, sortie.seanceId)
        assertEquals(originale.id, sortie.seanceOriginaleId)
        assertFalse("La décoche sur la séance d'origine doit être réinitialisée", originale.id in appli.reglages.seancesDecochees.value)
        SortieEnDirect.acquitter()
    }

    @Test
    fun `encodage et decodage des destinations de navigation`() {
        val cas = listOf<Destination>(
            Destination.Onglets(Onglet.SEANCES),
            Destination.Onglets(Onglet.JOURNAL),
            Destination.Editeur("s-42", ouverture = 3, ongletOrigine = Onglet.PROGRAMMES),
            Destination.DetailPlan("cat-plan-objectif-30"),
            Destination.DepartBoucle("adapt-s1-115", ouverture = 4, retour = Destination.DetailPlan("cat-plan-objectif-30")),
            Destination.DepartBoucle("s-99", ouverture = 5, retour = Destination.Editeur("s-99", 2, Onglet.SEANCES)),
        )
        for (dest in cas) {
            assertEquals(dest, decoderDestination(encoderDestination(dest)))
        }
        // Entrée corrompue ou vide : repli propre sur l'onglet Séances
        assertEquals(Destination.Onglets(Onglet.SEANCES), decoderDestination(emptyList()))
        assertEquals(Destination.Onglets(Onglet.SEANCES), decoderDestination(listOf("inconnue")))
    }

    @Test
    fun `resoudreParcoursApresAutorisations demarre sans guidage GPS si la localisation est refusee`() {
        val parcours = ParcoursBoucle(
            depart = PointGps(48.8566, 2.3522),
            points = listOf(PointGps(48.8566, 2.3522), PointGps(48.8600, 2.3560), PointGps(48.8566, 2.3522)),
            distanceTotaleMetres = 1200,
            instructions = emptyList(),
        )

        // Refus des deux permissions de localisation sans autorisation système préalable : pas de guidage GPS.
        assertNull(
            resoudreParcoursApresAutorisations(
                parcours = parcours,
                resultats = mapOf(
                    Manifest.permission.ACCESS_FINE_LOCATION to false,
                    Manifest.permission.ACCESS_COARSE_LOCATION to false,
                    Manifest.permission.POST_NOTIFICATIONS to true,
                ),
                gpsAutoriseSysteme = false,
            ),
        )
        // Boîte annulée / réponse vide sans autorisation préalable : pas de guidage GPS.
        assertNull(
            resoudreParcoursApresAutorisations(
                parcours = parcours,
                resultats = emptyMap(),
                gpsAutoriseSysteme = false,
            ),
        )
        // Localisation approximative seule accordée : guidage GPS conservé.
        assertEquals(
            parcours,
            resoudreParcoursApresAutorisations(
                parcours = parcours,
                resultats = mapOf(
                    Manifest.permission.ACCESS_FINE_LOCATION to false,
                    Manifest.permission.ACCESS_COARSE_LOCATION to true,
                ),
                gpsAutoriseSysteme = false,
            ),
        )
        // Localisation précise accordée : guidage GPS conservé.
        assertEquals(
            parcours,
            resoudreParcoursApresAutorisations(
                parcours = parcours,
                resultats = mapOf(Manifest.permission.ACCESS_FINE_LOCATION to true),
                gpsAutoriseSysteme = false,
            ),
        )
        // Refus de mise à niveau précise alors qu'approximative déjà accordée : guidage GPS conservé.
        assertEquals(
            parcours,
            resoudreParcoursApresAutorisations(
                parcours = parcours,
                resultats = mapOf(Manifest.permission.ACCESS_FINE_LOCATION to false),
                gpsAutoriseSysteme = true,
            ),
        )
        // Demande sans parcours GPS : reste null même si le GPS est autorisé.
        assertNull(
            resoudreParcoursApresAutorisations(
                parcours = null,
                resultats = mapOf(Manifest.permission.ACCESS_FINE_LOCATION to true),
                gpsAutoriseSysteme = true,
            ),
        )
    }

    @Test
    fun `copierSeancePourPersonnalisation gere succes echec et annulation`() = runBlocking {
        val source = Seance(nom = "Fractionné test", corps = listOf(Etape(dureeSecondes = 60, allure = Allure.FOOTING)))
        val copieAttendue = source.dupliquer("Fractionné test (2)")

        // Succès : renvoie la copie produite par le dépôt.
        val succes = copierSeancePourPersonnalisation(source) { copieAttendue }
        assertEquals(ResultatCopieSeance.Succes(copieAttendue), succes)

        // Échec d'écriture en base : capturé proprement avec message utilisateur clair.
        val echec = copierSeancePourPersonnalisation(source) {
            throw IllegalStateException("Disque plein")
        }
        assertTrue(echec is ResultatCopieSeance.Echec)
        val message = (echec as ResultatCopieSeance.Echec).message
        assertTrue(message.contains("Impossible de copier"))
        assertFalse(message.contains("Disque plein"))

        // Annulation de coroutine : toujours repropagée.
        var annulationPropagee = false
        try {
            copierSeancePourPersonnalisation(source) {
                throw CancellationException("annulée")
            }
        } catch (_: CancellationException) {
            annulationPropagee = true
        }
        assertTrue("CancellationException doit être repropagée", annulationPropagee)
    }
}
