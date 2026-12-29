package fr.fractio.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QualiteParcoursTest {

    private val paris = PointGps(48.8566, 2.3522)

    private fun construirePolyligneDense(sommets: List<PointGps>, pasMetres: Double = 10.0): List<PointGps> {
        if (sommets.size < 2) return sommets
        val resultat = mutableListOf(sommets.first())
        for (i in 0 until sommets.lastIndex) {
            val a = sommets[i]
            val b = sommets[i + 1]
            val d = GeometrieGps.distanceMetres(a, b)
            val steps = maxOf(1, (d / pasMetres).toInt())
            for (s in 1..steps) {
                val t = s.toDouble() / steps
                resultat.add(PointGps(a.lat + t * (b.lat - a.lat), a.lon + t * (b.lon - a.lon)))
            }
        }
        return resultat
    }

    @Test
    fun `tauxAutoChevauchement distingue boucle propre, sucette, aller-retour et double boucle`() {
        // 1. Toutes les formes de boucles propres ont un auto-chevauchement quasi nul
        for (forme in FormeBoucle.entries) {
            val boucle = GenerateurWaypoints.boucle(
                depart = paris,
                distanceCibleMetres = 3000.0,
                capDegres = 45.0,
                forme = forme,
            )
            val taux = QualiteParcours.tauxAutoChevauchement(boucle)
            assertTrue(taux < 0.05, "Forme $forme devrait être propre (taux=$taux)")
        }

        // 2. Trajet droit ouvert : 0 %
        val droit = listOf(paris, GeometrieGps.deplacer(paris, 2000.0, 90.0))
        assertEquals(0.0, QualiteParcours.tauxAutoChevauchement(droit), 1e-6)

        // 3. Aller-retour strict (même avec seulement 3 sommets épars ou densifiés) : très élevé (> 0,75)
        val bout = GeometrieGps.deplacer(paris, 1500.0, 0.0)
        val allerRetourEpars = listOf(paris, bout, paris)
        val allerRetourDense = construirePolyligneDense(allerRetourEpars)
        val tauxEpars = QualiteParcours.tauxAutoChevauchement(allerRetourEpars)
        val tauxDense = QualiteParcours.tauxAutoChevauchement(allerRetourDense)
        assertTrue(tauxEpars > 0.75, "Aller-retour épars attendu > 0.75 (taux=$tauxEpars)")
        assertTrue(tauxDense > 0.75, "Aller-retour dense attendu > 0.75 (taux=$tauxDense)")
        assertTrue(abs(tauxEpars - tauxDense) < 0.05, "Rééchantillonnage cohérent : $tauxEpars vs $tauxDense")

        // 4. Sucette (tige de 500 m aller-retour + boucle de ~2000 m) : taux intermédiaire
        val entreeBoucle = GeometrieGps.deplacer(paris, 500.0, 0.0)
        val boucleSommet = GenerateurWaypoints.boucle(entreeBoucle, 2000.0, capDegres = 0.0)
        val sucette = listOf(paris) + boucleSommet + paris
        val tauxSucette = QualiteParcours.tauxAutoChevauchement(sucette)
        assertTrue(
            tauxSucette in 0.15..0.50,
            "Sucette attendue entre 0.15 et 0.50 (taux=$tauxSucette)",
        )
        assertTrue(tauxSucette < tauxEpars)

        // 5. Double boucle (même boucle courue 2 fois) : très élevé (> 0,85)
        val petiteBoucle = GenerateurWaypoints.boucle(paris, 1500.0, capDegres = 90.0)
        val doubleBoucle = petiteBoucle + petiteBoucle.drop(1)
        val tauxDouble = QualiteParcours.tauxAutoChevauchement(doubleBoucle)
        assertTrue(tauxDouble > 0.85, "Double boucle attendue > 0.85 (taux=$tauxDouble)")
    }

    @Test
    fun `tauxRecouvrement evalue identique, sens inverse, partiel, multi-traces et disjoint`() {
        val nord = GenerateurWaypoints.boucle(paris, 3000.0, capDegres = 0.0)
        val sud = GenerateurWaypoints.boucle(paris, 3000.0, capDegres = 180.0)
        val lyon = GenerateurWaypoints.boucle(PointGps(45.7640, 4.8357), 3000.0, capDegres = 0.0)

        // Identique et sens inverse → 100 %
        assertEquals(1.0, QualiteParcours.tauxRecouvrement(nord, listOf(nord)), 1e-6)
        assertEquals(1.0, QualiteParcours.tauxRecouvrement(nord.asReversed(), listOf(nord)), 1e-6)

        // Légèrement décalé (15 m < rayon 35 m) → ~100 %
        val nordDecale = nord.map { GeometrieGps.deplacer(it, 15.0, 90.0) }
        val tauxDecale = QualiteParcours.tauxRecouvrement(nordDecale, listOf(nord))
        assertTrue(tauxDecale > 0.95, "Tracé décalé de 15 m attendu > 0.95 (taux=$tauxDecale)")

        // Complètement ailleurs (Lyon vs Paris) → 0 %
        assertEquals(0.0, QualiteParcours.tauxRecouvrement(nord, listOf(lyon)), 1e-6)

        // Boucle opposée depuis le même départ (Nord vs Sud) → très faible (< 0,10)
        val tauxOppose = QualiteParcours.tauxRecouvrement(sud, listOf(nord))
        assertTrue(tauxOppose < 0.10, "Boucle opposée attendue < 0.10 (taux=$tauxOppose)")

        // Recouvrement multi-traces (union) : tracé composé de la 1re moitié de ref1 + 2e moitié de ref2
        val pEst = GeometrieGps.deplacer(paris, 1000.0, 90.0)
        val pNordEst = GeometrieGps.deplacer(pEst, 1000.0, 0.0)
        val pSudEst = GeometrieGps.deplacer(pEst, 1000.0, 180.0)
        val ref1 = listOf(paris, pEst, pNordEst)
        val ref2 = listOf(pEst, pSudEst)
        val candidatComposite = listOf(paris, pEst, pSudEst)

        val vsRef1Seul = QualiteParcours.tauxRecouvrement(candidatComposite, listOf(ref1))
        val vsRef2Seul = QualiteParcours.tauxRecouvrement(candidatComposite, listOf(ref2))
        val vsDeuxRefs = QualiteParcours.tauxRecouvrement(candidatComposite, listOf(ref1, ref2))

        assertTrue(vsRef1Seul in 0.45..0.60, "Recouvrement partiel ref1 attendu ~0.50 (taux=$vsRef1Seul)")
        assertTrue(vsRef2Seul in 0.45..0.60, "Recouvrement partiel ref2 attendu ~0.50 (taux=$vsRef2Seul)")
        assertTrue(vsDeuxRefs > 0.95, "Union de ref1 + ref2 attendue > 0.95 (taux=$vsDeuxRefs)")
    }

    @Test
    fun `scoreBoucle privilegie boucle propre et inedite sur aller-retour ou boucle repetee`() {
        val cible = 3000.0
        val bouclePropre = GenerateurWaypoints.boucle(paris, cible, capDegres = 0.0)
        val boucleInedite = GenerateurWaypoints.boucle(paris, cible, capDegres = 180.0)
        val allerRetour = listOf(paris, GeometrieGps.deplacer(paris, 1500.0, 90.0), paris)

        // Boucle idéale (distance exacte, 0 auto-chevauchement, aucune référence)
        val evalIdeale = QualiteParcours.evaluerBoucle(bouclePropre, cible, cible)
        assertTrue(evalIdeale.score > 0.95, "Score idéal attendu > 0.95 (${evalIdeale.score})")
        assertEquals(0.0, evalIdeale.ecartRelatifDistance, 1e-6)
        assertEquals(0.0, evalIdeale.tauxRecouvrement, 1e-6)

        // Boucle propre (même avec 15 % d'écart distance) bat largement un aller-retour à distance exacte
        val scorePropreDecale = QualiteParcours.scoreBoucle(bouclePropre, cible * 1.15, cible)
        val scoreAllerRetour = QualiteParcours.scoreBoucle(allerRetour, cible, cible)
        assertTrue(
            scorePropreDecale > scoreAllerRetour,
            "Boucle propre ($scorePropreDecale) doit battre aller-retour ($scoreAllerRetour)",
        )

        // Boucle inédite (même avec 15 % d'écart) bat largement la boucle déjà vue à distance exacte
        val scoreInedite = QualiteParcours.scoreBoucle(
            points = boucleInedite,
            distanceReelleMetres = cible * 1.15,
            distanceCibleMetres = cible,
            tracesDejaVues = listOf(bouclePropre),
        )
        val scoreRepetee = QualiteParcours.scoreBoucle(
            points = bouclePropre,
            distanceReelleMetres = cible,
            distanceCibleMetres = cible,
            tracesDejaVues = listOf(bouclePropre),
        )
        assertTrue(
            scoreInedite > scoreRepetee,
            "Boucle inédite ($scoreInedite) doit battre boucle répétée ($scoreRepetee)",
        )

        // Monotonie sur la distance même pour de grands écarts (pas de saturation à 0)
        val scoreLoin = QualiteParcours.scoreBoucle(bouclePropre, cible * 3.0, cible)
        val scoreTresLoin = QualiteParcours.scoreBoucle(bouclePropre, cible * 4.0, cible)
        assertTrue(scoreLoin > scoreTresLoin && scoreTresLoin > 0.0)

        // Surcharge ParcoursBoucle cohérente
        val parcours = ParcoursBoucle(paris, boucleInedite, emptyList(), 3100)
        assertEquals(
            QualiteParcours.scoreBoucle(boucleInedite, 3100.0, cible, listOf(bouclePropre)),
            QualiteParcours.scoreBoucle(parcours, cible, listOf(bouclePropre)),
            1e-9,
        )
    }

    @Test
    fun `cas limites renvoient zero sans erreur`() {
        val unPoint = listOf(paris)
        val confondus = listOf(paris, paris, paris)
        val minuscule = listOf(paris, GeometrieGps.deplacer(paris, 10.0, 0.0), paris)

        assertEquals(0.0, QualiteParcours.tauxAutoChevauchement(emptyList()))
        assertEquals(0.0, QualiteParcours.tauxAutoChevauchement(unPoint))
        assertEquals(0.0, QualiteParcours.tauxAutoChevauchement(confondus))
        assertEquals(0.0, QualiteParcours.tauxAutoChevauchement(minuscule))
        assertEquals(0.0, QualiteParcours.tauxAutoChevauchement(listOf(paris, GeometrieGps.deplacer(paris, 1000.0, 0.0)), rayonMetres = 0.0))

        assertEquals(0.0, QualiteParcours.tauxRecouvrement(emptyList(), listOf(listOf(paris))))
        assertEquals(0.0, QualiteParcours.tauxRecouvrement(unPoint, emptyList()))
        assertEquals(0.0, QualiteParcours.tauxRecouvrement(unPoint, listOf(emptyList())))
        assertEquals(0.0, QualiteParcours.tauxRecouvrement(listOf(paris, paris), listOf(listOf(paris)), rayonMetres = -5.0))

        assertEquals(0.0, QualiteParcours.scoreBoucle(emptyList(), 3000.0, 3000.0))
        assertEquals(0.0, QualiteParcours.scoreBoucle(unPoint, 3000.0, 3000.0))
        assertEquals(0.0, QualiteParcours.scoreBoucle(listOf(paris, paris), 0.0, 3000.0))
        assertEquals(0.0, QualiteParcours.scoreBoucle(listOf(paris, paris), 3000.0, 0.0))
    }
}
