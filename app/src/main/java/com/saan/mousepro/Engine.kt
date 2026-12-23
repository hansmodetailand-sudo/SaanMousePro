package com.saan.mousepro

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

class Engine(ctx: Context, val p: Profile) {
    private companion object {
        const val FRAME = 18L       // sedikit lebih lama dari satu frame game 60 fps
        const val MIN_HOLD = 40L
        const val SMOOTH = .65f
    }

    val sound = KeySound(ctx)
    var sw = 2400; var sh = 1080
    var listener: ((Int, Boolean) -> Unit)? = null
    var moveListener: ((Float, Float) -> Unit)? = null
    /** (x, y) ternormalisasi 0..1, tampil */
    var cursorListener: ((Float, Float, Boolean) -> Unit)? = null

    /** Dipanggil saat klik kiri di mode kursor; true = klik sudah ditangani (tidak disuntik ke game). */
    var clickGuard: ((Float, Float) -> Boolean)? = null

    var cursorMode = false; private set

    private val h = Handler(Looper.getMainLooper())
    private val held = HashSet<Int>()
    private val pid = IdentityHashMap<KeyMap, Int>()
    private val reps = IdentityHashMap<KeyMap, Runnable>()
    private val used = HashSet<Int>()
    private var analogOn = false; private var camOn = false
    private var cx = 0f; private var cy = 0f

    // posisi kursor bebas
    private var px = .5f; private var py = .5f; private var curId = -1

    // gerakan mouse dikumpulkan, lalu dikirim dengan irama tetap supaya tidak patah-patah
    private var ax = 0f; private var ay = 0f
    private var lastFlush = 0L; private var ticking = false
    private val tickR = Runnable { ticking = false; flush() }

    // 'jari' kamera: dua id dipakai bergantian supaya game tidak mengira jari lama melompat ke tengah
    private var camId = 1
    private var holdUntil = 0L
    private var needRecenter = false

    /** Kalau mouse diam dan jari kamera sudah jauh dari tengah, kembalikan ke tengah. */
    private val idleR = Runnable {
        if (camOn && !cursorMode && (abs(cx - p.camX) > effH() * .5f || abs(cy - p.camY) > effV() * .5f)) {
            camUp(); camDown()
        }
    }

    private fun t(a: Int, id: Int, x: Float, y: Float) {
        try { Svc.service?.touch(a, id, x, y) } catch (_: Exception) {}
    }
    private fun alloc(): Int { var i = 3; while (i in used) i++; used.add(i); return i }

    fun key(k: Int, d: Boolean) {
        if (d) { if (!held.add(k)) return } else if (!held.remove(k)) return
        listener?.invoke(k, d)
        if (d && p.sound && k < 1000) { sound.vol = p.soundVol; sound.type = p.soundType; sound.play() }
        if (cursorMode && k == M_LEFT) { cursorClick(d); return }
        if (k == 51 || k == 29 || k == 47 || k == 32) { analog(); return }
        for (m in p.keys) if (m.key == k) when (m.type) {
            "HOLD" -> if (d) holdDown(m) else holdUp(m)
            "TAP" -> if (d) tap(m.x, m.y)
            "DOUBLE" -> if (d) { tap(m.x, m.y, 35); h.postDelayed({ tap(m.x, m.y, 35) }, 90) }
            "REPEAT" -> if (d) startRepeat(m) else stopRepeat(m)
            "MACRO" -> if (d) macro(m)
        }
    }

    private val downAt = IdentityHashMap<KeyMap, Long>()

    private fun holdDown(m: KeyMap) {
        val i = alloc(); pid[m] = i; downAt[m] = SystemClock.uptimeMillis(); t(0, i, m.x, m.y)
    }

    /** Klik yang sangat cepat tetap ditahan sebentar, kalau tidak game bisa melewatkannya. */
    private fun holdUp(m: KeyMap) {
        val i = pid.remove(m) ?: return
        val wait = MIN_HOLD - (SystemClock.uptimeMillis() - (downAt.remove(m) ?: 0L))
        val up = Runnable { t(2, i, 0f, 0f); used.remove(i) }
        if (wait > 0) h.postDelayed(up, wait) else up.run()
    }

    private fun startRepeat(m: KeyMap) {
        if (reps.containsKey(m)) return
        val r = object : Runnable {
            override fun run() {
                tap(m.x, m.y, 30)
                h.postDelayed(this, maxOf(40L, m.interval))
            }
        }
        reps[m] = r
        r.run()
    }

    private fun stopRepeat(m: KeyMap) { reps.remove(m)?.let { h.removeCallbacks(it) } }

    private fun analog() {
        val dx = (if (32 in held) 1 else 0) - (if (29 in held) 1 else 0)
        val dy = (if (47 in held) 1 else 0) - (if (51 in held) 1 else 0)
        if (dx == 0 && dy == 0) { if (analogOn) { t(2, 0, 0f, 0f); analogOn = false }; return }
        val l = hypot(dx.toFloat(), dy.toFloat())
        if (!analogOn) { t(0, 0, p.analogX, p.analogY); analogOn = true }
        t(1, 0, p.analogX + dx / l * p.analogR, p.analogY + dy / l * p.analogR * sw / sh)
    }

    private fun tap(x: Float, y: Float, hold: Long = 45) {
        val id = alloc(); t(0, id, x, y)
        h.postDelayed({ t(2, id, 0f, 0f); used.remove(id) }, hold)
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

    /** Dipanggil untuk setiap event mouse (delta piksel). */
    fun mouseMove(dx: Float, dy: Float) {
        moveListener?.invoke(dx, dy)
        ax += dx; ay += dy
        schedule()
    }

    private fun interval() = if (p.hz <= 125) 16L else 8L

    private fun schedule() {
        if (ticking) return
        ticking = true
        h.postAtTime(tickR, maxOf(SystemClock.uptimeMillis(), lastFlush + interval(), holdUntil))
    }

    private fun flush() {
        val now = SystemClock.uptimeMillis()
        if (now < holdUntil) { schedule(); return }
        if (cursorMode) {
            lastFlush = now
            val dx = ax; val dy = ay
            ax = 0f; ay = 0f
            if (dx != 0f || dy != 0f) moveCursor(dx, dy)
            return
        }
        if (needRecenter) {
            needRecenter = false
            camUp(); camDown(); schedule()
            return
        }
        if (ax == 0f && ay == 0f) return
        if (!camOn) { camDown(); schedule(); return }
        val dt = (now - lastFlush).coerceIn(4L, 16L)
        lastFlush = now
        // penghalusan ringan: sebagian dikirim sekarang, sisanya di detak berikut (tidak ada gerakan yang hilang)
        val dx = if (abs(ax) < 1.5f) ax else ax * SMOOTH
        val dy = if (abs(ay) < 1.5f) ay else ay * SMOOTH
        ax -= dx; ay -= dy
        moveCam(dx, dy, dt)
        h.removeCallbacks(idleR); h.postDelayed(idleR, 220)
        if (ax != 0f || ay != 0f || needRecenter) schedule()
    }

    private fun camDown() {
        camId = 3 - camId
        cx = p.camX; cy = p.camY; t(0, camId, cx, cy); camOn = true
        // beri game satu frame untuk mengenali sentuhan baru sebelum digeser
        holdUntil = SystemClock.uptimeMillis() + FRAME
    }

    private fun camUp() {
        if (camOn) { t(2, camId, 0f, 0f); camOn = false }
    }

    private fun stopMotion() {
        h.removeCallbacks(tickR); h.removeCallbacks(idleR)
        ticking = false; needRecenter = false; holdUntil = 0L; ax = 0f; ay = 0f
    }

    /** true selama mode game (kamera aktif). */
    @Volatile var live = false

    /** Letakkan 'jari' kamera di titik tengah sebelum mouse digerakkan, supaya gerakan pertama langsung terasa mulus. */
    fun enterCamera() {
        if (!live || cursorMode || camOn) return
        camDown()
    }

    private fun effH() = p.camH()
    private fun effV() = p.camV()

    /** Tombol refresh ditahan: angkat 'jari' kamera. */
    fun pauseCamera() { stopMotion(); camUp() }

    private fun moveCam(dx: Float, dy: Float, dt: Long) {
        val ads = (if (M_RIGHT in held) p.adsMul else 1f) * (if (p.kSensi >= 0 && p.kSensi in held) p.sensAlt else 1f)
        // akselerasi dihitung dari kecepatan (per 8 ms), bukan dari besar paket, supaya lajunya stabil
        val boost = 1f + (p.accel / 10f) * min(hypot(dx, dy) * 8f / dt / 20f, 2f)
        val k = p.mouseSpeed * boost * ads
        val nx = cx + dx * p.sensX * k / sw
        val ny = cy + dy * p.sensY * k * (if (p.invertY) -1 else 1) / sh
        val ox = cx; val oy = cy
        cx = nx.coerceIn(p.camX - effH(), p.camX + effH())
        cy = ny.coerceIn(p.camY - effV(), p.camY + effV())
        // sisa gerakan yang melewati batas disimpan, lalu diteruskan setelah jari kembali ke tengah
        if (cx != nx) ax += dx * ((nx - cx) / (nx - ox)).coerceIn(0f, 1f)
        if (cy != ny) ay += dy * ((ny - cy) / (ny - oy)).coerceIn(0f, 1f)
        t(1, camId, cx, cy)
        // sampai batas: biarkan game membaca posisi ini dulu, baru jari diangkat dan disentuh lagi di tengah.
        // Sentuhan baru selalu di titik kamera, jadi tidak pernah menekan tombol lain.
        if (cx != nx || cy != ny) { needRecenter = true; holdUntil = SystemClock.uptimeMillis() + FRAME }
    }

    // ---- mode kursor (untuk menu game) ----
    fun toggleCursor() = setCursorMode(!cursorMode)

    fun setCursorMode(on: Boolean) {
        if (on == cursorMode) return
        cursorMode = on
        if (on) {
            px = .5f; py = .5f
            stopMotion(); camUp()
        } else if (curId >= 0) {
            t(2, curId, 0f, 0f); used.remove(curId); curId = -1
        }
        cursorListener?.invoke(px, py, on)
        if (!on) enterCamera()
    }

    private fun moveCursor(dx: Float, dy: Float) {
        // jauhkan dari tepi layar supaya tidak memicu gestur sistem (home/back/recent)
        px = (px + dx * p.mouseSpeed / sw).coerceIn(0f, 1f)
        py = (py + dy * p.mouseSpeed / sh).coerceIn(0f, 1f)
        cursorListener?.invoke(px, py, true)
        if (curId >= 0) t(1, curId, px, py)
    }

    private fun cursorClick(d: Boolean) {
        if (d) { if (curId < 0) { if (clickGuard?.invoke(px, py) == true) return; curId = alloc(); t(0, curId, px, py) } }
        else if (curId >= 0) { t(2, curId, 0f, 0f); used.remove(curId); curId = -1 }
    }

    /** Refresh mouse: angkat 'jari' kamera & reset gerak, supaya mouse kembali seperti semula. */
    fun refreshMouse() {
        stopMotion()
        if (cursorMode) setCursorMode(false)
        // angkat lalu langsung sentuh lagi di titik tengah kamera = refresh instan
        camUp()
        enterCamera()
    }

    fun releaseAll() {
        h.removeCallbacksAndMessages(null)
        reps.clear(); downAt.clear()
        ticking = false; needRecenter = false; holdUntil = 0L; ax = 0f; ay = 0f
        for (i in 0..12) t(2, i, 0f, 0f)
        if (curId > 12) t(2, curId, 0f, 0f)
        curId = -1
        held.clear(); pid.clear(); used.clear()
        analogOn = false; camOn = false
        if (cursorMode) { cursorMode = false; cursorListener?.invoke(px, py, false) }
    }
}
