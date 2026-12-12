package fr.fractio.sortie

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import fr.fractio.core.Allure
import fr.fractio.core.Sons
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Sons d'allure et bips (SoundPool), voix (TextToSpeech, français, hors ligne) et focus audio :
 * la musique est baissée pendant qu'on parle puis remontée (« transient may duck »).
 *
 * Les bips partent tout de suite ; le reste (nom de partie, son d'allure, annonce)
 * est joué en séquence, dans l'ordre.
 */
class LecteurAudio(private val context: Context, private val volume: () -> Float) {

    sealed interface Morceau {
        data class Parole(val texte: String) : Morceau
        data class Son(val allure: Allure) : Morceau
    }

    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val soundPool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attributs).build()
    private val idsAllure = mutableMapOf<Allure, Int>()
    private var idBip = 0

    private var tts: TextToSpeech? = null
    private val paroles = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private var compteurParoles = 0

    /** Vrai si la synthèse vocale parle français sur ce téléphone. */
    var voixFrancaise = false
        private set

    private val file = Channel<List<Morceau>>(Channel.UNLIMITED)
    private val enFile = AtomicInteger(0)
    private var occupe = false
    private var generation = 0

    private var focus: AudioFocusRequest? = null
    private var relache: Job? = null

    init {
        scope.launch {
            for (sequence in file) {
                jouerSequence(sequence)
                enFile.decrementAndGet()
            }
        }
    }

    /** Charge les sons et démarre la voix (c'est aussi le préchauffage). Vrai si la voix est prête. */
    suspend fun preparer(delaiMaxMs: Long = 4_000): Boolean {
        chargerSons()
        val pret = CompletableDeferred<Boolean>()
        val moteur = TextToSpeech(context.applicationContext) { statut -> pret.complete(statut == TextToSpeech.SUCCESS) }
        tts = moteur
        val ok = withTimeoutOrNull(delaiMaxMs) { pret.await() } ?: false
        if (ok) {
            val langue = moteur.setLanguage(Locale.FRANCE)
            voixFrancaise = langue >= TextToSpeech.LANG_AVAILABLE
            moteur.setAudioAttributes(attributs)
            moteur.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onDone(id: String?) = finParole(id)
                @Deprecated("Remplacé par onError(String, Int)")
                override fun onError(id: String?) = finParole(id)
                override fun onError(id: String?, code: Int) = finParole(id)
                override fun onStop(id: String?, interrompu: Boolean) = finParole(id)
            })
        }
        return ok
    }

    private suspend fun chargerSons() {
        if (idBip != 0) return
        val dossier = File(context.cacheDir, "sons").apply { mkdirs() }
        val attendus = Allure.entries.size + 1
        val charges = AtomicInteger(0)
        val tousCharges = CompletableDeferred<Unit>()
        soundPool.setOnLoadCompleteListener { _, _, _ ->
            if (charges.incrementAndGet() >= attendus) tousCharges.complete(Unit)
        }
        for (allure in Allure.entries) {
            val f = File(dossier, "allure_${allure.name.lowercase()}.wav")
            f.writeBytes(Sons.wavAllure(allure))
            idsAllure[allure] = soundPool.load(f.absolutePath, 1)
        }
        val bip = File(dossier, "bip.wav")
        bip.writeBytes(Sons.wavBip())
        idBip = soundPool.load(bip.absolutePath, 1)
        withTimeoutOrNull(3_000) { tousCharges.await() }
    }

    private fun finParole(id: String?) {
        if (id != null) paroles.remove(id)?.complete(Unit)
    }

    /** Joue une suite de morceaux, après ceux déjà en attente. */
    fun sequence(morceaux: List<Morceau>) {
        if (morceaux.isEmpty()) return
        enFile.incrementAndGet()
        file.trySend(morceaux)
    }

    fun dire(texte: String) = sequence(listOf(Morceau.Parole(texte)))

    /** Un bip du décompte, joué immédiatement. */
    fun bip() {
        if (idBip == 0) return
        prendreFocus()
        val v = volume()
        soundPool.play(idBip, v, v, 2, 0, 1f)
        relacherBientot()
    }

    /** Coupe net tout ce qui se joue ou attend (appel entrant, arrêt). */
    fun couper() {
        generation++
        while (file.tryReceive().isSuccess) enFile.decrementAndGet()
        tts?.stop()
        paroles.values.forEach { it.complete(Unit) }
        paroles.clear()
        soundPool.autoPause()
        relacherBientot()
    }

    /** Attend que tout ce qui est en file ait été joué (au plus [maxMs]). */
    suspend fun attendreSilence(maxMs: Long) {
        withTimeoutOrNull(maxMs) {
            while (occupe || enFile.get() > 0) delay(100)
        }
    }

    fun liberer() {
        couper()
        abandonnerFocus()
        scope.cancel()
        tts?.shutdown()
        tts = null
        soundPool.release()
    }

    companion object {
        /** Test au lancement : la synthèse vocale parle-t-elle français ? Null si on ne sait pas. */
        suspend fun voixFrancaiseDisponible(context: Context): Boolean? {
            val pret = CompletableDeferred<Boolean>()
            val moteur = TextToSpeech(context.applicationContext) { statut -> pret.complete(statut == TextToSpeech.SUCCESS) }
            return try {
                when (withTimeoutOrNull(6_000) { pret.await() }) {
                    null -> null
                    false -> false
                    true -> moteur.isLanguageAvailable(Locale.FRANCE) >= TextToSpeech.LANG_AVAILABLE
                }
            } finally {
                moteur.shutdown()
            }
        }
    }

    private suspend fun jouerSequence(morceaux: List<Morceau>) {
        val maGeneration = generation
        occupe = true
        prendreFocus()
        try {
            for (m in morceaux) {
                if (generation != maGeneration) break
                when (m) {
                    is Morceau.Parole -> parler(m.texte)
                    is Morceau.Son -> {
                        val id = idsAllure[m.allure] ?: continue
                        val v = volume()
                        soundPool.play(id, v, v, 1, 0, 1f)
                        delay(Sons.dureeMs(Sons.notes(m.allure)).toLong() + 120)
                    }
                }
            }
        } finally {
            occupe = false
            relacherBientot()
        }
    }

    private suspend fun parler(texte: String) {
        val moteur = tts ?: return
        val id = "fractio-${compteurParoles++}"
        val fini = CompletableDeferred<Unit>()
        paroles[id] = fini
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume()) }
        if (moteur.speak(texte, TextToSpeech.QUEUE_ADD, params, id) != TextToSpeech.SUCCESS) {
            paroles.remove(id)
            return
        }
        withTimeoutOrNull(12_000) { fini.await() }
        paroles.remove(id)
    }

    private fun prendreFocus() {
        relache?.cancel()
        if (focus != null) return
        val demande = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributs)
            .setOnAudioFocusChangeListener { }
            .build()
        if (audio.requestAudioFocus(demande) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) focus = demande
    }

    private fun relacherBientot() {
        relache?.cancel()
        relache = scope.launch {
            delay(600)
            if (!occupe && enFile.get() == 0) abandonnerFocus()
        }
    }

    private fun abandonnerFocus() {
        focus?.let { audio.abandonAudioFocusRequest(it) }
        focus = null
    }
}
