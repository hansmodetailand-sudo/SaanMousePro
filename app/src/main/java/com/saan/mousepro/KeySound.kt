package com.saan.mousepro

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import kotlin.random.Random

class KeySound(ctx: Context) {
    var vol = 0.8f
    private val ids = ArrayList<Int>()
    private val sp = SoundPool.Builder().setMaxStreams(10).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()

    init {
        for (n in listOf("thock1", "thock2", "thock3", "thock4")) {
            val r = ctx.resources.getIdentifier(n, "raw", ctx.packageName)
            if (r != 0) ids += sp.load(ctx, r, 1)
        }
    }
    fun play() {
        if (ids.isEmpty()) return
        sp.play(ids.random(), vol, vol, 1, 0, 0.95f + Random.nextFloat() * 0.1f)
    }
}
