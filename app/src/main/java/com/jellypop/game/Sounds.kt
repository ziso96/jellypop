package com.jellypop.game

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * All sound effects are synthesised at startup into tiny WAV files,
 * so the game needs no audio assets at all.
 */
class Sounds(context: Context) {

    private val rate = 22050
    private val pool = SoundPool.Builder()
        .setMaxStreams(16)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        ).build()

    var enabled = true
    val music = Music(context)

    private val pop: Int
    private val boing: Int
    private val boom: Int
    private val over: Int
    private val click: Int
    private val thud: Int
    private val zap: Int
    private val zapTick: Int

    init {
        val dir = File(context.cacheDir, "sfx").apply { mkdirs() }
        pop = load(dir, "pop", synthPop())
        boing = load(dir, "boing", synthBoing())
        boom = load(dir, "boom", synthBoom())
        over = load(dir, "over", synthOver())
        click = load(dir, "click", synthClick())
        thud = load(dir, "thud", synthThud())
        zap = load(dir, "zap3", synthZap())
        zapTick = load(dir, "zaptick2", synthZapTick())
    }

    /** groupSize raises pitch so bigger pops feel bigger and brighter. */
    fun pop(groupSize: Int, combo: Int) {
        val r = (0.75f + groupSize.coerceAtMost(14) * 0.06f + (combo - 1) * 0.05f).coerceIn(0.5f, 2f)
        play(pop, 1f, r)
    }

    fun boing() = play(boing, 0.9f, 0.9f + Random.nextFloat() * 0.3f)
    fun boom() = play(boom, 1f, 1f)
    fun over() = play(over, 1f, 1f)
    fun click() = play(click, 0.8f, 1f)
    /** Soft jelly "bloop" when a falling jelly lands. strength 0..1 sets the volume. */
    fun thud(strength: Float) = play(thud, 0.22f + 0.5f * strength.coerceIn(0f, 1f), 0.85f + Random.nextFloat() * 0.3f)
    fun zap() = play(zap, 1f, 1f)
    /** One lightning jump; pitch climbs along the chain (step 0, 1, 2...). */
    fun zapTick(step: Int) = play(zapTick, 0.8f, (0.85f + step * 0.07f).coerceAtMost(2f))

    private fun play(id: Int, vol: Float, pitch: Float) {
        if (enabled) pool.play(id, vol, vol, 1, 0, pitch)
    }

    fun release() { pool.release(); music.release() }

    // ---------- synthesis ----------

    private fun synthPop(): ShortArray {
        val n = (rate * 0.11).toInt()
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / rate
            val f = 300 + 900 * exp(-t * 40)
            phase += 2 * PI * f / rate
            val env = exp(-t * 38) * (if (t < 0.002) t / 0.002 else 1.0)
            val noise = if (t < 0.008) (Random.nextDouble() * 2 - 1) * (1 - t / 0.008) * 0.5 else 0.0
            ((sin(phase) * 0.8 + noise) * env * 30000).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun synthBoing(): ShortArray {
        val n = (rate * 0.32).toInt()
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / rate
            val f = 160 + 140 * (1 - exp(-t * 20)) + 50 * sin(t * 2 * PI * 18) * exp(-t * 8)
            phase += 2 * PI * f / rate
            val env = exp(-t * 9) * (if (t < 0.005) t / 0.005 else 1.0)
            (sin(phase) * env * 28000).toInt().toShort()
        }
    }

    private fun synthBoom(): ShortArray {
        val n = (rate * 0.6).toInt()
        var phase = 0.0
        var lp = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / rate
            val f = 50 + 110 * exp(-t * 12)
            phase += 2 * PI * f / rate
            lp += ((Random.nextDouble() * 2 - 1) - lp) * 0.15
            val env = exp(-t * 6)
            ((sin(phase) * 0.7 + lp * 1.4) * env * 26000).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun synthOver(): ShortArray {
        val notes = doubleArrayOf(523.25, 415.30, 349.23, 261.63)
        val noteLen = 0.16
        val n = (rate * noteLen * notes.size + rate * 0.25).toInt()
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / rate
            val k = (t / noteLen).toInt().coerceAtMost(notes.size - 1)
            val local = t - k * noteLen
            phase += 2 * PI * notes[k] / rate
            val env = exp(-local * (if (k == notes.size - 1) 4.0 else 10.0))
            val s = sin(phase) + 0.3 * sin(phase * 2)
            (s * env * 22000).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun synthClick(): ShortArray {
        val n = (rate * 0.05).toInt()
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / rate
            phase += 2 * PI * 1100 / rate
            (sin(phase) * exp(-t * 90) * 24000).toInt().toShort()
        }
    }

    /** Low, rounded and click-free: slow attack, falling pitch, short body. */
    private fun synthThud(): ShortArray {
        val n = (rate * 0.16).toInt()
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / rate
            val f = 110 + 120 * exp(-t * 30)
            phase += 2 * PI * f / rate
            val attack = if (t < 0.008) t / 0.008 else 1.0
            val env = attack * exp(-t * 24)
            val s = sin(phase) + 0.25 * sin(phase * 2)
            (s * env * 26000).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    /**
     * Clean electric "zzing": a bright falling sweep with a fast shimmer (FM),
     * a soft low thump underneath and a few quiet sparks. No harsh noise bed.
     */
    private fun synthZap(): ShortArray {
        val n = (rate * 0.5).toInt()
        var ph = 0.0
        var phLow = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / rate
            val f = 380 + 1700 * exp(-t * 9)                    // zing sweep down
            ph += 2 * PI * f * (1 + 0.06 * sin(2 * PI * 55 * t)) / rate  // shimmer
            phLow += 2 * PI * (70 + 50 * exp(-t * 20)) / rate
            val zing = sin(ph) * (if (t < 0.004) t / 0.004 else 1.0) * exp(-t * 7)
            val thump = sin(phLow) * exp(-t * 18)
            val s = zing * 0.55 + thump * 0.45
            (s * 26000).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    /** Short bright "tsk" for each jump of the lightning chain. */
    private fun synthZapTick(): ShortArray {
        val n = (rate * 0.08).toInt()
        var ph = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / rate
            ph += 2 * PI * (1500 - 700 * t / 0.08) / rate
            val env = (if (t < 0.004) t / 0.004 else 1.0) * exp(-t * 40)
            (sin(ph) * env * 28000).toInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun load(dir: File, name: String, pcm: ShortArray): Int {
        // Soft edges: a sound cut off mid-wave makes an audible "tick", so fade in 2 ms and out 15 ms.
        val fadeIn = rate / 500; val fadeOut = rate * 15 / 1000
        for (i in 0 until minOf(fadeIn, pcm.size)) pcm[i] = (pcm[i] * i / fadeIn).toShort()
        for (k in 0 until minOf(fadeOut, pcm.size)) {
            val i = pcm.size - 1 - k
            pcm[i] = (pcm[i] * k / fadeOut).toShort()
        }
        val f = File(dir, "$name.wav")
        FileOutputStream(f).use { it.write(wav(pcm)) }
        return pool.load(f.absolutePath, 1)
    }

    private fun wav(pcm: ShortArray): ByteArray {
        val dataLen = pcm.size * 2
        val b = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()); b.putInt(36 + dataLen); b.put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()); b.putInt(16); b.putShort(1); b.putShort(1)
        b.putInt(rate); b.putInt(rate * 2); b.putShort(2); b.putShort(16)
        b.put("data".toByteArray()); b.putInt(dataLen)
        for (s in pcm) b.putShort(s)
        return b.array()
    }
}
