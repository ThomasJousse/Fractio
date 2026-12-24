package fr.fractio.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MoteurTest {

    private fun e(min: Int, s: Int, allure: Allure) = Etape(dureeSecondes = min * 60 + s, allure = allure)

    /** Séance type 1 : 10 min footing, 6 × (1 min Vite / 1 min Marche), 5 min marche. */
    private val fractionne = Seance(
        nom = "Fractionné 6 × 1 min",
        echauffement = listOf(e(10, 0, Allure.FOOTING)),
        corps = listOf(Bloc(repetitions = 6, etapes = listOf(e(1, 0, Allure.VITE), e(1, 0, Allure.MARCHE)))),
        retourAuCalme = listOf(e(5, 0, Allure.MARCHE)),
    )

    /** Séance type 2 : étapes et blocs mêlés, sans retour au calme. */
    private val pyramide = Seance(
        nom = "Pyramide",
        echauffement = listOf(e(8, 0, Allure.FOOTING), Bloc(repetitions = 3, etapes = listOf(e(0, 20, Allure.SPRINT)))),
        corps = listOf(
            e(3, 0, Allure.TEMPO),
            Bloc(repetitions = 2, etapes = listOf(e(0, 45, Allure.VITE), e(0, 30, Allure.FOOTING), e(0, 15, Allure.SPRINT))),
            e(2, 0, Allure.MARCHE),
        ),
    )

    /** Séance type 3 : une seule étape, dans le retour au calme. */
    private val marche = Seance(nom = "Marche", retourAuCalme = listOf(e(30, 0, Allure.MARCHE)))

    @Test
    fun `fractionne - ordre, positions et duree`() {
        val etapes = fractionne.miseAPlat()
        assertEquals(14, etapes.size)
        assertEquals(14, fractionne.nombreEtapesJouees)
        assertEquals(27 * 60, fractionne.dureeTotaleSecondes)
        assertEquals(27 * 60, etapes.last().finSecondes)

        val attendu = listOf(Allure.FOOTING) +
            List(6) { listOf(Allure.VITE, Allure.MARCHE) }.flatten() +
            listOf(Allure.MARCHE)
        assertEquals(attendu, etapes.map { it.allure })

        assertNull(etapes[0].position)
        assertEquals((1..6).flatMap { listOf(Position(it, 6), Position(it, 6)) }, etapes.subList(1, 13).map { it.position })
        assertNull(etapes[13].position)

        // Débuts enchaînés sans trou
        etapes.zipWithNext().forEach { (a, b) -> assertEquals(a.finSecondes, b.debutSecondes) }
        assertEquals(listOf(0, 600, 660, 720), etapes.take(4).map { it.debutSecondes })

        // Parties et premières étapes
        assertEquals(listOf(0, 1, 13), etapes.filter { it.premiereDeLaPartie }.map { it.index })
        assertEquals(TypePartie.CORPS, etapes[12].partie)
        assertEquals(TypePartie.RETOUR_AU_CALME, etapes[13].partie)
    }

    @Test
    fun `pyramide - blocs meles aux etapes, partie vide`() {
        val etapes = pyramide.miseAPlat()
        assertEquals(1 + 3 + 1 + 6 + 1, etapes.size)
        assertEquals(8 * 60 + 60 + 180 + 2 * 90 + 120, pyramide.dureeTotaleSecondes)
        assertEquals(pyramide.dureeTotaleSecondes, etapes.last().finSecondes)
        assertEquals(
            listOf(
                Allure.FOOTING, Allure.SPRINT, Allure.SPRINT, Allure.SPRINT,
                Allure.TEMPO, Allure.VITE, Allure.FOOTING, Allure.SPRINT, Allure.VITE, Allure.FOOTING, Allure.SPRINT,
                Allure.MARCHE,
            ),
            etapes.map { it.allure },
        )
        assertEquals(listOf(Position(1, 3), Position(2, 3), Position(3, 3)), etapes.subList(1, 4).map { it.position })
        assertEquals(listOf(1, 1, 1, 2, 2, 2), etapes.subList(5, 11).map { it.position!!.numero })
        assertTrue(etapes.none { it.partie == TypePartie.RETOUR_AU_CALME })
        assertEquals(listOf(0, 4), etapes.filter { it.premiereDeLaPartie }.map { it.index })
    }

    @Test
    fun `marche - seule etape dans le retour au calme`() {
        val etapes = marche.miseAPlat()
        assertEquals(1, etapes.size)
        assertEquals(TypePartie.RETOUR_AU_CALME, etapes[0].partie)
        assertTrue(etapes[0].premiereDeLaPartie)
        assertEquals(1800, marche.dureeTotaleSecondes)
    }

    @Test
    fun `seance sans etape n'est pas jouable`() {
        assertFalse(Seance(nom = "Vide").estJouable)
        assertFalse(Seance(nom = "Bloc vide", corps = listOf(Bloc(repetitions = 3, etapes = emptyList()))).estJouable)
        assertTrue(marche.estJouable)
    }

    @Test
    fun `signaux du fractionne`() {
        val p = Programme(fractionne.miseAPlat())
        val s = p.signaux
        assertIs<Signal.Depart>(s[0])
        assertEquals(listOf(7000L, 8000L, 9000L), s.subList(1, 4).map { (it as Signal.Bip).instantMs })
        val debut = s[4] as Signal.DebutEtape
        assertEquals(10_000L, debut.instantMs)
        assertEquals(0, debut.etape.index)

        // Footing 10 min : mi-étape à 5 min, « 5 minutes restantes »
        val mi = s.filterIsInstance<Signal.MiEtape>()
        assertEquals(2, mi.size) // footing 10 min et marche 5 min ; pas les étapes de 1 min
        assertEquals(10_000L + 300_000L, mi[0].instantMs)
        assertEquals(300, mi[0].restantSecondes)

        assertEquals(14, s.count { it is Signal.DebutEtape })
        assertEquals(3 + 14 * 3, s.count { it is Signal.Bip })
        val fin = s.last() as Signal.Fin
        assertEquals(10_000L + 27 * 60_000L, fin.instantMs)
        assertEquals(27 * 60, fin.dureeSecondes)

        // Trié dans le temps
        assertEquals(s.sortedBy { it.instantMs }, s)
        // Les 3 bips précèdent chaque changement d'étape
        val bipsAvantVite = s.filterIsInstance<Signal.Bip>().map { it.instantMs }.filter { it in 607_000L..609_000L }
        assertEquals(listOf(607_000L, 608_000L, 609_000L), bipsAvantVite)
    }

    @Test
    fun `mi-etape d'une duree impaire`() {
        val p = Programme(Seance(nom = "x", corps = listOf(Etape(dureeSecondes = 125, allure = Allure.TEMPO))).miseAPlat())
        val mi = p.signaux.filterIsInstance<Signal.MiEtape>().single()
        assertEquals(10_000L + 62_000L, mi.instantMs)
        assertEquals(63, mi.restantSecondes)
        // Pile 2 minutes : pas de mi-étape
        val p2 = Programme(Seance(nom = "y", corps = listOf(Etape(dureeSecondes = 120, allure = Allure.TEMPO))).miseAPlat())
        assertTrue(p2.signaux.none { it is Signal.MiEtape })
    }

    @Test
    fun `etat a un instant donne`() {
        val p = Programme(fractionne.miseAPlat())
        val avant = p.etatA(3_000)
        assertIs<Programme.Etat.CompteARebours>(avant)
        assertEquals(7_000L, avant.restantMs)

        val pendant = p.etatA(10_000L + 600_000L + 61_500L) // 2e étape du bloc : Marche, 1/6, 30,5 s écoulées
        assertIs<Programme.Etat.EnCours>(pendant)
        assertEquals(Allure.MARCHE, pendant.etape.allure)
        assertEquals(Position(1, 6), pendant.etape.position)
        assertEquals(58_500L, pendant.restantEtapeMs)
        assertEquals(27 * 60_000L - 661_500L, pendant.totalRestantMs)

        val pile = p.etatA(10_000L + 600_000L) // pile au début de la 1re étape Vite
        assertIs<Programme.Etat.EnCours>(pile)
        assertEquals(1, pile.etape.index)

        assertIs<Programme.Etat.Terminee>(p.etatA(p.finMs))
        assertEquals(p.signaux.size, p.premierSignalApres(p.finMs))
        assertEquals(1, p.premierSignalApres(0))
    }

    @Test
    fun `annonces`() {
        val etapes = fractionne.miseAPlat()
        assertEquals("Footing, 10 minutes", Annonces.etape(etapes[0]))
        assertEquals("Vite, 1 minute, 3 sur 6", Annonces.etape(etapes[5]))
        assertEquals("Mi-étape, 5 minutes restantes", Annonces.miEtape(300))
        assertEquals("Mi-étape, 1 minute restante", Annonces.miEtape(60))
        assertEquals("Mi-étape, 1 heure restante", Annonces.miEtape(3600))
        assertEquals("Séance terminée, 42 minutes", Annonces.fin(42 * 60))
        assertEquals("Départ dans 10 secondes", Annonces.depart())
        assertEquals("Corps de séance", Annonces.partie(TypePartie.CORPS))
        val p = Programme(etapes)
        assertEquals("Marche, 40 secondes restantes, 1 sur 6", Annonces.recalage(p.etatA(10_000L + 660_000L + 20_000L)))
        assertNull(Annonces.recalage(p.etatA(p.finMs + 1)))
    }

    @Test
    fun `durees`() {
        assertEquals("1 minute 30", Duree.parlee(90))
        assertEquals("45 secondes", Duree.parlee(45))
        assertEquals("1 heure 5 minutes", Duree.parlee(3900))
        assertEquals("1:05", Duree.chrono(65))
        assertEquals("1:02:30", Duree.chrono(3750))
        assertEquals("2 min 30", Duree.courte(150))
        assertEquals("1 h 05", Duree.courte(3900))
        assertEquals("0:01", Duree.chronoRestant(1))
        assertEquals(90, Duree.lire("1:30"))
        assertEquals(300, Duree.lire("5"))
        assertNull(Duree.lire("1:75"))
    }

    @Test
    fun `description de l'etape atteinte`() {
        val etapes = fractionne.miseAPlat()
        assertEquals("Corps · étape 6 sur 14 · Vite 3 / 6", etapes[5].description(etapes.size))
        assertEquals("Échauffement · étape 1 sur 14 · Footing", etapes[0].description(etapes.size))
    }

    @Test
    fun `dupliquer change tous les identifiants`() {
        val copie = fractionne.dupliquer("Copie")
        assertEquals(fractionne.dureeTotaleSecondes, copie.dureeTotaleSecondes)
        val ids = { s: Seance -> TypePartie.entries.flatMap { s.partie(it) }.flatMap { el -> listOf(el.id) + ((el as? Bloc)?.etapes?.map { it.id } ?: emptyList()) } + s.id }
        assertTrue(ids(fractionne).intersect(ids(copie).toSet()).isEmpty())
    }
}
