package live.discoveryloop.mafianight.app

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Auto-narrator: the host phone reads each phase out loud so nobody has to sit out as moderator. */
class Narrator(context: Context) {
    private var ready = false
    var enabled = true
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
        if (ready) { tts_setup() }
    }

    private fun tts_setup() { try { tts.language = Locale.getDefault(); tts.setSpeechRate(0.92f) } catch (_: Exception) {} }

    fun speak(text: String) {
        if (!enabled || !ready || text.isBlank()) return
        try { tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "mn") } catch (_: Exception) {}
    }

    fun shutdown() { try { tts.stop(); tts.shutdown() } catch (_: Exception) {} }
}
