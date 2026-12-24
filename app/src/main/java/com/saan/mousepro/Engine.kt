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
    private var analogOn = false; private var camOn = false
    private var cx = 0f; private var cy = 0f

    // posisi kursor bebas
    private var px = .5f; private var py = .5f; private var curId = -1

    // polling rate mouse: gerakan dikumpulkan lalu dilepas sesuai Hz
    private var ax = 0f; private var ay = 0f
    private var lastFlush = 0L; private var pending = false
    private val flushR = Runnable { pending = false; flush() }
    /** Kalau mouse diam, angkat 'jari' kamera supaya tidak ada sentuhan menggantung. */
    private val idleR = Runnable {
        // saat mouse diam: kalau titik kamera sudah jauh dari tengah, geser balik ke tengah (jari diangkat & disentuh lagi)
        if (camOn && !cursorMode && !repress && M_LEFT !in held && (abs(cx - p.camX) > effH() * .3f || abs(cy - p.camY) > effV() * .3f)) {
            t(2, 1, 0f, 0f); cx = p.camX; cy = p.camY
            if (p.antiFreeze) { repress = true; h.postDelayed(pressR, 10) } else { t(0, 1, cx, cy); pressAt = SystemClock.uptimeMillis() }
        }
    }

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

    /** Dipanggil untuk setiap event mouse (delta piksel). */
    fun mouseMove(dx: Float, dy: Float) { h.post { mouseMoveI(dx, dy) } }
    private fun mouseMoveI(dx: Float, dy: Float) {
        moveListener?.let { l -> ui.post { l(dx, dy) } }
        ax += dx; ay += dy
        val iv = maxOf(4L, 1000L / p.hz.coerceIn(60, 2000))
        val now = SystemClock.uptimeMillis()
        if (now - lastFlush >= iv) {
            h.removeCallbacks(flushR); pending = false; flush()
        } else if (!pending) {
            pending = true; h.postAtTime(flushR, lastFlush + iv)
        }
    }

    private fun flush() {
        lastFlush = SystemClock.uptimeMillis()
        val dx = ax; val dy = ay
        ax = 0f; ay = 0f
        if (dx == 0f && dy == 0f) return
        if (cursorMode) moveCursor(dx, dy) else { moveCam(dx, dy); h.removeCallbacks(idleR); h.postDelayed(idleR, 220) }
    }

    /** true selama mode game (kamera aktif). */
    @Volatile var live = false

    /** Letakkan 'jari' kamera di titik tengah sebelum mouse digerakkan, supaya gerakan pertama langsung terasa mulus. */
    fun enterCamera() { h.post { enterCameraI() } }
    private fun enterCameraI() {
        if (!live || cursorMode || camOn) return
        cx = p.camX; cy = p.camY; t(0, 1, cx, cy); camOn = true; pressAt = SystemClock.uptimeMillis()
    }

    /** Jangkauan 'jari' kamera. Dibuat lebar supaya jarang perlu dikembalikan ke tengah (itu yang terasa macet). */
    private fun effH() = p.camH()
    private fun effV() = p.camV(sw.toFloat() / sh)

    /** Tombol refresh ditahan: angkat 'jari' kamera. */
    fun pauseCamera() { h.post { pauseCameraI() } }
    private fun pauseCameraI() {
        h.removeCallbacks(flushR); h.removeCallbacks(idleR); h.removeCallbacks(pressR); repress = false
        pending = false; ax = 0f; ay = 0f
        if (camOn) { t(2, 1, 0f, 0f); camOn = false }
    }

    // jari kamera sedang 'diangkat' menunggu sentuh ulang (anti-freeze: beri jeda ~1 frame antara angkat dan sentuh)
    @Volatile private var repress = false
    private var pressAt = 0L
    private val pressR = Runnable {
        if (repress && camOn && !cursorMode) { t(0, 1, cx, cy); pressAt = SystemClock.uptimeMillis() }
        repress = false
    }

    private fun moveCam(dx: Float, dy: Float) {
        val ads = (if (M_RIGHT in held) p.adsMul else 1f) * (if (p.kSensi >= 0 && p.kSensi in held) p.sensAlt else 1f)
        if (!camOn) { cx = p.camX; cy = p.camY; t(0, 1, cx, cy); camOn = true; pressAt = SystemClock.uptimeMillis() }
        // akselerasi: makin cepat digeser, makin jauh kameranya
        val boost = 1f + (p.accel / 10f) * min(hypot(dx, dy) / 20f, 2f)
        val k = p.mouseSpeed * boost
        val ddx = dx * p.sensX * ads * k / sw
        val ddy = dy * p.sensY * ads * k * (if (p.invertY) -1 else 1) / sh
        cx += ddx; cy += ddy
        if (repress) {
            // jari sedang di udara: gerakan tetap dihitung, dikirim saat jari menyentuh lagi
            cx = cx.coerceIn(p.camX - effH(), p.camX + effH()); cy = cy.coerceIn(p.camY - effV(), p.camY + effV())
            return
        }
        // lepas-ulang berkala walau belum sampai tepi (mencegah view Free Fire 'beku')
        if (p.relMs > 0 && SystemClock.uptimeMillis() - pressAt > p.relMs) {
            t(1, 1, cx, cy); t(2, 1, 0f, 0f)
            val nx = (cx - p.camX) * .0f; val ny = (cy - p.camY) * .0f
            cx = p.camX + nx; cy = p.camY + ny
            if (p.antiFreeze) { repress = true; h.postDelayed(pressR, 10) } else { t(0, 1, cx, cy); pressAt = SystemClock.uptimeMillis() }
            return
        }
        // keluar jangkauan: jari diangkat lalu disentuh lagi di sisi seberang (bukan di tengah),
        // supaya gerakan searah bisa lanjut jauh sebelum perlu dikembalikan lagi
        val eh = effH(); val ev = effV()
        var rx = cx - p.camX; var ry = cy - p.camY
        if (abs(rx) > eh || abs(ry) > ev) {
            // 1) geser dulu sampai batas supaya gerakan terakhir tidak hilang, 2) angkat, 3) sentuh lagi di sisi seberang
            //    dan langsung lanjutkan sisa gerakan (tanpa jeda)
            var bx = rx; var by = ry
            var nsx = rx; var nsy = ry; var nx = rx; var ny = ry
            if (abs(rx) > eh) {
                val sg = if (rx > 0) 1f else -1f
                val over = (abs(rx) - eh).coerceAtMost(eh * .6f)
                bx = sg * eh; nsx = -sg * eh * .8f; nx = nsx + sg * over
            }
            if (abs(ry) > ev) {
                val sg = if (ry > 0) 1f else -1f
                val over = (abs(ry) - ev).coerceAtMost(ev * .6f)
                by = sg * ev; nsy = -sg * ev * .8f; ny = nsy + sg * over
            }
            t(1, 1, p.camX + bx, p.camY + by)
            t(2, 1, 0f, 0f)
            if (p.antiFreeze) {
                // jeda ~10 ms antara angkat & sentuh ulang supaya Free Fire tidak menganggapnya satu sentuhan beku
                cx = p.camX + nx; cy = p.camY + ny
                repress = true; h.postDelayed(pressR, 10)
            } else {
                t(0, 1, p.camX + nsx, p.camY + nsy)
                t(1, 1, p.camX + nx, p.camY + ny)
                cx = p.camX + nx; cy = p.camY + ny; pressAt = SystemClock.uptimeMillis()
            }
        } else t(1, 1, cx, cy)
    }

    // ---- mode kursor (untuk menu game) ----
    fun toggleCursor() { h.post { setCursorModeI(!cursorMode) } }

    fun setCursorMode(on: Boolean) { h.post { setCursorModeI(on) } }
    private fun setCursorModeI(on: Boolean) {
        if (on == cursorMode) return
        cursorMode = on
        if (on) {
            // kursor mulai dari posisi terakhir (tidak otomatis ke tengah)
            h.removeCallbacks(pressR); repress = false
            if (camOn) { t(2, 1, 0f, 0f); camOn = false }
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
        h.removeCallbacks(flushR)
        pending = false; ax = 0f; ay = 0f
        if (cursorMode) setCursorModeI(false)
        // angkat lalu langsung sentuh lagi di titik tengah kamera = refresh instan
        if (camOn) t(2, 1, 0f, 0f)
        camOn = false
        enterCameraI()
    }

    fun releaseAll() { h.post { releaseAllI() } }
    fun shutdown() { h.post { releaseAllI(); ht.quitSafely() } }
    private fun releaseAllI() {
        h.removeCallbacksAndMessages(null)
        reps.clear(); pending = false; ax = 0f; ay = 0f
        for (i in 0..12) t(2, i, 0f, 0f)
        if (curId > 12) t(2, curId, 0f, 0f)
        curId = -1
        held.clear(); pid.clear(); used.clear()
        analogOn = false; camOn = false
        if (cursorMode) { cursorMode = false; cursorListener?.let { l -> val a = px; val b = py; ui.post { l(a, b, false) } } }
    }
}
