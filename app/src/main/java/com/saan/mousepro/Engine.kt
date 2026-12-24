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
    val sound = KeySound(ctx)
    var sw = 2400; var sh = 1080
    var listener: ((Int, Boolean) -> Unit)? = null
    var moveListener: ((Float, Float) -> Unit)? = null
    /** (x, y) ternormalisasi 0..1, tampil */
    var cursorListener: ((Float, Float, Boolean) -> Unit)? = null

    /** Dipanggil saat klik kiri di mode kursor; true = klik sudah ditangani (tidak disuntik ke game). */
    var clickGuard: ((Float, Float) -> Boolean)? = null

    @Volatile var cursorMode = false; private set

    // seluruh mesin (gerak kamera, sentuhan) jalan di thread sendiri supaya tidak ikut tersendat oleh UI / perekam layar
    private val ht = android.os.HandlerThread("saan-engine", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
    private val h = Handler(ht.looper)
    private val ui = Handler(Looper.getMainLooper())
    @Volatile var curX = .5f; @Volatile var curY = .5f
    private val held = HashSet<Int>()
    private val pid = IdentityHashMap<KeyMap, Int>()
    private val reps = IdentityHashMap<KeyMap, Runnable>()
    private val used = HashSet<Int>()
    private var analogOn = false

    // posisi kursor bebas
    private var px = .5f; private var py = .5f; private var curId = -1

    private fun t(a: Int, id: Int, x: Float, y: Float) {
        try { Svc.service?.touch(a, id, x, y) } catch (_: Exception) {}
    }
    private fun alloc(): Int { var i = 2; while (i in used) i++; used.add(i); return i }

    fun key(k: Int, d: Boolean) { h.post { keyI(k, d) } }
    private fun keyI(k: Int, d: Boolean) {
        if (d) { if (!held.add(k)) return } else if (!held.remove(k)) return
        listener?.invoke(k, d)
        if (d && p.sound && k < 1000) { sound.vol = p.soundVol; sound.type = p.soundType; sound.play() }
        if (cursorMode && k == M_LEFT) { cursorClick(d); return }
        if (k == 51 || k == 29 || k == 47 || k == 32) { analog(); return }
        for (m in p.keys) if (m.key == k) when (m.type) {
            "HOLD" -> if (d) { val i = alloc(); pid[m] = i; t(0, i, m.x, m.y) }
                      else pid.remove(m)?.let { t(2, it, 0f, 0f); used.remove(it) }
            "TAP" -> if (d) tap(m.x, m.y)
            "DOUBLE" -> if (d) { tap(m.x, m.y, 35); h.postDelayed({ tap(m.x, m.y, 35) }, 90) }
            "REPEAT" -> if (d) startRepeat(m) else stopRepeat(m)
            "MACRO" -> if (d) macro(m)
        }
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

    // =====================================================================================
    //  KAMERA: satu 'jari' virtual. Selalu mulai dari titik CAM (home). Kalau keluar area,
    //  jari diangkat, disentuh lagi di titik CAM, dan sisa gerakan DIBAWA (tidak hilang).
    //  Setelah menyentuh ada jeda singkat sebelum bergerak supaya game sempat membaca sentuhannya.
    //  Mode "bergantian": jari baru disentuh dulu baru jari lama diangkat (tidak pernah ada celah).
    //  Gerakan mouse dihaluskan dulu (Glide) supaya data yang datang bergelombang jadi aliran rata.
    // =====================================================================================
    private val CAM_ALT = 90
    private val cam = CamFinger()
    private val glide = Glide()
    private var gliding = false
    private var glideAt = 0L
    private var lastAim = 0L
    private val glideR = Runnable { glideTick() }
    private val idleR = Runnable { camIdle() }

    private class Glide {
        var ax = 0f; var ay = 0f; var bx = 0f; var by = 0f
        var outX = 0f; var outY = 0f
        val busy get() = ax != 0f || ay != 0f || bx != 0f || by != 0f
        fun add(x: Float, y: Float) { ax += x; ay += y }
        fun clear() { ax = 0f; ay = 0f; bx = 0f; by = 0f; outX = 0f; outY = 0f }
        /** Dua tahap penghalus eksponensial; makin cepat digeser, makin kecil jeda (tetap responsif). */
        fun step(dt: Float, tau: Float) {
            val half = maxOf(tau / 2f, .5f)
            val speed = (abs(ax) + abs(ay)) / half
            val tt = (Math.exp((-speed / 3f).toDouble()).toFloat() * .6f + .4f) * half
            val k = 1f - Math.exp((-dt / tt).toDouble()).toFloat()
            val mx = ax * k; val my = ay * k
            ax -= mx; ay -= my; bx += mx; by += my
            outX = bx * k; outY = by * k
            bx -= outX; by -= outY
            if (abs(ax) + abs(ay) + abs(bx) + abs(by) < .2f) {
                outX += ax + bx; outY += ay + by
                ax = 0f; ay = 0f; bx = 0f; by = 0f
            }
        }
    }

    private inner class CamFinger {
        var on = false; var waiting = false; var moved = false
        var x = 0f; var y = 0f; var sx = 0f; var sy = 0f
        var ox = 0f; var oy = 0f
        var readyAt = 0L; var downAt = 0L; var gen = 0
        var id = 1
        private val gap get() = 8L
        private val hx get() = p.camX.coerceIn(.08f, .92f)
        private val hy get() = p.camY.coerceIn(.16f, .84f)
        private val area get() = p.camArea.coerceIn(.2f, 1f)
        private val bl get() = hx - (hx - .04f) * area
        private val br get() = hx + (.96f - hx) * area
        private val bt get() = hy - (hy - .10f) * area
        private val bb get() = hy + (.86f - hy) * area

        fun lift() { if (on) t(2, id, 0f, 0f); forget() }
        fun forget() { gen++; on = false; waiting = false; ox = 0f; oy = 0f }

        fun press() {
            gen++
            t(0, id, hx, hy)
            on = true; waiting = false; moved = false
            x = hx; y = hy; sx = hx; sy = hy
            downAt = SystemClock.uptimeMillis(); readyAt = downAt + gap
            val g = gen
            h.postDelayed({ if (g == gen) { readyAt = 0L; flush() } }, gap)
        }

        fun shift(mx: Float, my: Float) {
            if (waiting) { ox += mx; oy += my; return }
            if (!on) press()
            x += mx; y += my
            if (SystemClock.uptimeMillis() >= readyAt) flush()
        }

        fun flush() {
            if (!on) return
            if (x == sx && y == sy) return
            if (x < bl || y < bt || x > br || y > bb) {
                if (moved) { renew(x - sx, y - sy); return }
                val qx = x.coerceIn(bl, maxOf(bl, br)); val qy = y.coerceIn(bt, maxOf(bt, bb))
                if (qx == sx && qy == sy) { x = qx; y = qy; return }
                val rx = x - qx; val ry = y - qy
                send(qx, qy)
                renew(rx, ry)
                return
            }
            send(x, y)
        }

        private fun send(nx: Float, ny: Float) { sx = nx; sy = ny; moved = true; t(1, id, nx, ny) }

        fun renew(cx: Float, cy: Float) {
            // jangan membawa sisa gerak lebih dari 1,5 layar (mencegah putaran tanpa akhir)
            val ccx = cx.coerceIn(-1.5f, 1.5f); val ccy = cy.coerceIn(-1.5f, 1.5f)
            if (p.antiFreeze && on) {
                val old = id
                id = if (old == 1) CAM_ALT else 1
                press()
                t(2, old, 0f, 0f)
                carry(ccx, ccy)
                return
            }
            if (on) t(2, id, 0f, 0f)
            forget()
            waiting = true; ox = ccx; oy = ccy
            val g = gen
            h.postDelayed({
                if (g == gen) { val nx = ox; val ny = oy; ox = 0f; oy = 0f; press(); carry(nx, ny) }
            }, gap)
        }

        private fun carry(cx: Float, cy: Float) {
            x += cx; y += cy
            if (SystemClock.uptimeMillis() >= readyAt) flush()
        }

        /** Mouse diam: kembalikan jari ke titik CAM kalau sudah bergeser atau terlalu lama menahan. */
        fun idle() {
            if (!on || !moved || waiting) return
            val far = abs(sx - hx) > .02f || abs(sy - hy) > .02f
            val stale = p.relMs > 0 && SystemClock.uptimeMillis() - downAt > p.relMs
            if (far || stale) renew(0f, 0f)
        }
    }

    private fun camIdle() {
        if (cursorMode || !live || M_LEFT in held) return
        cam.idle()
    }

    /** Dipanggil untuk setiap event mouse (delta piksel). */
    fun mouseMove(dx: Float, dy: Float) { h.post { mouseMoveI(dx, dy) } }
    private fun mouseMoveI(dx: Float, dy: Float) {
        moveListener?.let { l -> ui.post { l(dx, dy) } }
        if (cursorMode) { moveCursor(dx, dy); return }
        if (!live) return
        lastAim = SystemClock.uptimeMillis()
        h.removeCallbacks(idleR); h.postDelayed(idleR, 90)
        val boost = 1f + (p.accel / 10f) * min(hypot(dx, dy) / 20f, 2f)
        val tau = p.glideK * 36f
        if (tau < 2f) { steerCam(dx * boost, dy * boost); return }
        glide.add(dx * boost, dy * boost)
        if (!gliding) { gliding = true; glideAt = System.nanoTime(); h.postDelayed(glideR, 2) }
    }

    private fun glideTick() {
        if (!gliding) return
        if (cursorMode || !live) { gliding = false; glide.clear(); return }
        val now = System.nanoTime()
        val dt = ((now - glideAt) / 1_000_000f).coerceIn(.2f, 40f)
        glideAt = now
        glide.step(dt, maxOf(p.glideK * 36f, 4f))
        if (!glide.busy) gliding = false
        if (glide.outX != 0f || glide.outY != 0f) steerCam(glide.outX, glide.outY)
        if (gliding) h.postDelayed(glideR, 2)
    }

    private fun steerCam(dx: Float, dy: Float) {
        val ads = (if (M_RIGHT in held) p.adsMul else 1f) * (if (p.kSensi >= 0 && p.kSensi in held) p.sensAlt else 1f)
        val k = p.mouseSpeed * ads
        val ddx = dx * p.sensX * k / sw
        val ddy = dy * p.sensY * k * (if (p.invertY) -1f else 1f) / sh
        cam.shift(ddx, ddy)
    }

    /** true selama mode game (kamera aktif). */
    @Volatile var live = false

    /** Sentuh titik CAM lebih dulu supaya gerakan pertama langsung terasa. */
    fun enterCamera() { h.post { enterCameraI() } }
    private fun enterCameraI() {
        if (!live || cursorMode || cam.on || cam.waiting) return
        cam.press()
    }

    /** Tombol refresh ditahan: angkat 'jari' kamera. */
    fun pauseCamera() { h.post { pauseCameraI() } }
    private fun pauseCameraI() {
        h.removeCallbacks(idleR); h.removeCallbacks(glideR)
        gliding = false; glide.clear()
        cam.lift()
    }

    // ---- mode kursor (untuk menu game) ----
    fun toggleCursor() { h.post { setCursorModeI(!cursorMode) } }

    fun setCursorMode(on: Boolean) { h.post { setCursorModeI(on) } }
    private fun setCursorModeI(on: Boolean) {
        if (on == cursorMode) return
        cursorMode = on
        if (on) {
            // kursor mulai dari posisi terakhir (tidak otomatis ke tengah)
            h.removeCallbacks(idleR); h.removeCallbacks(glideR); gliding = false; glide.clear()
            cam.lift()
        } else if (curId >= 0) {
            t(2, curId, 0f, 0f); used.remove(curId); curId = -1
        }
        curX = px; curY = py
        cursorListener?.let { l -> val a = px; val b = py; ui.post { l(a, b, on) } }
        if (!on) enterCameraI()
    }

    private fun moveCursor(dx: Float, dy: Float) {
        // jauhkan dari tepi layar supaya tidak memicu gestur sistem (home/back/recent)
        px = (px + dx * p.mouseSpeed / sw).coerceIn(0f, 1f)
        py = (py + dy * p.mouseSpeed / sh).coerceIn(0f, 1f)
        curX = px; curY = py
        cursorListener?.let { l -> val a = px; val b = py; ui.post { l(a, b, true) } }
        if (curId >= 0) t(1, curId, px, py)
    }

    /** Tanya UI (thread utama) apakah klik ini mengenai bola S; ditunggu maksimal 80 ms. */
    private fun guard(x: Float, y: Float): Boolean {
        val g = clickGuard ?: return false
        val r = java.util.concurrent.atomic.AtomicBoolean(false)
        val l = java.util.concurrent.CountDownLatch(1)
        ui.post { try { r.set(g(x, y)) } catch (_: Throwable) {} ; l.countDown() }
        try { l.await(80, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: Throwable) {}
        return r.get()
    }

    private fun cursorClick(d: Boolean) {
        if (d) { if (curId < 0) { if (guard(px, py)) return; curId = alloc(); t(0, curId, px, py) } }
        else if (curId >= 0) { t(2, curId, 0f, 0f); used.remove(curId); curId = -1 }
    }

    /** Refresh mouse: angkat 'jari' kamera & reset gerak, supaya mouse kembali seperti semula. */
    fun refreshMouse() { h.post { refreshMouseI() } }
    private fun refreshMouseI() {
        pauseCameraI()
        if (cursorMode) setCursorModeI(false)
        enterCameraI()
    }

    fun releaseAll() { h.post { releaseAllI() } }
    fun shutdown() { h.post { releaseAllI(); ht.quitSafely() } }
    private fun releaseAllI() {
        h.removeCallbacksAndMessages(null)
        reps.clear(); gliding = false; glide.clear(); cam.forget()
        for (i in 0..12) t(2, i, 0f, 0f)
        t(2, CAM_ALT, 0f, 0f)
        if (curId > 12) t(2, curId, 0f, 0f)
        curId = -1
        held.clear(); pid.clear(); used.clear()
        analogOn = false
        if (cursorMode) { cursorMode = false; cursorListener?.let { l -> val a = px; val b = py; ui.post { l(a, b, false) } } }
    }
}
