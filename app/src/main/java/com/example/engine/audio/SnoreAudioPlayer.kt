package com.example.engine.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Zero-bloat, 100% offline synthesized snoring audio loop for the Zomidar Bari bed sleep moment.
 * Produces soft, rhythmic breath waves via AudioTrack with immediate stop on wake-up or onPause.
 */
class SnoreAudioPlayer(
    private val sampleRateHz: Int = DEFAULT_SAMPLE_RATE,
) {
    private val playing = AtomicBoolean(false)
    @Volatile
    private var workerThread: Thread? = null
    @Volatile
    private var activeTrack: AudioTrack? = null

    fun start(enabled: Boolean = true) {
        if (!enabled) return
        if (!playing.compareAndSet(false, true)) return
        val pcm = synthesizeSnoreCyclePcm(sampleRateHz)
        val thread = Thread({
            runCatching {
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRateHz,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(pcm.size * 2)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRateHz)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                activeTrack = track
                track.play()
                while (playing.get()) {
                    track.write(pcm, 0, pcm.size)
                }
                track.stop()
                track.release()
            }
            activeTrack = null
            playing.set(false)
        }, "AmarGram-Snore")
        thread.isDaemon = true
        workerThread = thread
        thread.start()
    }

    fun stop() {
        playing.set(false)
        runCatching {
            activeTrack?.pause()
            activeTrack?.flush()
            activeTrack?.stop()
        }
        workerThread?.interrupt()
        workerThread = null
    }

    companion object {
        const val DEFAULT_SAMPLE_RATE = 16_000
        const val CYCLE_DURATION_MS = 2200

        /**
         * Pure PCM generator (testable on JVM without audio hardware).
         * Generates one calm ~2.2s inhale-pause-soft-exhale cycle at comfortable low volume.
         */
        fun synthesizeSnoreCyclePcm(sampleRateHz: Int = DEFAULT_SAMPLE_RATE): ShortArray {
            val totalSamples = (sampleRateHz * CYCLE_DURATION_MS) / 1000
            val out = ShortArray(totalSamples)
            val rng = Random(0x52E3)
            var lp = 0f
            for (i in 0 until totalSamples) {
                val tSec = i.toFloat() / sampleRateHz
                val env = when {
                    tSec < 0.72f -> {
                        val u = tSec / 0.72f
                        sin(u * PI).toFloat()
                    }
                    tSec in 0.95f..1.55f -> {
                        val u = (tSec - 0.95f) / 0.60f
                        sin(u * PI).toFloat() * 0.42f
                    }
                    else -> 0f
                }
                if (env <= 0.001f) {
                    out[i] = 0
                    continue
                }
                val white = (rng.nextFloat() * 2f - 1f)
                lp = lp * 0.91f + white * 0.09f
                val flutter = 0.68f + 0.32f * sin(2f * PI.toFloat() * 34f * tSec)
                val body = sin(2f * PI.toFloat() * 78f * tSec) * 0.28f + lp * 0.95f
                val sample = (body * flutter * env * 0.26f).coerceIn(-1f, 1f)
                out[i] = (sample * Short.MAX_VALUE).toInt().toShort()
            }
            return out
        }
    }
}
