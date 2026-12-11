package com.jellypop.game

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Calm background music, generated once in code (no audio files):
 * a soft chord pad, a gentle bass and a few music-box notes.
 * Played by a static AudioTrack with sample-exact loop points, so the
 * ~19 s loop wraps around with no gap or click.
 */
class Music(context: Context) {

    private val rate = 22050
    private val main = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null
    private var released = false
    private var foreground = true

    /** User setting. */
    var enabled = true
        set(v) { field = v; apply() }

    init {
        val file = File(context.cacheDir, "music_v3.pcm")
        thread(name = "music-synth") {
            val bytes: ByteArray = if (file.exists() && file.length() > 1000) file.readBytes() else {
                val pcm = synth()
                val bb = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                for (s in pcm) bb.putShort(s)
                bb.array().also { b -> File(context.cacheDir, "music_tmp.pcm").apply { writeBytes(b); renameTo(file) } }
            }
            main.post { if (!released) create(bytes) }
        }
    }

    private fun create(bytes: ByteArray) {
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(bytes.size)
            .build()
        t.write(bytes, 0, bytes.size)
        t.setLoopPoints(0, bytes.size / 2, -1)
        t.setVolume(0.5f)
        track = t
        apply()
    }

    fun onHostPause() { foreground = false; apply() }
    fun onHostResume() { foreground = true; apply() }

    private fun apply() {
        val t = track ?: return
        val playing = t.playState == AudioTrack.PLAYSTATE_PLAYING
        if (enabled && foreground) { if (!playing) t.play() }
        else if (playing) t.pause()
    }

    fun release() {
        released = true
        track?.release()
        track = null
    }

    // ---------- synthesis ----------

    private fun hz(midi: Int) = 440.0 * 2.0.pow((midi - 69) / 12.0)

    private fun synth(): ShortArray {
        val chordLen = 2.4
        // soft, warm progression: Cmaj7  Am7  Fmaj7  G6  Em7  Am7  Dm7  G
        val pads = arrayOf(
            intArrayOf(52, 55, 59, 60), intArrayOf(52, 55, 57, 60),
            intArrayOf(53, 57, 60, 64), intArrayOf(55, 59, 62, 64),
            intArrayOf(52, 55, 59, 62), intArrayOf(55, 57, 60, 64),
            intArrayOf(53, 57, 60, 62), intArrayOf(55, 59, 62, 67)
        )
        val roots = intArrayOf(36, 33, 41, 43, 40, 45, 38, 43)
        val n = (rate * chordLen * pads.size).toInt()
        val buf = DoubleArray(n)
        val rnd = Random(42)

        // circular add, so notes ringing past the end fade in at the start: a seamless loop
        fun note(start: Double, len: Double, f: Double, amp: Double, kind: Int) {
            val s0 = (start * rate).toInt()
            val len0 = (len * rate).toInt()
            var ph = 0.0; var ph2 = 0.0
            for (k in 0 until len0) {
                val t = k.toDouble() / rate
                ph += 2 * PI * f / rate
                val v = when (kind) {
                    0 -> { // pad: two slightly detuned sines, slow swell and fade
                        ph2 += 2 * PI * f * 1.004 / rate
                        val env = minOf(1.0, t / 0.9) * minOf(1.0, (len - t) / 1.2)
                        (sin(ph) + sin(ph2)) * 0.5 * env
                    }
                    1 -> { // bass: round sine
                        val env = minOf(1.0, t / 0.15) * minOf(1.0, (len - t) / 0.8)
                        (sin(ph) + 0.15 * sin(2 * ph)) * env
                    }
                    else -> { // music box: bell-like with a quick decay
                        val env = minOf(1.0, t / 0.004) * exp(-t * 3.2)
                        (sin(ph) + 0.25 * sin(2 * ph) + 0.08 * sin(3 * ph)) * env
                    }
                }
                buf[(s0 + k) % n] += v * amp
            }
        }

        for (i in pads.indices) {
            val st = i * chordLen
            for (m in pads[i]) note(st, chordLen + 1.2, hz(m), 0.11, 0)
            note(st, chordLen + 0.6, hz(roots[i]), 0.22, 1)
            // a few music-box notes on an eighth grid, from this chord's tones up high
            val tones = pads[i].map { it + 24 }.filter { it <= 88 }
            val step = chordLen / 8
            for (g in 0 until 8) {
                if (rnd.nextFloat() < (if (g == 0) 0.9f else 0.38f)) {
                    val m = tones[rnd.nextInt(tones.size)]
                    note(st + g * step, 1.8, hz(m), 0.10 + rnd.nextDouble() * 0.05, 2)
                }
            }
        }

        var peak = 1e-6
        for (v in buf) peak = maxOf(peak, abs(v))
        val g = 0.85 * 32767 / peak
        return ShortArray(n) { (buf[it] * g).toInt().coerceIn(-32767, 32767).toShort() }
    }
}
