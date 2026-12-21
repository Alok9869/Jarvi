package com.jarvis.assistant.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Original start-up chime, synthesised at runtime (no audio files are bundled). */
object SoundSynth {
    private const val RATE = 44_100

    fun playStartup(volume: Float = 0.35f) {
        thread(name = "jarvis-chime", isDaemon = true) {
            runCatching {
                val seconds = 1.4
                val n = (RATE * seconds).toInt()
                val pcm = ShortArray(n)
                // Rising perfect fifths with a soft shimmer, each note decaying.
                val notes = listOf(0.00 to 220.0, 0.12 to 329.63, 0.24 to 440.0, 0.36 to 659.25)
                for (i in 0 until n) {
                    val t = i.toDouble() / RATE
                    var s = 0.0
                    for ((start, f) in notes) {
                        val dt = t - start
                        if (dt < 0) continue
                        val env = (1 - exp(-dt * 60)) * exp(-dt * 2.6)
                        s += env * (sin(2 * PI * f * t) * 0.6 + sin(2 * PI * f * 2.001 * t) * 0.25 + sin(2 * PI * f * 3.0 * t) * 0.08)
                    }
                    val sweep = exp(-t * 4) * sin(2 * PI * (880 + 900 * t) * t) * 0.05
                    pcm[i] = ((s * 0.28 + sweep) * volume * Short.MAX_VALUE).coerceIn(-32767.0, 32767.0).toInt().toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(n * 2)
                    .build()
                track.write(pcm, 0, n)
                track.play()
                Thread.sleep((seconds * 1000).toLong() + 100)
                track.release()
            }
        }
    }
}
