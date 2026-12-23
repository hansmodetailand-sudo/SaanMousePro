package com.saan.mousepro

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** 6 suara keyboard buatan sendiri (disintesis di kode, tidak butuh file suara). */
class KeySound(private val ctx: Context) {
    companion object {
        val names = listOf("Keyboard 1", "Keyboard 2", "Keyboard 3")
        private const val RATE = 22050
    }

    var vol = 0.8f
    var type = 0
    private val ids = arrayOfNulls<Int>(3)
    private val loaded = HashSet<Int>()
    private val sp = SoundPool.Builder().setMaxStreams(10).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()

    init {
        sp.setOnLoadCompleteListener { _, id, st -> if (st == 0) loaded.add(id) }
        Thread {
            for (i in 0 until 3) try {
                val rid = if (i < 3) ctx.resources.getIdentifier("ks_${i + 1}", "raw", ctx.packageName) else 0
                if (rid != 0) ids[i] = sp.load(ctx, rid, 1)
                else {
                    val f = File(ctx.cacheDir, "ks$i.wav")
                    writeWav(f, synth(i))
                    ids[i] = sp.load(f.absolutePath, 1)
                }
            } catch (_: Throwable) {}
        }.start()
    }

    fun play() = playType(type, vol)

    fun playType(t: Int, v: Float) {
        val id = ids.getOrNull(t.coerceIn(0, 2)) ?: return
        if (id !in loaded) return
        // kurva volume: bagian tengah slider dibuat lebih keras
        val g = Math.pow(v.coerceIn(0f, 1f).toDouble(), 0.55).toFloat()
        val rate = 0.98f + Random.nextFloat() * 0.04f
        sp.play(id, g, g, 1, 0, rate)
        sp.play(id, g, g, 1, 0, rate)   // dua lapis = lebih keras supaya tidak tenggelam oleh suara game
    }

    private fun noise(n: Int, decay: Float, amp: Float, out: FloatArray, at: Int = 0) {
        for (i in 0 until n) if (at + i < out.size) out[at + i] += (Random.nextFloat() * 2 - 1) * amp * exp(-i / decay)
    }

    private fun tone(freq: Float, decay: Float, amp: Float, out: FloatArray, at: Int = 0, glide: Float = 0f) {
        var ph = 0.0
        for (i in 0 until out.size - at) {
            val f = freq * (1f + glide * exp(-i / (decay * .3f)))
            ph += 2 * PI * f / RATE
            val e = exp(-i / decay)
            if (e < .002f) break
            out[at + i] += (sin(ph) * amp * e).toFloat()
        }
    }

    private fun synth(t: Int): ShortArray {
        val b = FloatArray((RATE * .16f).toInt())
        when (t) {
            0 -> { noise(160, 40f, .55f, b); tone(2300f, 500f, .6f, b); tone(1150f, 700f, .25f, b) }
            1 -> { tone(170f, 900f, .9f, b); tone(340f, 500f, .3f, b); noise(120, 30f, .3f, b) }
            2 -> { tone(620f, 600f, .6f, b); tone(310f, 800f, .3f, b); noise(80, 25f, .1f, b) }
            3 -> { noise(70, 14f, .9f, b); tone(4200f, 220f, .45f, b) }
            4 -> { tone(430f, 700f, .8f, b, 0, 1.2f); noise(60, 20f, .12f, b) }
            else -> { noise(120, 30f, .6f, b); tone(1800f, 350f, .4f, b)
                      noise(140, 35f, .5f, b, (RATE * .035f).toInt()); tone(950f, 400f, .35f, b, (RATE * .035f).toInt()) }
        }
        return ShortArray(b.size) { (b[it].coerceIn(-1f, 1f) * 32000).toInt().toShort() }
    }

    private fun writeWav(f: File, pcm: ShortArray) {
        RandomAccessFile(f, "rw").use { r ->
            r.setLength(0)
            val dataLen = pcm.size * 2
            fun i32(v: Int) { r.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())) }
            fun i16(v: Int) { r.write(byteArrayOf(v.toByte(), (v shr 8).toByte())) }
            r.writeBytes("RIFF"); i32(36 + dataLen); r.writeBytes("WAVEfmt "); i32(16)
            i16(1); i16(1); i32(RATE); i32(RATE * 2); i16(2); i16(16)
            r.writeBytes("data"); i32(dataLen)
            val bb = ByteArray(dataLen)
            for (i in pcm.indices) { bb[i * 2] = pcm[i].toInt().toByte(); bb[i * 2 + 1] = (pcm[i].toInt() shr 8).toByte() }
            r.write(bb)
        }
    }
}
