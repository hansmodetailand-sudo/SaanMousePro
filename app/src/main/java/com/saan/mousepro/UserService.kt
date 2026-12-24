package com.saan.mousepro

import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import java.io.FileInputStream
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.util.TreeMap
import kotlin.system.exitProcess

class UserService : IUserService.Stub() {
    private var w = 2400; private var h = 1080
    private val pts = TreeMap<Int, FloatArray>()
    private var downTime = 0L
    private val im: Any
    private val inj: java.lang.reflect.Method
    private val three: Boolean

    // ---- kamera langsung di proses ini: mouse dibaca mentah dari /dev/input, tanpa lewat Android / Binder
    private val ct = HandlerThread("saan-cam", Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
    private val ch = Handler(ct.looper)
    private val core = CamCore(
        { a, id, x, y -> try { touchI(a, id, x, y) } catch (_: Throwable) {} },
        { SystemClock.uptimeMillis() }, { System.nanoTime() },
        { ms, f -> ch.postDelayed({ try { f() } catch (_: Throwable) {} }, ms) })
    @Volatile private var rot = 0
    @Volatile private var adsMul = 1f
    @Volatile private var keyMul = 1f
    @Volatile private var rightHeld = false
    @Volatile private var rawRun = false
    @Volatile private var rawSession = 0
    private val readers = ArrayList<Thread>()
    private val readerPaths = ArrayList<String>()

    init {
        HiddenApiBypass.addHiddenApiExemptions("L")
        im = try {
            Class.forName("android.hardware.input.InputManagerGlobal").getMethod("getInstance").invoke(null)!!
        } catch (e: Throwable) {
            Class.forName("android.hardware.input.InputManager").getMethod("getInstance").invoke(null)!!
        }
        var t = false
        inj = try {
            im.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
        } catch (e: Throwable) {
            t = true
            im.javaClass.getMethod("injectInputEvent", InputEvent::class.java,
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        }
        three = t
    }

    override fun destroy() { exitProcess(0) }
    override fun setScreen(w: Int, h: Int) { this.w = w; this.h = h }

    override fun shell(cmd: String): String {
        return try {
            val pr = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
            val out = pr.inputStream.bufferedReader().readText()
            val err = pr.errorStream.bufferedReader().readText()
            pr.waitFor()
            (out + err).trim()
        } catch (e: Throwable) { "ERR: " + e.message }
    }

    override fun touch(action: Int, id: Int, x: Float, y: Float) = touchI(action, id, x, y)

    override fun camConfig(c: FloatArray) {
        if (c.size < 15) return
        core.camX = c[0]; core.camY = c[1]; core.area = c[2]; core.overlap = c[3] > .5f
        core.relMs = c[4].toInt(); core.glideK = c[5]; core.sensX = c[6]; core.sensY = c[7]
        core.speed = c[8]; core.accel = c[9]; core.invertY = c[10] > .5f
        core.sw = c[11].toInt().coerceAtLeast(1); core.sh = c[12].toInt().coerceAtLeast(1)
        adsMul = c[13]; rot = c[14].toInt(); applyAds()
        if (c.size >= 17) { core.fireX = c[15]; core.fireY = c[16] }
    }

    private fun applyAds() { core.ads = keyMul * (if (rightHeld) adsMul else 1f) }

    override fun camSens(f: Float) { keyMul = f; applyAds() }

    override fun camMode(m: Int) {
        ch.post {
            try {
                when (m) { 0 -> core.setActive(false); 1 -> core.setActive(true); else -> { core.setActive(true); core.refresh() } }
            } catch (_: Throwable) {}
        }
    }

    /** Cari mouse di /proc/bus/input/devices (perangkat yang punya REL_X dan REL_Y). */
    private fun findMice(): List<String> {
        val res = ArrayList<String>()
        try {
            val txt = java.io.File("/proc/bus/input/devices").readText()
            for (blk in txt.split("\n\n")) {
                var name = ""; var ev: String? = null; var rel = 0L
                for (ln in blk.lines()) {
                    if (ln.startsWith("N: Name=")) name = ln.substringAfter("Name=").trim('"')
                    if (ln.startsWith("H: Handlers=")) ev = Regex("event\\d+").find(ln)?.value
                    if (ln.startsWith("B: REL=")) rel = ln.substringAfter("REL=").trim().split(" ").last().toLongOrNull(16) ?: 0L
                }
                if (ev != null && (rel and 3L) == 3L) res.add("/dev/input/$ev")
            }
        } catch (_: Throwable) {}
        return res
    }

    override fun rawStart(): String {
        if (rawRun && readers.any { it.isAlive }) return "OK ${readers.size}"
        rawStop()
        val devs = findMice()
        if (devs.isEmpty()) return "ERR mouse tidak ditemukan di /proc/bus/input/devices"
        rawRun = true
        val session = ++rawSession
        var err = ""
        val sz = if (Process.is64Bit()) 24 else 16
        for (path in devs) {
            val fis = try { FileInputStream(path) } catch (e: Throwable) { err = path + ": " + (e.message ?: ""); continue }
            val t = Thread {
                val buf = ByteArray(sz * 64)
                var dx = 0; var dy = 0
                try {
                    while (rawRun && session == rawSession) {
                        val n = fis.read(buf)
                        if (n <= 0) break
                        var o = 0
                        while (o + sz <= n) {
                            val tp = (buf[o + sz - 8].toInt() and 255) or ((buf[o + sz - 7].toInt() and 255) shl 8)
                            val cd = (buf[o + sz - 6].toInt() and 255) or ((buf[o + sz - 5].toInt() and 255) shl 8)
                            val v = (buf[o + sz - 4].toInt() and 255) or ((buf[o + sz - 3].toInt() and 255) shl 8) or
                                ((buf[o + sz - 2].toInt() and 255) shl 16) or ((buf[o + sz - 1].toInt()) shl 24)
                            when (tp) {
                                2 -> { if (cd == 0) dx += v else if (cd == 1) dy += v }
                                1 -> when (cd) {
                                    272 -> { val dn = v != 0; ch.post { try { core.fire(dn) } catch (_: Throwable) {} } }
                                    273 -> { rightHeld = v != 0; applyAds() }
                                }
                                0 -> if (cd == 0 && (dx != 0 || dy != 0)) {
                                    val ex = dx.toFloat(); val ey = dy.toFloat(); dx = 0; dy = 0
                                    val r = rot
                                    ch.post {
                                        try {
                                            when (r) {
                                                1 -> core.feed(-ey, ex); 2 -> core.feed(-ex, -ey)
                                                3 -> core.feed(ey, -ex); else -> core.feed(ex, ey)
                                            }
                                        } catch (_: Throwable) {}
                                    }
                                }
                            }
                            o += sz
                        }
                    }
                } catch (_: Throwable) {} finally { try { fis.close() } catch (_: Throwable) {} }
            }
            t.isDaemon = true; t.name = "saan-raw"; t.start()
            readers.add(t); readerPaths.add(path)
        }
        if (readers.isEmpty()) { rawRun = false; return "ERR gagal membuka: $err" }
        return "OK ${readers.size}"
    }

    override fun rawStop() {
        rawRun = false; rawSession++
        // thread pembaca berhenti sendiri saat read() berikutnya selesai / error
        readers.clear(); readerPaths.clear()
        ch.post { try { core.setActive(false) } catch (_: Throwable) {} }
    }

    @Synchronized
    private fun touchI(action: Int, id0: Int, x: Float, y: Float) {
        val id = id0.coerceIn(0, 31)
        when (action) {
            0 -> {
                if (pts.containsKey(id)) { pts[id]!![0] = x * w; pts[id]!![1] = y * h; send(MotionEvent.ACTION_MOVE); return }
                if (pts.isEmpty()) downTime = SystemClock.uptimeMillis()
                pts[id] = floatArrayOf(x * w, y * h)
                send(if (pts.size == 1) MotionEvent.ACTION_DOWN
                     else MotionEvent.ACTION_POINTER_DOWN or (idx(id) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
            }
            1 -> pts[id]?.let { it[0] = x * w; it[1] = y * h; send(MotionEvent.ACTION_MOVE) }
            2 -> {
                if (!pts.containsKey(id)) return
                send(if (pts.size == 1) MotionEvent.ACTION_UP
                     else MotionEvent.ACTION_POINTER_UP or (idx(id) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
                pts.remove(id)
            }
        }
    }

    private fun idx(id: Int) = pts.keys.indexOf(id)

    private fun send(action: Int) {
        val ks = pts.keys.toList()
        val props = Array(ks.size) { MotionEvent.PointerProperties().apply { id = ks[it]; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val co = Array(ks.size) { MotionEvent.PointerCoords().apply { x = pts[ks[it]]!![0]; y = pts[ks[it]]!![1]; pressure = 1f; size = 1f } }
        val e = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, ks.size, props, co,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { if (three) inj.invoke(im, e, 0, -1) else inj.invoke(im, e, 0) } finally { e.recycle() }
    }
}
