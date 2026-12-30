package fr.fractio

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.BouclesFavorites
import fr.fractio.core.CapCardinal
import fr.fractio.core.Catalogue
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.GeometrieGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.PointTraceAllure
import fr.fractio.core.ProfilVitesses
import fr.fractio.core.Sortie
import fr.fractio.core.StatsSortie
import fr.fractio.donnees.Depot
import fr.fractio.ui.DepartBoucleViewModel
import fr.fractio.ui.EtatDepartBoucle
import fr.fractio.ui.RequeteBoucle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Duration

/** Tests unitaires/Robolectric de [DepartBoucleViewModel] pour l'anti-répétition et les points de passage. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DepartBoucleViewModelTest {

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()
    private val seanceId = Catalogue.circuits.first().seance.id
    private val paris = PointGps(48.8566, 2.3522)
    private val domicile = PointGps(48.8620, 2.3380)
    private val p1 = PointGps(48.8640, 2.3580)
    private val p2 = PointGps(48.8700, 2.3640)
    private val p3 = PointGps(48.8670, 2.3460)

    @Before
    fun reinitialiser() {
        appli.reglages.enregistrerDomicile(null)
        appli.reglages.appliquerProfilVitesses(ProfilVitesses())
        appli.reglages.indexCapBoucle = 0
        runBlocking {
            val existantes = appli.depot.journal.first()
            existantes.forEach { appli.depot.supprimerSortie(it.id) }
            val favoris = appli.depot.bouclesFavorites.first()
            favoris.forEach { appli.depot.supprimerBoucleFavorite(it.id) }
        }
    }

    private fun attendreCondition(maxMs: Long = 5_000L, condition: () -> Boolean) {
        val limiteNs = System.nanoTime() + maxMs * 1_000_000L
        while (System.nanoTime() < limiteNs) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            if (condition()) return
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
    }

    private fun traceFactice(origine: PointGps, decalageCap: Double): List<PointGps> = listOf(
        origine,
        GeometrieGps.deplacer(origine, 400.0, decalageCap),
        GeometrieGps.deplacer(origine, 400.0, (decalageCap + 90.0) % 360.0),
        origine,
    )

    private fun bouclePourRequete(req: RequeteBoucle, numero: Int): ParcoursBoucle {
        val pts = if (req.pointsPassage.isNotEmpty()) {
            listOf(req.depart) + req.pointsPassage + req.depart
        } else {
            traceFactice(req.depart, (req.capDegres ?: (numero * 45.0)) % 360.0)
        }
        return ParcoursBoucle(
            depart = req.depart,
            points = pts,
            instructions = emptyList(),
            distanceTotaleMetres = req.distanceCibleMetres.toInt(),
            source = "Test-$numero",
        )
    }

    @Test
    fun `charge les 5 dernieres traces GPS du journal et memorise les traces de la session dans tracesDejaVues`() = runBlocking {
        // Insère 7 sorties dont 1 sans GPS, 1 via traceAllures, 1 via parcoursGuide et 4 via trace
        val tracesAttendues = (1..6).map { i -> traceFactice(paris, i * 30.0) }
        val baseEpoch = 1_760_000_000_000L

        // Sortie 1 (la plus ancienne -> hors top 5 GPS)
        appli.depot.ajouterSortie(
            Sortie(
                id = "s-1",
                debutEpochMs = baseEpoch + 1_000L,
                nomSeance = "Ancienne",
                terminee = true,
                dureeSecondes = 600,
                stats = StatsSortie(600, 1, 1, trace = tracesAttendues[0]),
            ),
        )
        // Sortie sans GPS -> doit être ignorée
        appli.depot.ajouterSortie(
            Sortie(
                id = "s-sans-gps",
                debutEpochMs = baseEpoch + 8_000L,
                nomSeance = "Tapis",
                terminee = true,
                dureeSecondes = 600,
                stats = StatsSortie(600, 1, 1),
            ),
        )
        // 5 sorties GPS récentes (de la 2e à la 6e)
        appli.depot.ajouterSortie(
            Sortie(
                id = "s-2",
                debutEpochMs = baseEpoch + 2_000L,
                nomSeance = "Sortie 2",
                terminee = true,
                dureeSecondes = 600,
                stats = StatsSortie(
                    600,
                    1,
                    1,
                    parcoursGuide = ParcoursBoucle(paris, tracesAttendues[1], emptyList(), 1_200),
                ),
            ),
        )
        appli.depot.ajouterSortie(
            Sortie(
                id = "s-3",
                debutEpochMs = baseEpoch + 3_000L,
                nomSeance = "Sortie 3",
                terminee = true,
                dureeSecondes = 600,
                stats = StatsSortie(
                    600,
                    1,
                    1,
                    traceAllures = tracesAttendues[2].map { PointTraceAllure(it, Allure.FOOTING) },
                ),
            ),
        )
        for (i in 4..6) {
            appli.depot.ajouterSortie(
                Sortie(
                    id = "s-$i",
                    debutEpochMs = baseEpoch + i * 1_000L,
                    nomSeance = "Sortie $i",
                    terminee = true,
                    dureeSecondes = 600,
                    stats = StatsSortie(600, 1, 1, trace = tracesAttendues[i - 1]),
                ),
            )
        }

        val recuperees = appli.depot.tracesRecentesJournal(Depot.MAX_TRACES_RECENTES_JOURNAL)
        assertEquals(5, recuperees.size)
        assertEquals(tracesAttendues[5], recuperees[0])
        assertEquals(tracesAttendues[1], recuperees[4])

        val requetes = mutableListOf<RequeteBoucle>()
        val vm = DepartBoucleViewModel(
            appli = appli,
            seanceId = seanceId,
            permissionInitiale = true,
            debounceAjustementMs = 0L,
            lirePositionGps = { paris },
            genererBoucle = { req ->
                requetes += req
                bouclePourRequete(req, requetes.size)
            },
        )

        // 1re génération : reçoit déjà les 5 tracés du journal
        attendreCondition { requetes.size == 1 && vm.etat.value.parcours != null }
        assertEquals(5, vm.etat.value.tracesJournal.size)
        assertEquals(5, requetes[0].tracesDejaVues.size)
        assertEquals(1, vm.etat.value.tracesSession.size)
        val trace1 = vm.etat.value.parcours!!.points

        // Clic sur « Autre » : reçoit trace1 + les 5 tracés du journal (6 au total)
        vm.calculerBoucle(nouveauCap = true)
        attendreCondition { requetes.size == 2 && vm.etat.value.tracesSession.size == 2 }
        assertEquals(6, requetes[1].tracesDejaVues.size)
        assertEquals(trace1, requetes[1].tracesDejaVues.first())

        // 2e clic sur « Autre » : reçoit les 2 tracés session + les 5 du journal (7 au total)
        val trace2 = vm.etat.value.parcours!!.points
        vm.calculerBoucle(nouveauCap = true)
        attendreCondition { requetes.size == 3 && vm.etat.value.tracesSession.size == 3 }
        assertEquals(7, requetes[2].tracesDejaVues.size)
        assertTrue(trace1 in requetes[2].tracesDejaVues)
        assertTrue(trace2 in requetes[2].tracesDejaVues)

        // Ajustement +500 m : conserve les traces du journal mais n'oppose pas la boucle courante contre elle-même
        vm.ajusterDistance(+GenerateurWaypoints.PAS_DISTANCE_BOUCLE_METRES)
        attendreCondition { requetes.size == 4 }
        assertEquals(5, requetes[3].tracesDejaVues.size)
        // Et un clic « Autre » juste après inclut bien la boucle redimensionnée dans tracesDejaVues
        val traceRedimensionnee = vm.etat.value.parcours!!.points
        vm.calculerBoucle(nouveauCap = true)
        attendreCondition { requetes.size == 5 }
        assertTrue(traceRedimensionnee in requetes[4].tracesDejaVues)
    }

    @Test
    fun `explore toutes les 7 variantes de cap cardinal et continue meme si le chargement du journal echoue`() {
        val requetes = mutableListOf<RequeteBoucle>()
        val vm = DepartBoucleViewModel(
            appli = appli,
            seanceId = seanceId,
            permissionInitiale = true,
            debounceAjustementMs = 0L,
            lirePositionGps = { paris },
            chargerTracesJournal = { throw IOException("Base indisponible") },
            genererBoucle = { req ->
                requetes += req
                bouclePourRequete(req, requetes.size)
            },
        )

        attendreCondition { requetes.size == 1 && vm.etat.value.parcours != null }
        assertTrue(vm.etat.value.tracesJournal.isEmpty())

        vm.choisirCap(CapCardinal.NORD)
        attendreCondition { requetes.size == 2 }
        val capsVus = mutableSetOf(requetes.last().capDegres)

        repeat(GenerateurWaypoints.NOMBRE_VARIANTES_CAP - 1) {
            val attendu = requetes.size + 1
            vm.calculerBoucle(nouveauCap = true)
            attendreCondition { requetes.size == attendu }
            capsVus += requetes.last().capDegres
        }
        assertEquals(GenerateurWaypoints.NOMBRE_VARIANTES_CAP, capsVus.size)
    }

    @Test
    fun `points de passage s ajoutent, se retirent, s effacent, s inversent et plafonnent a 20`() {
        val requetes = mutableListOf<RequeteBoucle>()
        val vm = DepartBoucleViewModel(
            appli = appli,
            permissionInitiale = true,
            seanceId = seanceId,
            debounceAjustementMs = 0L,
            lirePositionGps = { paris },
            genererBoucle = { req ->
                requetes += req
                bouclePourRequete(req, requetes.size)
            },
        )

        attendreCondition { requetes.size == 1 && vm.etat.value.parcours != null }
        assertTrue(vm.etat.value.pointsPassage.isEmpty())

        // Coordonnées invalides ignorées
        vm.ajouterPointPassage(PointGps(Double.NaN, 2.35))
        assertTrue(vm.etat.value.pointsPassage.isEmpty())
        assertEquals(1, requetes.size)

        // Ajout de P1 puis P2 : chaque ajout recalcule avec la liste complète + tracesDejaVues
        vm.ajouterPointPassage(p1)
        attendreCondition { requetes.size == 2 && vm.etat.value.parcours != null }
        assertEquals(listOf(p1), requetes.last().pointsPassage)
        assertNull(requetes.last().capDegres)
        assertTrue(requetes.last().tracesDejaVues.isNotEmpty())

        vm.ajouterPointPassage(p2)
        attendreCondition { requetes.size == 3 && vm.etat.value.parcours != null }
        assertEquals(listOf(p1, p2), requetes.last().pointsPassage)

        // Distance +500 m et « Autre » conservent tous les points de passage
        val distanceAvant = vm.etat.value.distanceCibleMetres
        vm.ajusterDistance(+GenerateurWaypoints.PAS_DISTANCE_BOUCLE_METRES)
        attendreCondition { requetes.size == 4 }
        assertEquals(distanceAvant + 500.0, requetes.last().distanceCibleMetres, 1.0)
        assertEquals(listOf(p1, p2), requetes.last().pointsPassage)

        val indexAvant = requetes.last().indexCap
        vm.calculerBoucle(nouveauCap = true)
        attendreCondition { requetes.size == 5 }
        assertEquals(indexAvant + 1, requetes.last().indexCap)
        assertEquals(listOf(p1, p2), requetes.last().pointsPassage)

        // Inverser le sens inverse l'ordre des points de passage
        vm.inverserSens()
        attendreCondition { requetes.size == 6 }
        assertEquals(listOf(p2, p1), vm.etat.value.pointsPassage)
        assertEquals(listOf(p2, p1), requetes.last().pointsPassage)

        // Retirer le dernier point -> ne reste que P2
        vm.retirerDernierPointPassage()
        attendreCondition { requetes.size == 7 }
        assertEquals(listOf(p2), vm.etat.value.pointsPassage)
        assertEquals(listOf(p2), requetes.last().pointsPassage)

        // Effacer tous les points -> retour en boucle libre
        vm.effacerPointsPassage()
        attendreCondition { requetes.size == 8 }
        assertTrue(vm.etat.value.pointsPassage.isEmpty())
        assertTrue(requetes.last().pointsPassage.isEmpty())

        // Plafond strict à 20 points de passage
        for (i in 1..(EtatDepartBoucle.MAX_POINTS_PASSAGE + 2)) {
            vm.ajouterPointPassage(GeometrieGps.deplacer(paris, 150.0 * i, (i * 17.0) % 360.0))
        }
        attendreCondition { vm.etat.value.pointsPassage.size == EtatDepartBoucle.MAX_POINTS_PASSAGE }
        assertEquals(EtatDepartBoucle.MAX_POINTS_PASSAGE, vm.etat.value.pointsPassage.size)
        assertTrue(vm.etat.value.limitePointsPassageAtteinte)
        assertNotNull(vm.etat.value.messageInfo)
        assertTrue("20" in vm.etat.value.messageInfo.orEmpty())
    }

    @Test
    fun `coherence avec domicile sans GPS et boucles favorites hors-ligne`() {
        appli.reglages.enregistrerDomicile(domicile)
        val requetes = mutableListOf<RequeteBoucle>()
        val parcoursFavori = ParcoursBoucle(
            depart = domicile,
            points = traceFactice(domicile, 180.0),
            instructions = emptyList(),
            distanceTotaleMetres = 2_600,
            source = "Favori",
        )
        val favori = BouclesFavorites.depuisParcours(parcoursFavori, "Boucle parc", 1_766_000_000_000L)

        val vm = DepartBoucleViewModel(
            appli = appli,
            seanceId = seanceId,
            permissionInitiale = false,
            debounceAjustementMs = 0L,
            lirePositionGps = { null },
            genererBoucle = { req ->
                requetes += req
                bouclePourRequete(req, requetes.size)
            },
        )

        // Utilise le domicile sans permission GPS et permet de poser des points de passage
        attendreCondition { requetes.size == 1 && vm.etat.value.parcours != null }
        assertTrue(vm.etat.value.utiliseDomicile)
        assertEquals(domicile, vm.etat.value.depart)

        vm.ajouterPointPassage(p1)
        attendreCondition { requetes.size == 2 }
        assertEquals(domicile, requetes.last().depart)
        assertEquals(listOf(p1), requetes.last().pointsPassage)

        // Sélectionner une boucle favorite hors-ligne efface les points de passage posés
        vm.selectionnerBoucleFavorite(favori)
        assertEquals(favori.id, vm.etat.value.boucleFavoriteActiveId)
        assertEquals(parcoursFavori, vm.etat.value.parcours)
        assertTrue(vm.etat.value.pointsPassage.isEmpty())

        // Poser un point sur la carte quitte la boucle favorite et recalcule
        vm.ajouterPointPassage(p3)
        attendreCondition { requetes.size == 3 && vm.etat.value.boucleFavoriteActiveId == null }
        assertNull(vm.etat.value.boucleFavoriteActiveId)
        assertEquals(listOf(p3), requetes.last().pointsPassage)
        assertFalse(vm.etat.value.pointsPassage.isEmpty())
    }
}
