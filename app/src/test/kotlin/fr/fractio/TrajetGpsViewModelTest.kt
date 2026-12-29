package fr.fractio

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.GenerateurWaypoints
import fr.fractio.core.GeometrieGps
import fr.fractio.core.OptionsDosageTrace
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.ProfilVitesses
import fr.fractio.core.StyleSeanceTrace
import fr.fractio.core.miseAPlat
import fr.fractio.gps.LieuOsm
import fr.fractio.gps.RouteurBoucle
import fr.fractio.ui.ChampTrajet
import fr.fractio.ui.EtapeTrajetGps
import fr.fractio.ui.EtatRechercheAdresse
import fr.fractio.ui.ModeSaisieTrajet
import fr.fractio.ui.OriginePoint
import fr.fractio.ui.RequeteTrajet
import fr.fractio.ui.TrajetGpsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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

/** Tests unitaires/Robolectric du ViewModel de choix de trace GPS et de la navigation associée. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TrajetGpsViewModelTest {

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()
    private val paris = PointGps(48.8566, 2.3522)
    private val domicile = PointGps(48.8620, 2.3380)
    private val buttesChaumont = PointGps(48.8809, 2.3827)

    @Before
    fun reinitialiserDomicile() {
        appli.reglages.enregistrerDomicile(null)
        appli.reglages.appliquerProfilVitesses(ProfilVitesses())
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

    private fun parcoursFactice(req: RequeteTrajet, distance: Int): ParcoursBoucle = ParcoursBoucle(
        depart = req.depart,
        points = listOf(req.depart, req.arrivee),
        instructions = emptyList(),
        distanceTotaleMetres = distance,
        source = "Test",
    )

    @Test
    fun `navigation encode et decode Destination TrajetGps`() {
        val dest = Destination.TrajetGps(ouverture = 4)
        val encodee = encoderDestination(dest)
        assertEquals(listOf("trajet_gps", "4"), encodee)
        assertEquals(dest, decoderDestination(encodee))
    }

    @Test
    fun `pre-remplit le depart avec Ma position GPS puis bascule sur Destination`() {
        val vm = TrajetGpsViewModel(
            appli = appli,
            permissionInitiale = true,
            debounceRechercheMs = 0L,
            debounceRallongeMs = 0L,
            lirePositionGps = { paris },
            rechercherAdresse = { _, _ -> emptyList() },
            calculerTrajetRouteur = { parcoursFactice(it, 2_500) },
        )

        attendreCondition { vm.etat.value.depart != null && !vm.etat.value.rechercheGpsEnCours }
        val etat = vm.etat.value
        assertEquals(paris, etat.depart?.point)
        assertEquals(OriginePoint.POSITION_GPS, etat.depart?.origine)
        assertEquals(TrajetGpsViewModel.LIBELLE_MA_POSITION, etat.texteDepart)
        assertEquals(ChampTrajet.DESTINATION, etat.champActif)
        assertNull(etat.parcours)
    }

    @Test
    fun `pre-remplit le depart avec Domicile quand la permission GPS est absente`() {
        appli.reglages.enregistrerDomicile(domicile)
        val vm = TrajetGpsViewModel(
            appli = appli,
            permissionInitiale = false,
            debounceRechercheMs = 0L,
            debounceRallongeMs = 0L,
            lirePositionGps = { null },
            rechercherAdresse = { _, _ -> emptyList() },
            calculerTrajetRouteur = { parcoursFactice(it, 2_500) },
        )

        attendreCondition { vm.etat.value.depart != null }
        val etat = vm.etat.value
        assertEquals(domicile, etat.depart?.point)
        assertEquals(OriginePoint.DOMICILE, etat.depart?.origine)
        assertEquals(TrajetGpsViewModel.LIBELLE_DOMICILE, etat.texteDepart)
        assertEquals(ChampTrajet.DESTINATION, etat.champActif)
    }

    @Test
    fun `recherche adresse gere les 4 etats chargement, resultats, vide, erreur et annulation`() {
        val premiere = CompletableDeferred<List<LieuOsm>>()
        var premiereAnnulee = false
        var appels = 0
        val lieuTrouve = LieuOsm("Parc des Buttes-Chaumont", "75019 Paris", buttesChaumont)

        val vm = TrajetGpsViewModel(
            appli = appli,
            permissionInitiale = true,
            debounceRechercheMs = 0L,
            debounceRallongeMs = 0L,
            lirePositionGps = { paris },
            rechercherAdresse = { requete, _ ->
                appels++
                when (requete) {
                    "Buttes" -> try {
                        premiere.await()
                    } catch (e: CancellationException) {
                        premiereAnnulee = true
                        throw e
                    }
                    "Buttes-Chaumont" -> listOf(lieuTrouve)
                    "InconnuXYZ" -> emptyList()
                    else -> throw IOException("Réseau indisponible")
                }
            },
            calculerTrajetRouteur = { parcoursFactice(it, 3_600) },
        )
        attendreCondition { vm.etat.value.depart != null }

        // Requête trop courte : reste inactive sans appel
        vm.modifierTexte(ChampTrajet.DESTINATION, "B")
        assertEquals(EtatRechercheAdresse.Inactive, vm.etat.value.etatRecherche)
        assertEquals(0, appels)

        // Chargement en cours puis annulé par la saisie suivante
        vm.modifierTexte(ChampTrajet.DESTINATION, "Buttes")
        attendreCondition { vm.etat.value.etatRecherche is EtatRechercheAdresse.Chargement }

        vm.modifierTexte(ChampTrajet.DESTINATION, "Buttes-Chaumont")
        attendreCondition { vm.etat.value.etatRecherche is EtatRechercheAdresse.Resultats && premiereAnnulee }
        assertTrue(premiereAnnulee)
        val res = vm.etat.value.etatRecherche as EtatRechercheAdresse.Resultats
        assertEquals(listOf(lieuTrouve), res.lieux)

        // État vide
        vm.modifierTexte(ChampTrajet.DESTINATION, "InconnuXYZ")
        attendreCondition { vm.etat.value.etatRecherche is EtatRechercheAdresse.Vide }

        // État erreur
        vm.modifierTexte(ChampTrajet.DESTINATION, "ErreurReseau")
        attendreCondition { vm.etat.value.etatRecherche is EtatRechercheAdresse.Erreur }
        val err = vm.etat.value.etatRecherche as EtatRechercheAdresse.Erreur
        assertTrue("Réseau indisponible" in err.message)

        // Sélection d'un résultat : ferme la recherche et calcule le trajet automatiquement
        vm.selectionnerLieu(lieuTrouve)
        attendreCondition { vm.etat.value.parcours != null }
        assertEquals(EtatRechercheAdresse.Inactive, vm.etat.value.etatRecherche)
        assertEquals(buttesChaumont, vm.etat.value.destination?.point)
        assertEquals("Parc des Buttes-Chaumont", vm.etat.value.texteDestination)
        assertEquals(3_600, vm.etat.value.distanceDirecteMetres)
        assertEquals(3_600, vm.etat.value.distanceActuelleMetres)
    }

    @Test
    fun `appui sur la carte, raccourcis et inversion recalculent automatiquement le trajet`() {
        appli.reglages.enregistrerDomicile(domicile)
        val requetes = mutableListOf<RequeteTrajet>()

        val vm = TrajetGpsViewModel(
            appli = appli,
            permissionInitiale = false,
            debounceRechercheMs = 0L,
            debounceRallongeMs = 0L,
            lirePositionGps = { paris },
            rechercherAdresse = { _, _ -> emptyList() },
            calculerTrajetRouteur = { req ->
                requetes += req
                parcoursFactice(req, 2_800)
            },
        )
        attendreCondition { vm.etat.value.depart != null }

        // Appui sur la carte pose la Destination (champ actif par défaut) et calcule le trajet
        vm.poserPointSurCarte(buttesChaumont)
        attendreCondition { requetes.size == 1 && vm.etat.value.parcours != null }
        assertEquals(domicile, requetes[0].depart)
        assertEquals(buttesChaumont, requetes[0].arrivee)
        assertEquals(OriginePoint.CARTE, vm.etat.value.destination?.origine)

        // Inversion Départ ↔ Destination recalcule dans l'autre sens
        vm.inverserDepartDestination()
        attendreCondition { requetes.size == 2 && vm.etat.value.parcours != null }
        assertEquals(buttesChaumont, requetes[1].depart)
        assertEquals(domicile, requetes[1].arrivee)
        assertEquals(buttesChaumont, vm.etat.value.depart?.point)
        assertEquals(domicile, vm.etat.value.destination?.point)

        // Raccourci Domicile sur Départ puis autorisation GPS -> Ma position sur Destination
        vm.selectionnerChampActif(ChampTrajet.DEPART)
        vm.utiliserDomicile()
        attendreCondition { vm.etat.value.depart?.point == domicile }
        vm.mettreAJourPermissionGps(accordee = true, cibleSiAccordee = ChampTrajet.DESTINATION)
        attendreCondition { vm.etat.value.destination?.point == paris && vm.etat.value.parcours != null }
        assertEquals(OriginePoint.POSITION_GPS, vm.etat.value.destination?.origine)
    }

    @Test
    fun `rallonge par pas de 500 m ne descend jamais sous le direct et active Autre detour`() {
        val requetes = mutableListOf<RequeteTrajet>()
        val vm = TrajetGpsViewModel(
            appli = appli,
            permissionInitiale = true,
            debounceRechercheMs = 0L,
            debounceRallongeMs = 0L,
            lirePositionGps = { paris },
            rechercherAdresse = { _, _ -> emptyList() },
            calculerTrajetRouteur = { req ->
                requetes += req
                val base = req.distanceDirecteMetres ?: 3_000
                parcoursFactice(req, base + req.rallongeMetres)
            },
        )
        attendreCondition { vm.etat.value.depart != null }
        vm.poserPointSurCarte(buttesChaumont)
        attendreCondition { requetes.size == 1 && vm.etat.value.parcours != null }

        assertEquals(3_000, vm.etat.value.distanceDirecteMetres)
        assertEquals(3_000, vm.etat.value.distanceActuelleMetres)
        assertEquals(0, vm.etat.value.rallongeMetres)
        assertFalse(vm.etat.value.peutReduireRallonge)
        assertFalse(vm.etat.value.rallongeActive)
        assertTrue(vm.etat.value.peutAugmenterRallonge)

        // Réduire à 0 ne fait rien et ne lance aucune requête
        vm.ajusterRallonge(-GenerateurWaypoints.PAS_RALLONGE_TRAJET_METRES)
        assertEquals(0, vm.etat.value.rallongeMetres)
        assertEquals(1, requetes.size)

        // « Autre détour » sans rallonge ne fait rien
        vm.autreDetour()
        assertEquals(1, requetes.size)

        // +500 m puis +500 m => rallonge = 1000 m, distance directe conservée à 3000 m
        vm.ajusterRallonge(+GenerateurWaypoints.PAS_RALLONGE_TRAJET_METRES)
        attendreCondition { requetes.size == 2 && vm.etat.value.distanceActuelleMetres == 3_500 }
        vm.ajusterRallonge(+GenerateurWaypoints.PAS_RALLONGE_TRAJET_METRES)
        attendreCondition { requetes.size == 3 && vm.etat.value.distanceActuelleMetres == 4_000 }
        assertEquals(3_000, vm.etat.value.distanceDirecteMetres)
        assertEquals(1_000, vm.etat.value.rallongeMetres)
        assertTrue(vm.etat.value.rallongeActive)
        assertTrue(vm.etat.value.peutReduireRallonge)

        // « Autre détour » incrémente la variante et recalcule avec la même rallonge
        vm.autreDetour()
        attendreCondition { requetes.size == 4 }
        assertEquals(1, requetes.last().variante)
        assertEquals(1_000, requetes.last().rallongeMetres)
        assertEquals(3_000, requetes.last().distanceDirecteMetres)

        // −500 m deux fois revient au trajet direct (0 m) et réinitialise la variante
        vm.ajusterRallonge(-GenerateurWaypoints.PAS_RALLONGE_TRAJET_METRES)
        attendreCondition { requetes.size == 5 && vm.etat.value.rallongeMetres == 500 }
        vm.ajusterRallonge(-GenerateurWaypoints.PAS_RALLONGE_TRAJET_METRES)
        attendreCondition { requetes.size == 6 && vm.etat.value.rallongeMetres == 0 }
        assertEquals(0, vm.etat.value.varianteDetour)
        assertFalse(vm.etat.value.rallongeActive)
        assertFalse(vm.etat.value.peutReduireRallonge)
    }

    @Test
    fun `gere erreur de routage, reprise et points confondus`() {
        var doitEchouer = true
        val vm = TrajetGpsViewModel(
            appli = appli,
            permissionInitiale = true,
            debounceRechercheMs = 0L,
            debounceRallongeMs = 0L,
            lirePositionGps = { paris },
            rechercherAdresse = { _, _ -> emptyList() },
            calculerTrajetRouteur = { req ->
                if (doitEchouer) throw IOException("Pas d'internet")
                val dist = if (req.rallongeMetres > 0) 600 else 2_400
                parcoursFactice(req, dist)
            },
        )
        attendreCondition { vm.etat.value.depart != null }

        // Erreur réseau -> message clair, puis Réessayer réussit
        vm.poserPointSurCarte(buttesChaumont)
        attendreCondition { vm.etat.value.erreurTrajet != null }
        assertNotNull(vm.etat.value.erreurTrajet)
        assertNull(vm.etat.value.parcours)

        doitEchouer = false
        vm.reessayerCalculTrajet()
        attendreCondition { vm.etat.value.parcours != null }
        assertNull(vm.etat.value.erreurTrajet)
        assertEquals(2_400, vm.etat.value.distanceActuelleMetres)

        // Points confondus (< 50 m) : message clair et possibilité d'ajouter +500 m
        val tresProche = GeometrieGps.deplacer(paris, 10.0, 0.0)
        vm.poserPointSurCarte(tresProche)
        attendreCondition { vm.etat.value.erreurTrajet != null }
        assertTrue("même endroit" in vm.etat.value.erreurTrajet.orEmpty())
        assertTrue(vm.etat.value.peutAugmenterRallonge)

        vm.ajusterRallonge(+GenerateurWaypoints.PAS_RALLONGE_TRAJET_METRES)
        attendreCondition { vm.etat.value.parcours != null }
        assertEquals(600, vm.etat.value.distanceActuelleMetres)
    }

    @Test
    fun `etape 2 genere 4 propositions calibrees, reagit au dosage et au profil de vitesses`() {
        val vm = TrajetGpsViewModel(
            appli = appli,
            permissionInitiale = true,
            debounceRechercheMs = 0L,
            debounceRallongeMs = 0L,
            lirePositionGps = { paris },
            rechercherAdresse = { _, _ -> emptyList() },
            calculerTrajetRouteur = { req -> parcoursFactice(req, 4_500) },
        )
        attendreCondition { vm.etat.value.depart != null }

        // Impossible d'ouvrir l'étape 2 avant d'avoir un parcours calculé
        vm.ouvrirPropositions()
        assertEquals(EtapeTrajetGps.TRACE, vm.etat.value.etape)
        assertTrue(vm.etat.value.propositions.isEmpty())

        // Une fois le parcours calculé, les 4 propositions sont prêtes
        vm.poserPointSurCarte(buttesChaumont)
        attendreCondition { vm.etat.value.parcours != null }
        assertEquals(4, vm.etat.value.propositions.size)
        assertEquals(StyleSeanceTrace.entries, vm.etat.value.propositions.map { it.style })
        assertTrue(vm.etat.value.peutContinuerVersPropositions)

        vm.ouvrirPropositions()
        assertEquals(EtapeTrajetGps.PROPOSITIONS, vm.etat.value.etape)

        val base = vm.etat.value.propositions
        val marcheBase = base.first { it.style == StyleSeanceTrace.ALTERNANCE_DOUCE }
            .seance.miseAPlat().filter { it.allure == Allure.MARCHE }.sumOf { it.dureeSecondes }
        val enduranceBase = base.first { it.style == StyleSeanceTrace.ENDURANCE_CONTINUE }

        // + de marche augmente le temps de marche tout en gardant la distance calibrée
        vm.basculerPlusDeMarche()
        assertTrue(vm.etat.value.optionsDosage.plusDeMarche)
        val avecMarche = vm.etat.value.propositions.first { it.style == StyleSeanceTrace.ALTERNANCE_DOUCE }
        val marcheApres = avecMarche.seance.miseAPlat().filter { it.allure == Allure.MARCHE }.sumOf { it.dureeSecondes }
        assertTrue("Attendu plus de marche ($marcheApres > $marcheBase)", marcheApres > marcheBase)
        assertTrue(kotlin.math.abs(avecMarche.distanceEstimeeMetres - 4_500) <= 600)

        // + de footing et + de blocs cumulables
        vm.basculerPlusDeFooting()
        vm.basculerPlusDeBlocs()
        assertEquals(
            OptionsDosageTrace(plusDeMarche = true, plusDeFooting = true, plusDeBlocs = true),
            vm.etat.value.optionsDosage,
        )
        val enduranceAvecBlocs = vm.etat.value.propositions.first { it.style == StyleSeanceTrace.ENDURANCE_CONTINUE }
        assertTrue(enduranceAvecBlocs.seance.nombreEtapesJouees > enduranceBase.seance.nombreEtapesJouees)

        // Réinitialiser restaure les propositions neutres
        vm.reinitialiserDosage()
        assertTrue(vm.etat.value.optionsDosage.estNeutre)
        assertEquals(
            base.map { it.dureeSecondes },
            vm.etat.value.propositions.map { it.dureeSecondes },
        )

        // Un profil de vitesses plus rapide raccourcit la durée pour la même distance
        val dureeAvantProfil = vm.etat.value.propositions.first { it.style == StyleSeanceTrace.ENDURANCE_CONTINUE }.dureeSecondes
        appli.reglages.appliquerProfilVitesses(ProfilVitesses().avecVitesse(Allure.FOOTING, 12.0))
        attendreCondition {
            vm.etat.value.propositions.first { it.style == StyleSeanceTrace.ENDURANCE_CONTINUE }.dureeSecondes < dureeAvantProfil
        }

        // Retour vers l'étape 1 en conservant le trajet calculé
        vm.revenirAuTrajet()
        assertEquals(EtapeTrajetGps.TRACE, vm.etat.value.etape)
        assertEquals(4_500, vm.etat.value.distanceActuelleMetres)
    }

    @Test
    fun `mode point par point conserve le depart, ajoute par carte adresse et raccourcis, annule et efface`() {
        appli.reglages.enregistrerDomicile(domicile)
        val lieu = LieuOsm("Parc des Buttes-Chaumont", "75019 Paris", buttesChaumont)
        val pointCarte = PointGps(48.8700, 2.3650)
        val requetes = mutableListOf<RequeteTrajet>()

        val vm = TrajetGpsViewModel(
            appli = appli,
            permissionInitiale = true,
            debounceRechercheMs = 0L,
            debounceRallongeMs = 0L,
            lirePositionGps = { paris },
            rechercherAdresse = { _, _ -> listOf(lieu) },
            calculerTrajetRouteur = { req ->
                requetes += req
                val pts = if (req.fermerEnBoucle) req.points + req.points.first() else req.points
                ParcoursBoucle(
                    depart = req.depart,
                    points = pts,
                    instructions = emptyList(),
                    distanceTotaleMetres = req.points.size * 1_200 + req.rallongeMetres,
                    source = "Test",
                )
            },
        )
        attendreCondition { vm.etat.value.depart != null }

        // Bascule vers « Point par point » : conserve le départ existant (Ma position)
        vm.changerModeSaisie(ModeSaisieTrajet.POINT_PAR_POINT)
        assertTrue(vm.etat.value.estModePointParPoint)
        assertEquals(listOf(paris), vm.etat.value.pointsParcours.map { it.point })
        assertFalse(vm.etat.value.pretPourCalcul)
        assertEquals(paris, vm.etat.value.pointDepartCarte)
        assertNull(vm.etat.value.pointArriveeCarte)
        assertTrue(vm.etat.value.pointsPassageCarte.isEmpty())
        assertTrue(requetes.isEmpty())

        // 2e point par appui carte -> calcul automatique avec les 2 points
        vm.poserPointSurCarte(pointCarte)
        attendreCondition { requetes.size == 1 && vm.etat.value.parcours != null }
        assertEquals(listOf(paris, pointCarte), requetes.last().points)
        assertFalse(requetes.last().fermerEnBoucle)
        assertEquals(paris, vm.etat.value.pointDepartCarte)
        assertEquals(pointCarte, vm.etat.value.pointArriveeCarte)
        assertTrue(vm.etat.value.pointsPassageCarte.isEmpty())

        // 3e point via recherche d'adresse -> vide le champ et affiche le 2e point en pastille numérotée
        vm.modifierTexteAjoutPoint("Buttes")
        attendreCondition { vm.etat.value.etatRecherche is EtatRechercheAdresse.Resultats }
        vm.selectionnerLieu(lieu)
        attendreCondition { requetes.size == 2 && vm.etat.value.pointsParcours.size == 3 }
        assertEquals("", vm.etat.value.texteAjoutPoint)
        assertEquals(listOf(paris, pointCarte, buttesChaumont), requetes.last().points)
        assertEquals(listOf(pointCarte), vm.etat.value.pointsPassageCarte)
        assertEquals(buttesChaumont, vm.etat.value.pointArriveeCarte)

        // 4e point via raccourci Domicile -> 2 points intermédiaires numérotés
        vm.utiliserDomicile()
        attendreCondition { requetes.size == 3 && vm.etat.value.pointsParcours.size == 4 }
        assertEquals(listOf(paris, pointCarte, buttesChaumont, domicile), requetes.last().points)
        assertEquals(listOf(pointCarte, buttesChaumont), vm.etat.value.pointsPassageCarte)

        // 5e point via Ma position -> 5 points pris en compte
        vm.utiliserMaPosition()
        attendreCondition { requetes.size == 4 && vm.etat.value.pointsParcours.size == 5 }
        assertEquals(5, requetes.last().points.size)

        // Annuler le dernier point recalcule automatiquement avec les 4 points restants
        vm.annulerDernierPoint()
        attendreCondition { requetes.size == 5 && vm.etat.value.pointsParcours.size == 4 }
        assertEquals(listOf(paris, pointCarte, buttesChaumont, domicile), requetes.last().points)

        // Effacer vide la liste et remet le parcours à zéro
        vm.effacerPointsParcours()
        assertTrue(vm.etat.value.pointsParcours.isEmpty())
        assertFalse(vm.etat.value.pretPourCalcul)
        assertNull(vm.etat.value.parcours)
        assertTrue(vm.etat.value.propositions.isEmpty())

        // Pose un point puis retour en mode Départ → Arrivée : conserve le départ existant
        vm.poserPointSurCarte(pointCarte)
        vm.changerModeSaisie(ModeSaisieTrajet.DEPART_DESTINATION)
        assertFalse(vm.etat.value.estModePointParPoint)
        assertEquals(paris, vm.etat.value.depart?.point)
    }

    @Test
    fun `mode point par point ferme en boucle, garde tous les points avec rallonge et plafonne a 25 points`() {
        val requetes = mutableListOf<RequeteTrajet>()
        val p2 = PointGps(48.8700, 2.3650)
        val p3 = buttesChaumont

        val vm = TrajetGpsViewModel(
            appli = appli,
            permissionInitiale = true,
            debounceRechercheMs = 0L,
            debounceRallongeMs = 0L,
            lirePositionGps = { paris },
            rechercherAdresse = { _, _ -> emptyList() },
            calculerTrajetRouteur = { req ->
                requetes += req
                val pts = if (req.fermerEnBoucle) req.points + req.points.first() else req.points
                val base = req.distanceDirecteMetres ?: (if (req.fermerEnBoucle) 5_000 else 3_500)
                ParcoursBoucle(
                    depart = req.depart,
                    points = pts,
                    instructions = emptyList(),
                    distanceTotaleMetres = base + req.rallongeMetres,
                    source = "Test",
                )
            },
        )
        attendreCondition { vm.etat.value.depart != null }

        vm.changerModeSaisie(ModeSaisieTrajet.POINT_PAR_POINT)
        vm.poserPointSurCarte(p2)
        attendreCondition { requetes.size == 1 && vm.etat.value.parcours != null }
        vm.poserPointSurCarte(p3)
        attendreCondition { requetes.size == 2 && vm.etat.value.pointsParcours.size == 3 }
        assertEquals(3_500, vm.etat.value.distanceActuelleMetres)
        assertEquals(listOf(p2), vm.etat.value.pointsPassageCarte)

        // Bascule « Fermer en boucle » : recalcule en boucle fermée avec tous les points
        vm.basculerFermerEnBoucle()
        attendreCondition { requetes.size == 3 && vm.etat.value.distanceActuelleMetres == 5_000 }
        assertTrue(vm.etat.value.fermerEnBoucle)
        assertTrue(requetes.last().fermerEnBoucle)
        assertEquals(listOf(paris, p2, p3), requetes.last().points)
        assertEquals(paris, requetes.last().arrivee)
        assertNull(vm.etat.value.pointArriveeCarte)
        assertEquals(listOf(p2, p3), vm.etat.value.pointsPassageCarte)

        // Rallonge +500 m et « Autre détour » conservent tous les points et la fermeture en boucle
        vm.ajusterRallonge(+GenerateurWaypoints.PAS_RALLONGE_TRAJET_METRES)
        attendreCondition { requetes.size == 4 && vm.etat.value.distanceActuelleMetres == 5_500 }
        assertEquals(listOf(paris, p2, p3), requetes.last().points)
        assertTrue(requetes.last().fermerEnBoucle)
        assertEquals(500, requetes.last().rallongeMetres)

        vm.autreDetour()
        attendreCondition { requetes.size == 5 && requetes.last().variante == 1 }
        assertEquals(listOf(paris, p2, p3), requetes.last().points)
        assertTrue(requetes.last().fermerEnBoucle)
        assertEquals(500, requetes.last().rallongeMetres)

        // Ouverture des 4 propositions calibrées sur la boucle rallongée
        vm.ouvrirPropositions()
        assertEquals(EtapeTrajetGps.PROPOSITIONS, vm.etat.value.etape)
        assertEquals(4, vm.etat.value.propositions.size)
        assertEquals("Boucle · 3 points · +500 m", vm.etat.value.resumeTracePropositions)
        vm.revenirAuTrajet()

        // Plafond strict à 25 points
        for (i in 4..RouteurBoucle.MAX_POINTS_ROUTAGE + 3) {
            vm.poserPointSurCarte(GeometrieGps.deplacer(paris, 200.0 * i, 45.0))
        }
        attendreCondition { vm.etat.value.pointsParcours.size == RouteurBoucle.MAX_POINTS_ROUTAGE }
        assertEquals(RouteurBoucle.MAX_POINTS_ROUTAGE, vm.etat.value.pointsParcours.size)
        assertTrue(vm.etat.value.limitePointsAtteinte)

        // Annuler le dernier libère une place (24 points)
        vm.annulerDernierPoint()
        attendreCondition { vm.etat.value.pointsParcours.size == RouteurBoucle.MAX_POINTS_ROUTAGE - 1 }
        assertFalse(vm.etat.value.limitePointsAtteinte)
    }
}
