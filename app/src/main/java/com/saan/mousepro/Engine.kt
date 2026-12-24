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
    private val ctxRef = ctx.applicationContext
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
        if (k == p.kSensi && p.kSensi >= 0) { if (rawOn) try { Svc.service?.camSens(if (d) p.sensAlt else 1f) } catch (_: Throwable) {} }
        if (d && p.sound && k < 1000) { sound.vol = p.soundVol; sound.type = p.soundType; sound.play() }
        if (cursorMode && k == M_LEFT) { if (!d && !rawOn) core.fire(false); cursorClick(d); return }
        if (k == M_LEFT && live && fireMap() != null) { if (!rawOn) { applyCfg(); core.fire(d) }; return }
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

    private var analogReady = false
    private var analogGen = 0
    private fun analog() {
        val dx = (if (32 in held) 1 else 0) - (if (29 in held) 1 else 0)
        val dy = (if (47 in held) 1 else 0) - (if (51 in held) 1 else 0)
        if (dx == 0 && dy == 0) {
            analogGen++
            if (analogOn) { t(2, 0, 0f, 0f); analogOn = false; analogReady = false }
            return
        }
        if (!analogOn) {
            // sentuh di titik tengah dulu & beri waktu game membaca titik awal, baru geser (kalau langsung geser, arah jadi miring)
            t(0, 0, p.analogX, p.analogY); analogOn = true; analogReady = false
            val g = ++analogGen
            h.postDelayed({ if (g == analogGen && analogOn) { analogReady = true; analogMove() } }, 45)
            return
        }
        if (analogReady) analogMove()
    }

    private fun analogMove() {
        val dx = (if (32 in held) 1 else 0) - (if (29 in held) 1 else 0)
        val dy = (if (47 in held) 1 else 0) - (if (51 in held) 1 else 0)
        if (dx == 0 && dy == 0) return
        val l = hypot(dx.toFloat(), dy.toFloat())
        val ux = dx / l; val uy = dy / l                 // arah murni: W atas, S bawah, A kiri, D kanan
        val asp = sw.toFloat() / sh                      // supaya jarak piksel di X dan Y sama
        // jarak geser dibuat lebih jauh dari tepi joystick (game membatasinya sendiri) supaya arah tetap lurus
        // walau titik tengah di editor meleset sedikit; dijaga agar tetap di dalam layar tanpa mengubah arah.
        var r = p.analogR * 2.2f
        val vx = ux; val vy = uy * asp
        if (vx > 0f) r = min(r, (.99f - p.analogX) / vx) else if (vx < 0f) r = min(r, (p.analogX - .01f) / -vx)
        if (vy > 0f) r = min(r, (.99f - p.analogY) / vy) else if (vy < 0f) r = min(r, (p.analogY - .01f) / -vy)
        r = maxOf(r, 0f)
        t(1, 0, p.analogX + vx * r, p.analogY + vy * r)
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
    // kamera: mesin yang sama dipakai di proses Shizuku (CamCore). Di sini hanya cadangan kalau mouse mentah tidak bisa dibaca.
    private val core = CamCore({ a, id, x, y -> t(a, id, x, y) }, { SystemClock.uptimeMillis() }, { System.nanoTime() },
        { ms, f -> h.postDelayed({ try { f() } catch (_: Throwable) {} }, ms) })
    /** true kalau mouse sedang dibaca langsung oleh proses Shizuku. */
    @Volatile var rawOn = false; private set
    @Volatile var rawMsg = ""; private set
    private var rawTried = 0L

    /** Tombol tembak = pemetaan klik kiri bertipe HOLD. */
    private fun fireMap(): KeyMap? = p.keys.firstOrNull { it.key == M_LEFT && it.type == "HOLD" }

    private fun cfg(): FloatArray {
        val f = fireMap()
        return floatArrayOf(p.camX, p.camY, 1f, 1f, 0f, 0f,
            p.sensX, p.sensY, p.mouseSpeed, p.accel, if (p.invertY) 1f else 0f, sw.toFloat(), sh.toFloat(), p.adsMul, p.mouseRot.toFloat(),
            f?.x ?: -1f, f?.y ?: -1f)
    }

    private fun applyCfg() {
        core.camX = p.camX; core.camY = p.camY; core.area = 1f; core.overlap = true; core.relMs = 0
        val f = fireMap(); core.fireX = f?.x ?: -1f; core.fireY = f?.y ?: -1f
        core.sensX = p.sensX; core.sensY = p.sensY; core.speed = p.mouseSpeed; core.accel = p.accel
        core.invertY = p.invertY; core.sw = sw; core.sh = sh
        core.ads = (if (M_RIGHT in held) p.adsMul else 1f) * (if (p.kSensi >= 0 && p.kSensi in held) p.sensAlt else 1f)
        core.leftHeld = M_LEFT in held
    }

    /** Coba aktifkan pembacaan mouse mentah di proses Shizuku (maksimal sekali tiap 3 detik). */
    private fun ensureRaw() {
        // Pembacaan /dev/input dimatikan: jalur Android (pointer capture) dipakai di semua HP dan sama andalnya dengan mode kursor.
        rawOn = false; rawMsg = "jalur Android"
        try { Svc.service?.rawStop() } catch (_: Throwable) {}
    }

    private fun camOn(a: Boolean) {
        if (rawOn) {
            try {
                val s = Svc.service
                if (a) { s?.camConfig(cfg()); s?.camMode(1) } else s?.camMode(0)
            } catch (e: Throwable) { rawOn = false }
            core.setActive(false)
        } else { if (a) applyCfg(); core.setActive(a) }
    }

    /** true selama mode game (kamera aktif). */
    @Volatile var live = false
        set(v) { field = v; h.post { if (v) ensureRaw() else camOn(false) } }

    /** Dipanggil untuk setiap event mouse (delta piksel). */
    fun mouseMove(dx: Float, dy: Float) { h.post { mouseMoveI(dx, dy) } }
    private fun mouseMoveI(dx: Float, dy: Float) {
        moveListener?.let { l -> ui.post { l(dx, dy) } }
        if (cursorMode) { moveCursor(dx, dy); return }
        if (!live || rawOn) return          // mode mentah: gerak kamera diurus proses Shizuku
        applyCfg(); core.feed(dx, dy)
    }

    /** Sentuh titik CAM lebih dulu supaya gerakan pertama langsung terasa. */
    fun enterCamera() { h.post { enterCameraI() } }
    private fun enterCameraI() { if (!live || cursorMode) return; ensureRaw(); camOn(true) }

    /** Tombol refresh ditahan: angkat 'jari' kamera. */
    fun pauseCamera() { h.post { pauseCameraI() } }
    private fun pauseCameraI() { camOn(false) }

    // ---- mode kursor (untuk menu game) ----
    fun toggleCursor() { h.post { setCursorModeI(!cursorMode) } }

    fun setCursorMode(on: Boolean) { h.post { setCursorModeI(on) } }
    private fun setCursorModeI(on: Boolean) {
        if (on == cursorMode) return
        cursorMode = on
        if (on) {
            // kursor Saan (Alt / tahan refresh) muncul di tengah layar
            px = .5f; py = .5f
            camOn(false)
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
        reps.clear()
        camOn(false); core.releaseAll()
        for (i in 0..12) t(2, i, 0f, 0f)
        t(2, 30, 0f, 0f)
        if (curId > 12) t(2, curId, 0f, 0f)
        curId = -1
        held.clear(); pid.clear(); used.clear()
        analogOn = false; analogReady = false; analogGen++
        if (cursorMode) { cursorMode = false; cursorListener?.let { l -> val a = px; val b = py; ui.post { l(a, b, false) } } }
    }
}
