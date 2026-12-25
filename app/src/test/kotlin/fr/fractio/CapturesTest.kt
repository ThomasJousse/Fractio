package fr.fractio

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.Bloc
import fr.fractio.core.DirectionVirage
import fr.fractio.core.Etape
import fr.fractio.core.EtatGuidage
import fr.fractio.core.InstructionGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Programme
import fr.fractio.core.Seance
import fr.fractio.core.Sortie
import fr.fractio.core.miseAPlat
import fr.fractio.sortie.SortieEnDirect
import fr.fractio.ui.EcranDetailPlan
import fr.fractio.ui.EcranEditeur
import fr.fractio.ui.EcranJournal
import fr.fractio.ui.EcranProgrammes
import fr.fractio.ui.EcranReglages
import fr.fractio.ui.EcranSeances
import fr.fractio.ui.EcranSortie
import fr.fractio.ui.ThemeFractio
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Captures d'écran des principaux écrans, pour relire le rendu sans téléphone. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class CapturesTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()

    private val fractionne = Seance(
        nom = "Fractionné 6 × 1 min",
        echauffement = listOf(Etape(dureeSecondes = 600, allure = Allure.FOOTING)),
        corps = listOf(
            Bloc(repetitions = 6, etapes = listOf(Etape(dureeSecondes = 60, allure = Allure.VITE), Etape(dureeSecondes = 60, allure = Allure.MARCHE))),
            Etape(dureeSecondes = 180, allure = Allure.TEMPO),
        ),
        retourAuCalme = listOf(Etape(dureeSecondes = 300, allure = Allure.MARCHE)),
    )
    private val pyramide = Seance(
        nom = "Pyramide du dimanche",
        echauffement = listOf(Etape(dureeSecondes = 480, allure = Allure.FOOTING)),
        corps = listOf(Bloc(repetitions = 3, etapes = listOf(Etape(dureeSecondes = 30, allure = Allure.SPRINT), Etape(dureeSecondes = 90, allure = Allure.FOOTING)))),
        retourAuCalme = listOf(Etape(dureeSecondes = 300, allure = Allure.MARCHE)),
    )
    private val tempo = Seance(
        nom = "Tempo long",
        echauffement = listOf(Etape(dureeSecondes = 900, allure = Allure.FOOTING)),
        corps = listOf(Etape(dureeSecondes = 1200, allure = Allure.TEMPO)),
        retourAuCalme = listOf(Etape(dureeSecondes = 600, allure = Allure.MARCHE)),
    )

    private fun capturer(nom: String, sombre: Boolean = false, contenu: @Composable () -> Unit) {
        compose.setContent { ThemeFractio(sombre = sombre, contenu = contenu) }
        compose.waitForIdle()
        Thread.sleep(300)
        compose.waitForIdle()
        // Rendu logiciel de la fenêtre entière.
        val vue = compose.activity.window.decorView
        val image = Bitmap.createBitmap(vue.width, vue.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { vue.draw(Canvas(image)) }
        val dossier = File("build/captures").apply { mkdirs() }
        File(dossier, "$nom.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun remplir() = runBlocking {
        appli.depot.enregistrer(fractionne)
        appli.depot.enregistrer(pyramide)
        appli.depot.enregistrer(tempo)
        val jour = 86_400_000L
        val base = 1_765_000_000_000L
        appli.depot.ajouterSortie(
            Sortie(
                debutEpochMs = base,
                nomSeance = fractionne.nom,
                terminee = true,
                dureeSecondes = 1860,
                distanceMetres = 3850,
            ),
        )
        appli.depot.ajouterSortie(
            Sortie(
                debutEpochMs = base + 2 * jour,
                nomSeance = pyramide.nom,
                terminee = false,
                etapeAtteinte = "Corps · étape 5 sur 8 · Sprint 3 / 3",
                dureeSecondes = 1112,
            ),
        )
        appli.depot.ajouterSortie(Sortie(debutEpochMs = base + 4 * jour, nomSeance = tempo.nom, terminee = true, dureeSecondes = 2700))
    }

    @Test
    fun seances() {
        remplir()
        capturer("1-seances") { EcranSeances(onOuvrir = {}, onDemarrer = {}) }
    }

    @Test
    fun seancesVide() = capturer("2-seances-vide") { EcranSeances(onOuvrir = {}, onDemarrer = {}) }

    @Test
    fun editeur() {
        remplir()
        capturer("3-editeur") { EcranEditeur(fractionne.id, 0, onRetour = {}, onDemarrer = {}) }
    }

    @Test
    fun journal() {
        remplir()
        capturer("4-journal") { EcranJournal() }
    }

    @Test
    fun reglages() = capturer("5-reglages") { EcranReglages() }

    @Test
    fun sortie() {
        val p = Programme(fractionne.miseAPlat())
        val t = 10_000L + 600_000L + 2 * 120_000L + 22_000L // Vite, 3 / 6
        val vue = SortieEnDirect.Vue.EnCours(fractionne.nom, p.etatA(t), p.etapes[6], p.etapes.size, false)
        capturer("6-sortie") { EcranSortie(vue, onFermer = {}) }
    }

    @Test
    fun sortieMarche() {
        val p = Programme(fractionne.miseAPlat())
        val t = 10_000L + 600_000L + 2 * 120_000L + 75_000L
        val vue = SortieEnDirect.Vue.EnCours(fractionne.nom, p.etatA(t), p.etapes[7], p.etapes.size, false)
        capturer("7-sortie-marche") { EcranSortie(vue, onFermer = {}) }
    }

    @Test
    fun compteARebours() {
        val p = Programme(fractionne.miseAPlat())
        val vue = SortieEnDirect.Vue.EnCours(fractionne.nom, p.etatA(3_400), p.etapes[0], p.etapes.size, false)
        capturer("8-depart") { EcranSortie(vue, onFermer = {}) }
    }

    @Test
    fun fin() {
        val vue = SortieEnDirect.Vue.Finie(fractionne.nom, true, 1860, null)
        capturer("9-fin") { EcranSortie(vue, onFermer = {}) }
    }

    @Test
    fun programmes() {
        appli.reglages.basculerSeanceProgramme("cat-plan-premiers-pas-s1-1", faiteParJournal = false)
        appli.reglages.basculerSeanceProgramme("cat-plan-premiers-pas-s1-2", faiteParJournal = false)
        capturer("10-programmes") { EcranProgrammes(onOuvrirPlan = {}, onDemarrer = {}, onPersonnaliser = {}) }
    }

    @Test
    fun detailPlan() {
        appli.reglages.basculerSeanceProgramme("cat-plan-premiers-pas-s1-1", faiteParJournal = false)
        appli.reglages.basculerSeanceProgramme("cat-plan-premiers-pas-s1-2", faiteParJournal = false)
        capturer("11-detail-plan") {
            EcranDetailPlan("cat-plan-premiers-pas", onRetour = {}, onDemarrer = {}, onPersonnaliser = {})
        }
    }

    @Test
    fun circuits() {
        compose.setContent { ThemeFractio { EcranProgrammes(onOuvrirPlan = {}, onDemarrer = {}, onPersonnaliser = {}) } }
        compose.waitForIdle()
        compose.onNodeWithText("Circuits (", substring = true, useUnmergedTree = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Circuit Découverte 30/90", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        Thread.sleep(300)
        compose.waitForIdle()
        val vue = compose.activity.window.decorView
        val image = Bitmap.createBitmap(vue.width, vue.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { vue.draw(Canvas(image)) }
        val dossier = File("build/captures").apply { mkdirs() }
        File(dossier, "12-circuits.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun seancesSombre() {
        remplir()
        capturer("13-seances-sombre", sombre = true) { EcranSeances(onOuvrir = {}, onDemarrer = {}) }
    }

    @Test
    fun programmesSombre() {
        runBlocking {
            val maintenant = System.currentTimeMillis()
            val jour = 86_400_000L
            // 5 sorties récentes sur les 10 derniers jours avec progression de vitesse → Intermédiaire + En plein élan
            appli.depot.ajouterSortie(Sortie(debutEpochMs = maintenant - 1 * jour, nomSeance = "Endurance 35 min", terminee = true, dureeSecondes = 35 * 60, distanceMetres = 5500))
            appli.depot.ajouterSortie(Sortie(debutEpochMs = maintenant - 3 * jour, nomSeance = "Endurance 35 min", terminee = true, dureeSecondes = 35 * 60, distanceMetres = 5300))
            appli.depot.ajouterSortie(Sortie(debutEpochMs = maintenant - 5 * jour, nomSeance = "Endurance 32 min", terminee = true, dureeSecondes = 32 * 60, distanceMetres = 4500))
            appli.depot.ajouterSortie(Sortie(debutEpochMs = maintenant - 7 * jour, nomSeance = "Endurance 30 min", terminee = true, dureeSecondes = 30 * 60, distanceMetres = 4200))
            appli.depot.ajouterSortie(Sortie(debutEpochMs = maintenant - 9 * jour, nomSeance = "Endurance 30 min", terminee = true, dureeSecondes = 30 * 60, distanceMetres = 4150))
        }
        appli.reglages.changerVitesse(Allure.FOOTING, 9.4)
        capturer("14-programmes-sombre", sombre = true) {
            EcranProgrammes(onOuvrirPlan = {}, onDemarrer = {}, onPersonnaliser = {})
        }
    }

    @Test
    fun sortieSombre() {
        val p = Programme(fractionne.miseAPlat())
        val t = 10_000L + 600_000L + 2 * 120_000L + 22_000L // Vite, 3 / 6
        val depart = PointGps(48.8566, 2.3522)
        val instr = InstructionGps(DirectionVirage.DROITE, "Rue Victor Hugo", depart, 1200.0)
        val parcours = ParcoursBoucle(depart, listOf(depart, PointGps(48.858, 2.354)), listOf(instr), 3600)
        val guidage = EtatGuidage(parcours, depart, instr, 40, 1450, 2150, horsParcours = false)
        val vue = SortieEnDirect.Vue.EnCours(fractionne.nom, p.etatA(t), p.etapes[6], p.etapes.size, false, guidage)
        capturer("15-sortie-sombre", sombre = true) { EcranSortie(vue, onFermer = {}) }
    }

    @Test
    fun reglagesSombre() {
        appli.reglages.changerModeTheme(fr.fractio.donnees.ModeTheme.SOMBRE)
        capturer("16-reglages-sombre", sombre = true) { EcranReglages() }
    }
}
