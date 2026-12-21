package com.saan.mousepro

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.hypot

class Engine(ctx: Context, val p: Profile) {
    val sound = KeySound(ctx)
    var sw = 2400; var sh = 1080
    var listener: ((Int, Boolean) -> Unit)? = null
    var moveListener: ((Float, Float) -> Unit)? = null

    private val h = Handler(Looper.getMainLooper())
    private val held = HashSet<Int>()
    private val pid = IdentityHashMap<KeyMap, Int>()
    private val used = HashSet<Int>()
    private var analogOn = false; private var camOn = false
    private var cx = 0f; private var cy = 0f; private var sx = 0f; private var sy = 0f

    private fun t(a: Int, id: Int, x: Float, y: Float) {
        try { Svc.service?.touch(a, id, x, y) } catch (_: Exception) {}
    }
    private fun alloc(): Int { var i = 2; while (i in used) i++; used.add(i); return i }

    fun key(k: Int, d: Boolean) {
        if (d) { if (!held.add(k)) return } else if (!held.remove(k)) return
        listener?.invoke(k, d)
        if (d && p.sound && k < 1000) { sound.vol = p.soundVol; sound.play() }
        if (k == 51 || k == 29 || k == 47 || k == 32) { analog(); return }
        for (m in p.keys) if (m.key == k) when (m.type) {
            "HOLD" -> if (d) { val i = alloc(); pid[m] = i; t(0, i, m.x, m.y) }
                      else pid.remove(m)?.let { t(2, it, 0f, 0f); used.remove(it) }
            "TAP" -> if (d) tap(m.x, m.y)
            "MACRO" -> if (d) macro(m)
        }
    }

    private fun analog() {
        val dx = (if (32 in held) 1 else 0) - (if (29 in held) 1 else 0)
        val dy = (if (47 in held) 1 else 0) - (if (51 in held) 1 else 0)
        if (dx == 0 && dy == 0) { if (analogOn) { t(2, 0, 0f, 0f); analogOn = false }; return }
        val l = hypot(dx.toFloat(), dy.toFloat())
        if (!analogOn) { t(0, 0, p.analogX, p.analogY); analogOn = true }
        t(1, 0, p.analogX + dx / l * p.analogR, p.analogY + dy / l * p.analogR * sw / sh)
    }

    private fun tap(x: Float, y: Float) {
        val id = alloc(); t(0, id, x, y)
        h.postDelayed({ t(2, id, 0f, 0f); used.remove(id) }, 45)
    }

    private fun macro(m: KeyMap) {
        fun run(i: Int) {
            if (i >= m.macro.size) return
            val s = m.macro[i]
            h.postDelayed({
                val id = alloc(); t(0, id, s.x, s.y)
                h.postDelayed({ t(2, id, 0f, 0f); used.remove(id); run(i + 1) }, s.hold)
            }, s.delay)
        }
        run(0)
    }

    fun mouseMove(dx: Float, dy: Float) {
        moveListener?.invoke(dx, dy)
        val ads = if (M_RIGHT in held) p.adsMul else 1f
        var mouseSpeed: Float = 1.5f, 
        var cursorSize: Float = 1f, 
        var cursorStyle: Int = 0, 
        var cursorColor: Int = 0xFF1DE9A6.toInt(),
        if (!camOn) { cx = p.camX; cy = p.camY; t(0, 1, cx, cy); camOn = true }
        cx += sx * p.sensX * ads / sw
        cy += sy * p.sensY * ads * (if (p.invertY) -1 else 1) / sh
        if (abs(cx - p.camX) > p.camRange || abs(cy - p.camY) > p.camRange * sw / sh) {
            t(2, 1, 0f, 0f); cx = p.camX; cy = p.camY; t(0, 1, cx, cy)
        } else t(1, 1, cx, cy)
    }

    fun releaseAll() {
        h.removeCallbacksAndMessages(null)
        for (i in 0..12) t(2, i, 0f, 0f)
        held.clear(); pid.clear(); used.clear()
        analogOn = false; camOn = false; sx = 0f; sy = 0f
    }
}
