package fr.fractio.sortie

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import fr.fractio.core.AnnoncesGps
import fr.fractio.core.COMPTE_A_REBOURS_SECONDES
import fr.fractio.core.GeometrieGps
import fr.fractio.core.GuidageGps
import fr.fractio.core.ParcoursBoucle
import fr.fractio.core.PointGps
import fr.fractio.core.Programme
import fr.fractio.donnees.Reglages
import fr.fractio.gps.CapteurGps
import fr.fractio.gps.MesureGps
import fr.fractio.gps.RouteurBoucle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Pilote le flux GPS, la calibration, les annonces directionnelles et les recalculs en sortie. */
internal class SortieGpsControleur(
    private val context: Context,
    private val scope: CoroutineScope,
    private val reglages: Reglages,
    private val powerManager: PowerManager,
    private val estActive: (SortieActive) -> Boolean,
    private val enAppel: () -> Boolean,
    private val direSecondaire: (String) -> Unit,
    private val reveiller: () -> Unit,
    private val fluxGps: (Context) -> Flow<MesureGps> = CapteurGps::suivre,
    private val recalculerRetour: suspend (
        position: PointGps,
        destination: PointGps,
        distanceRestanteCibleMetres: Double,
        capActuelDegres: Double,
        cleOrs: String,
    ) -> ParcoursBoucle = RouteurBoucle::recalculerRetour,
    private val recalculerSuite: suspend (
        position: PointGps,
        parcoursActif: ParcoursBoucle,
        destination: PointGps,
        avancementParcoursMetres: Double,
        cleOrs: String,
    ) -> ParcoursBoucle = RouteurBoucle::recalculerSuiteParcours,
) {
    private var jobGps: Job? = null
    private var jobRecalcul: Job? = null
    private var compteurRecalcul = 0L

    fun demarrer(a: SortieActive, guidage: GuidageGps) {
        jobGps?.cancel()
        jobGps = scope.launch { suivreGps(a, guidage) }
    }

    fun arreter() {
        jobGps?.cancel()
        jobRecalcul?.cancel()
    }

    private suspend fun suivreGps(a: SortieActive, guidage: GuidageGps) {
        var derniereMesure: MesureGps? = null
        var derniereSauvegardeMs = SystemClock.elapsedRealtime()
        fluxGps(context).collect { mesure ->
            if (!estActive(a)) return@collect
            val t = SystemClock.elapsedRealtime() - a.departElapsedMs
            val etat = a.programme.etatA(t)
            if (etat !is Programme.Etat.EnCours) return@collect
            val ecouleSeanceMs = (t - COMPTE_A_REBOURS_SECONDES * 1000L).coerceAtLeast(0L)
            val ecouleSeanceS = (ecouleSeanceMs / 1000L).toInt()
            val allureCourante = etat.etape.allure

            a.stats.enregistrerPoint(
                point = mesure.point,
                precisionMetres = mesure.precisionMetres,
                altitudeMetres = mesure.altitudeMetres,
                instantElapsedMs = mesure.instantElapsedMs,
                ecouleSeanceSecondes = ecouleSeanceMs / 1000.0,
                allureCourante = allureCourante,
            )

            if (mesure.precisionMetres <= 20f) {
                val prec = derniereMesure
                if (prec != null) {
                    val dtS = (mesure.instantElapsedMs - prec.instantElapsedMs) / 1000.0
                    val d = GeometrieGps.distanceMetres(prec.point, mesure.point)
                    a.calibration.enregistrerSegment(allureCourante, d, dtS, mesure.precisionMetres)
                }
                derniereMesure = mesure
            }

            val maintenantMs = SystemClock.elapsedRealtime()
            if (maintenantMs - derniereSauvegardeMs >= INTERVALLE_SAUVEGARDE_REPRISE_MS) {
                derniereSauvegardeMs = maintenantMs
                sauverRepriseSortie(reglages, a.versReprise(), asynchrone = true)
            }

            val evenements = guidage.mettreAJour(
                position = mesure.point,
                precisionMetres = mesure.precisionMetres,
                instantMs = mesure.instantElapsedMs,
                ecouleSeanceSecondes = ecouleSeanceS,
                programme = a.programme,
                vitesses = reglages.profilVitesses.value,
            )
            val appelActif = enAppel()
            for (ev in evenements) {
                when (ev) {
                    is GuidageGps.Evenement.Annonce -> {
                        if (!appelActif) direSecondaire(ev.texte)
                    }
                    is GuidageGps.Evenement.RecalculHorsParcours -> {
                        lancerRecalcul(a, guidage, ev.position, ev.distanceRestanteCibleMetres, ev.capDegres, estAjustement = false)
                    }
                    is GuidageGps.Evenement.AjusterFinBoucle -> {
                        lancerRecalcul(a, guidage, ev.position, ev.distanceRestanteCibleMetres, ev.capDegres, estAjustement = true)
                    }
                }
            }
            if (powerManager.isInteractive) reveiller()
        }
    }

    private fun lancerRecalcul(
        a: SortieActive,
        guidage: GuidageGps,
        position: PointGps,
        distanceRestanteCibleMetres: Double,
        capDegres: Double,
        estAjustement: Boolean,
    ) {
        val destination = a.destination ?: run {
            guidage.recalculEnCours = false
            reveiller()
            return
        }
        val parcoursCourant = a.parcoursActif
        val avancement = parcoursCourant?.let { p ->
            (p.distanceTotaleMetres - guidage.etatCourant().distanceRestanteParcoursMetres).toDouble().coerceAtLeast(0.0)
        } ?: 0.0
        val idRecalcul = ++compteurRecalcul
        jobRecalcul?.cancel()
        jobRecalcul = scope.launch {
            try {
                val nouveau = if (!estAjustement && parcoursCourant != null && parcoursCourant.points.size >= 2) {
                    recalculerSuite(
                        position,
                        parcoursCourant,
                        destination,
                        avancement,
                        reglages.cleOrs,
                    )
                } else {
                    recalculerRetour(
                        position,
                        destination,
                        distanceRestanteCibleMetres,
                        capDegres,
                        reglages.cleOrs,
                    )
                }
                if (!estActive(a)) return@launch
                a.parcoursActif = nouveau
                guidage.remplacerParcours(nouveau, SystemClock.elapsedRealtime())
                a.stats.enregistrerRecalcul()
                sauverRepriseSortie(reglages, a.versReprise())
                if (!enAppel()) {
                    direSecondaire(
                        if (estAjustement) AnnoncesGps.ajustementFinBoucle() else AnnoncesGps.parcoursRecalcule(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val motif = if (estAjustement) "ajustement" else "hors parcours"
                Log.w(TAG, "Échec du recalcul GPS ($motif : ${e::class.simpleName})")
                if (estActive(a) && !estAjustement && !enAppel()) {
                    direSecondaire(AnnoncesGps.horsParcoursHorsLigne())
                }
            } finally {
                if (idRecalcul == compteurRecalcul) {
                    guidage.recalculEnCours = false
                    reveiller()
                }
            }
        }
    }

    companion object {
        private const val TAG = "FractioSortieGps"
        private const val INTERVALLE_SAUVEGARDE_REPRISE_MS = 15_000L
    }
}
