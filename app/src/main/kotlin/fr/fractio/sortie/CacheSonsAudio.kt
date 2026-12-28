package fr.fractio.sortie

import android.content.Context
import android.media.SoundPool
import fr.fractio.core.Allure
import fr.fractio.core.Sons
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

private const val VERSION_SONS = 1

internal data class SonsCharges(
    val idsAllure: Map<Allure, Int>,
    val idBip: Int,
)

/** Génère (avec cache disque) puis charge dans [soundPool] les 5 sons d'allure et le bip de décompte. */
internal suspend fun chargerSonsDansPool(
    context: Context,
    soundPool: SoundPool,
    estLibere: () -> Boolean,
): SonsCharges? {
    val fichiers = withContext(Dispatchers.IO) {
        val dossier = File(context.cacheDir, "sons").apply { mkdirs() }
        fun fichierValide(nom: String, notes: List<Sons.Note>, contenu: () -> ByteArray): File {
            val cible = File(dossier, nom)
            val tailleAttendue = Sons.tailleWavOctets(notes)
            if (cible.exists() && cible.length() == tailleAttendue) return cible
            val tmp = File(dossier, "$nom.tmp")
            tmp.writeBytes(contenu())
            if (!tmp.renameTo(cible)) {
                cible.writeBytes(tmp.readBytes())
                tmp.delete()
            }
            return cible
        }
        val parAllure = Allure.entries.associateWith { allure ->
            fichierValide("allure_${allure.name.lowercase()}_v$VERSION_SONS.wav", Sons.notes(allure)) {
                Sons.wavAllure(allure)
            }
        }
        val bip = fichierValide("bip_v$VERSION_SONS.wav", Sons.notesBip) { Sons.wavBip() }
        parAllure to bip
    }
    if (estLibere()) return null
    val (parAllure, bip) = fichiers
    val attendus = parAllure.size + 1
    val charges = AtomicInteger(0)
    val tousCharges = CompletableDeferred<Unit>()
    soundPool.setOnLoadCompleteListener { _, _, _ ->
        if (charges.incrementAndGet() >= attendus) tousCharges.complete(Unit)
    }
    val ids = parAllure.mapValues { (_, f) -> soundPool.load(f.absolutePath, 1) }
    val idBip = soundPool.load(bip.absolutePath, 1)
    withTimeoutOrNull(3_000) { tousCharges.await() }
    return SonsCharges(ids, idBip)
}
