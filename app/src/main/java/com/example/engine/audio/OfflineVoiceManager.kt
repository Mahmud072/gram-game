package com.example.engine.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.domain.NpcIds
import java.util.Locale
import java.util.UUID

data class NpcVoiceProfile(
    val pitch: Float,
    val speechRate: Float,
)

enum class VoiceEngineMode {
    INITIALIZING,
    BENGALI_TTS,
    ENGLISH_FALLBACK_TTS,
    CHIME_FALLBACK,
}

/**
 * Distinct per-villager pitch and cadence profiles so all 17 offline NPCs sound unique.
 */
object NpcVoiceCatalog {
    fun profileFor(npcId: String): NpcVoiceProfile = when (npcId) {
        NpcIds.KARIM_TEA -> NpcVoiceProfile(pitch = 1.02f, speechRate = 1.00f)
        NpcIds.RAHIM_BAZAR -> NpcVoiceProfile(pitch = 0.94f, speechRate = 1.08f)
        NpcIds.MALEK_FARMER -> NpcVoiceProfile(pitch = 0.88f, speechRate = 0.95f)
        NpcIds.SHAMSUL_ELDER -> NpcVoiceProfile(pitch = 0.78f, speechRate = 0.84f)
        NpcIds.AMINA_NEIGHBOR -> NpcVoiceProfile(pitch = 1.18f, speechRate = 0.98f)
        NpcIds.JASHIM_FISHERMAN -> NpcVoiceProfile(pitch = 0.90f, speechRate = 0.97f)
        NpcIds.FATEMA_WEAVER -> NpcVoiceProfile(pitch = 1.22f, speechRate = 0.96f)
        NpcIds.KADER_HAWKER -> NpcVoiceProfile(pitch = 1.08f, speechRate = 1.16f)
        NpcIds.RABEYA_GRANDMA -> NpcVoiceProfile(pitch = 1.12f, speechRate = 0.82f)
        NpcIds.SALMA_HOMEMAKER -> NpcVoiceProfile(pitch = 1.20f, speechRate = 1.00f)
        NpcIds.RAFI_STUDENT -> NpcVoiceProfile(pitch = 1.32f, speechRate = 1.12f)
        NpcIds.HARUN_BAMBOO -> NpcVoiceProfile(pitch = 0.86f, speechRate = 0.92f)
        NpcIds.NOOR_BOATMAN -> NpcVoiceProfile(pitch = 0.84f, speechRate = 0.90f)
        NpcIds.BOSHIR_MILKMAN -> NpcVoiceProfile(pitch = 0.98f, speechRate = 1.04f)
        NpcIds.TANIA_FLORIST -> NpcVoiceProfile(pitch = 1.28f, speechRate = 1.03f)
        NpcIds.KALU_BLACKSMITH -> NpcVoiceProfile(pitch = 0.74f, speechRate = 0.88f)
        NpcIds.MONIR_HERDER -> NpcVoiceProfile(pitch = 1.14f, speechRate = 1.06f)
        else -> NpcVoiceProfile(pitch = 1.00f, speechRate = 1.00f)
    }
}

/**
 * 100% offline Android TextToSpeech wrapper with automatic locale cascade
 * (`bn-BD` -> `bn-IN` -> `en-US` -> gentle chime fallback), per-character voice pitch/rate,
 * live speaking-state callback, and strict lifecycle cleanup.
 */
class OfflineVoiceManager(
    context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit = {},
    private val onFallbackChime: () -> Unit = {},
) {
    private val appContext = context.applicationContext
    @Volatile
    private var tts: TextToSpeech? = null
    @Volatile
    private var mode: VoiceEngineMode = VoiceEngineMode.INITIALIZING
    @Volatile
    private var bengaliAvailable: Boolean = false
    @Volatile
    private var englishAvailable: Boolean = false
    @Volatile
    private var isShutdown: Boolean = false

    val currentMode: VoiceEngineMode get() = mode
    val hasBengaliVoice: Boolean get() = bengaliAvailable

    init {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (isShutdown) return@TextToSpeech
                val engine = tts ?: return@TextToSpeech
                if (status != TextToSpeech.SUCCESS) {
                    mode = VoiceEngineMode.CHIME_FALLBACK
                    return@TextToSpeech
                }
                val bnBd = engine.isLanguageAvailable(Locale("bn", "BD"))
                val bnIn = engine.isLanguageAvailable(Locale("bn", "IN"))
                val enUs = engine.isLanguageAvailable(Locale.US)
                bengaliAvailable = bnBd >= TextToSpeech.LANG_AVAILABLE || bnIn >= TextToSpeech.LANG_AVAILABLE
                englishAvailable = enUs >= TextToSpeech.LANG_AVAILABLE
                mode = when {
                    bengaliAvailable -> VoiceEngineMode.BENGALI_TTS
                    englishAvailable -> VoiceEngineMode.ENGLISH_FALLBACK_TTS
                    else -> VoiceEngineMode.CHIME_FALLBACK
                }
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onSpeakingChanged(true)
                    }

                    override fun onDone(utteranceId: String?) {
                        onSpeakingChanged(false)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        onSpeakingChanged(false)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        onSpeakingChanged(false)
                    }
                })
            }
        }.onFailure { t ->
            Log.w(TAG, "Offline TTS init unavailable; using chime fallback", t)
            mode = VoiceEngineMode.CHIME_FALLBACK
        }
    }

    fun speakNpcLine(
        npcId: String,
        text: String,
        preferBengali: Boolean,
        voiceEnabled: Boolean,
    ) {
        if (!voiceEnabled || text.isBlank() || isShutdown) {
            stop()
            return
        }
        val engine = tts
        if (engine == null || mode == VoiceEngineMode.CHIME_FALLBACK) {
            onFallbackChime()
            return
        }
        runCatching {
            val targetLocale = when {
                preferBengali && engine.isLanguageAvailable(Locale("bn", "BD")) >= TextToSpeech.LANG_AVAILABLE ->
                    Locale("bn", "BD")
                preferBengali && engine.isLanguageAvailable(Locale("bn", "IN")) >= TextToSpeech.LANG_AVAILABLE ->
                    Locale("bn", "IN")
                engine.isLanguageAvailable(Locale.US) >= TextToSpeech.LANG_AVAILABLE ->
                    Locale.US
                else -> {
                    onFallbackChime()
                    return
                }
            }
            if (preferBengali && targetLocale.language != "bn") {
                // Avoid garbling Bengali script through an English-only TTS voice; play warm chime instead
                onFallbackChime()
                return
            }
            val profile = NpcVoiceCatalog.profileFor(npcId)
            engine.language = targetLocale
            engine.setPitch(profile.pitch.coerceIn(0.65f, 1.50f))
            engine.setSpeechRate(profile.speechRate.coerceIn(0.75f, 1.30f))
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }.onFailure {
            onSpeakingChanged(false)
            onFallbackChime()
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
        onSpeakingChanged(false)
    }

    fun shutdown() {
        isShutdown = true
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        onSpeakingChanged(false)
    }

    companion object {
        private const val TAG = "OfflineVoiceManager"
    }
}
