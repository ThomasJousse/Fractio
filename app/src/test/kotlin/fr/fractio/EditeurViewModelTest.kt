package fr.fractio

import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.fractio.core.Allure
import fr.fractio.core.Bloc
import fr.fractio.core.Etape
import fr.fractio.core.REPETITIONS_MAX
import fr.fractio.core.REPETITIONS_MIN
import fr.fractio.core.Seance
import fr.fractio.core.TypePartie
import fr.fractio.ui.EditeurViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Tests unitaires dédiés à [EditeurViewModel] (auto-save, fermeture, réordonnancement et édition). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class EditeurViewModelTest {

    private val appli: FractioAppli = ApplicationProvider.getApplicationContext()

    private fun attendre(timeoutMs: Long = 3_000L, condition: () -> Boolean): Boolean {
        val limiteNs = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < limiteNs) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            if (condition()) return true
            Thread.sleep(15)
        }
        return condition()
    }

    private fun creerDansStore(seanceId: String): Pair<ViewModelStore, EditeurViewModel> {
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = EditeurViewModel(appli, seanceId) as T
        }
        val vm = ViewModelProvider(store, factory)[EditeurViewModel::class.java]
        return store to vm
    }

    private fun enregistrerEtCharger(seance: Seance): Pair<ViewModelStore, EditeurViewModel> {
        runBlocking { appli.depot.enregistrer(seance) }
        val (store, vm) = creerDansStore(seance.id)
        assertTrue("La séance doit être chargée", attendre { vm.chargee.value && vm.seance.value != null })
        return store to vm
    }

    private fun seanceEnBase(id: String): Seance? = runBlocking { appli.depot.seance(id) }

    @Test
    fun `chargement charge une seance existante et signale une seance absente`() {
        val seance = Seance(id = "vm-chargement", nom = "Sortie test")
        val (store, vm) = enregistrerEtCharger(seance)
        assertEquals(seance, vm.seance.value)
        assertNull(vm.erreur.value)
        store.clear()

        val (storeAbsente, vmAbsente) = creerDansStore("vm-inexistante")
        assertTrue(attendre { vmAbsente.chargee.value })
        assertNull(vmAbsente.seance.value)
        assertNull(vmAbsente.erreur.value)
        storeAbsente.clear()
    }

    @Test
    fun `renommer tronque a 60 caracteres et enregistre automatiquement apres delai`() {
        val seance = Seance(id = "vm-autosave", nom = "Initiale")
        val (store, vm) = enregistrerEtCharger(seance)

        val nomLong = "  " + "A".repeat(70)
        vm.renommer(nomLong)
        assertEquals(60, vm.seance.value?.nom?.length)

        // Avant l'écoulement du délai de 400 ms, la base conserve encore l'ancien nom.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertEquals("Initiale", seanceEnBase(seance.id)?.nom)

        val nomAttendu = "A".repeat(58)
        assertTrue(
            "L'enregistrement automatique doit persister le nom nettoyé",
            attendre { seanceEnBase(seance.id)?.nom == nomAttendu },
        )
        assertNull(vm.erreur.value)
        store.clear()
    }

    @Test
    fun `modifications rapides sont regroupees et un nom vide devient Sans nom`() {
        val seance = Seance(id = "vm-debounce", nom = "Départ")
        val (store, vm) = enregistrerEtCharger(seance)

        vm.renommer("Premier")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        vm.renommer("   ")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        assertEquals("Départ", seanceEnBase(seance.id)?.nom)

        assertTrue(
            "Le nom vide doit être normalisé en Sans nom lors de la sauvegarde auto",
            attendre { seanceEnBase(seance.id)?.nom == "Sans nom" },
        )
        store.clear()
    }

    @Test
    fun `quitter enregistre immediatement sans attendre le delai`() {
        val seance = Seance(id = "vm-quitter", nom = "Avant quitter")
        val (store, vm) = enregistrerEtCharger(seance)

        vm.renommer("  Après quitter  ")
        vm.quitter()

        assertTrue(
            "quitter() doit persister immédiatement la séance",
            attendre(timeoutMs = 1_500L) { seanceEnBase(seance.id)?.nom == "Après quitter" },
        )
        store.clear()
    }

    @Test
    fun `onCleared enregistre immediatement lors de la fermeture`() {
        val seance = Seance(id = "vm-cleared", nom = "Avant fermeture")
        val (store, vm) = enregistrerEtCharger(seance)

        vm.renommer("Après fermeture")
        store.clear()

        assertTrue(
            "onCleared() doit déclencher la sauvegarde hors viewModelScope",
            attendre(timeoutMs = 1_500L) { seanceEnBase(seance.id)?.nom == "Après fermeture" },
        )
    }

    @Test
    fun `enregistrerPuis ecrit tout de suite et transmet la seance normalisee`() {
        val seance = Seance(id = "vm-puis", nom = "Avant lancement")
        val (store, vm) = enregistrerEtCharger(seance)

        vm.renommer("  Séance prête  ")
        var transmise: Seance? = null
        vm.enregistrerPuis { transmise = it }

        assertTrue(attendre { transmise != null })
        assertEquals("Séance prête", transmise?.nom)
        assertEquals("Séance prête", seanceEnBase(seance.id)?.nom)
        store.clear()
    }

    @Test
    fun `deplacer reordonne les elements de la partie et ignore les indices invalides`() {
        val e1 = Etape(id = "e1", dureeSecondes = 60, allure = Allure.MARCHE)
        val e2 = Etape(id = "e2", dureeSecondes = 120, allure = Allure.FOOTING)
        val e3 = Etape(id = "e3", dureeSecondes = 90, allure = Allure.VITE)
        val seance = Seance(id = "vm-reorder", nom = "Ordre", corps = listOf(e1, e2, e3))
        val (store, vm) = enregistrerEtCharger(seance)

        vm.deplacer(TypePartie.CORPS, 0, 2)
        assertEquals(listOf("e2", "e3", "e1"), vm.seance.value?.corps?.map { it.id })

        vm.deplacer(TypePartie.CORPS, -1, 1)
        vm.deplacer(TypePartie.CORPS, 0, 10)
        vm.deplacer(TypePartie.CORPS, 1, 1)
        assertEquals(listOf("e2", "e3", "e1"), vm.seance.value?.corps?.map { it.id })

        vm.quitter()
        assertTrue(attendre { seanceEnBase(seance.id)?.corps?.map { it.id } == listOf("e2", "e3", "e1") })
        store.clear()
    }

    @Test
    fun `deplacerDansBloc reordonne les etapes du bloc et ignore les indices invalides`() {
        val a = Etape(id = "a", dureeSecondes = 30, allure = Allure.VITE)
        val b = Etape(id = "b", dureeSecondes = 60, allure = Allure.MARCHE)
        val c = Etape(id = "c", dureeSecondes = 45, allure = Allure.TEMPO)
        val bloc = Bloc(id = "b1", repetitions = 4, etapes = listOf(a, b, c))
        val seance = Seance(id = "vm-reorder-bloc", nom = "Ordre bloc", corps = listOf(bloc))
        val (store, vm) = enregistrerEtCharger(seance)

        vm.deplacerDansBloc(TypePartie.CORPS, "b1", 2, 0)
        val blocModifie = vm.seance.value?.corps?.single() as? Bloc
        assertNotNull(blocModifie)
        assertEquals(listOf("c", "a", "b"), blocModifie!!.etapes.map { it.id })

        vm.deplacerDansBloc(TypePartie.CORPS, "b1", 0, 9)
        vm.deplacerDansBloc(TypePartie.CORPS, "b1", -2, 1)
        vm.deplacerDansBloc(TypePartie.CORPS, "b1", 1, 1)
        assertEquals(listOf("c", "a", "b"), (vm.seance.value?.corps?.single() as Bloc).etapes.map { it.id })

        vm.quitter()
        assertTrue(
            attendre {
                (seanceEnBase(seance.id)?.corps?.singleOrNull() as? Bloc)?.etapes?.map { it.id } == listOf("c", "a", "b")
            },
        )
        store.clear()
    }

    @Test
    fun `actions etapes et blocs mettent a jour et bornent les repetitions`() {
        val seance = Seance(id = "vm-edition", nom = "Édition")
        val (store, vm) = enregistrerEtCharger(seance)

        vm.ajouterEtape(TypePartie.ECHAUFFEMENT)
        vm.ajouterBloc(TypePartie.CORPS)
        val echauffementId = vm.seance.value!!.echauffement.single().id
        val bloc = vm.seance.value!!.corps.single() as Bloc
        assertEquals(2, bloc.etapes.size)

        vm.modifierEtape(TypePartie.ECHAUFFEMENT, echauffementId) { it.copy(dureeSecondes = 420) }
        assertEquals(420, (vm.seance.value!!.echauffement.single() as Etape).dureeSecondes)

        val etapeBlocId = bloc.etapes.first().id
        vm.modifierEtape(TypePartie.CORPS, etapeBlocId) { it.copy(allure = Allure.SPRINT) }
        assertEquals(Allure.SPRINT, (vm.seance.value!!.corps.single() as Bloc).etapes.first().allure)

        vm.repetitions(TypePartie.CORPS, bloc.id, REPETITIONS_MIN - 5)
        assertEquals(REPETITIONS_MIN, (vm.seance.value!!.corps.single() as Bloc).repetitions)
        vm.repetitions(TypePartie.CORPS, bloc.id, REPETITIONS_MAX + 5)
        assertEquals(REPETITIONS_MAX, (vm.seance.value!!.corps.single() as Bloc).repetitions)

        vm.ajouterEtapeBloc(TypePartie.CORPS, bloc.id)
        val blocAvecAjout = vm.seance.value!!.corps.single() as Bloc
        assertEquals(3, blocAvecAjout.etapes.size)
        // Dernière étape précédente : MARCHE -> l'étape ajoutée alterne sur VITE.
        assertEquals(Allure.VITE, blocAvecAjout.etapes.last().allure)

        vm.supprimerEtapeBloc(TypePartie.CORPS, bloc.id, etapeBlocId)
        assertEquals(2, (vm.seance.value!!.corps.single() as Bloc).etapes.size)

        vm.supprimer(TypePartie.ECHAUFFEMENT, echauffementId)
        assertTrue(vm.seance.value!!.echauffement.isEmpty())
        store.clear()
    }
}
