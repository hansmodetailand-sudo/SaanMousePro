package com.saan.mousepro

import android.os.SystemClock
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

    @Synchronized
    override fun touch(action: Int, id: Int, x: Float, y: Float) {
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
