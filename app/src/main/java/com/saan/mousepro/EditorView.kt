package com.saan.mousepro

import android.content.Context
import android.graphics.*
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

class EditorView(c: Context, private val p: Profile, private val onSave: () -> Unit) : View(c) {
    private class Node(val label: String, val km: KeyMap?, val get: () -> PointF, val set: (Float, Float) -> Unit)

    private val d = c.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var drag: Node? = null
    private var adding = false
    private var recWait = false
    private var rec: KeyMap? = null
    private var lastTap = 0L
    private var sx = 0f; private var sy = 0f; private var moved = false

    private val gd = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
        override fun onLongPress(e: MotionEvent) {
            drag?.km?.let { p.keys.remove(it); drag = null; onSave(); invalidate() }
        }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            drag?.km?.let {
                if (it.type != "MACRO") { it.type = if (it.type == "HOLD") "TAP" else "HOLD"; onSave(); invalidate() }
            }
            return true
        }
    })

    private fun nodes(): List<Node> = listOf(
        Node("WASD", null, { PointF(p.analogX, p.analogY) }, { x, y -> p.analogX = x; p.analogY = y }),
        Node("CAM", null, { PointF(p.camX, p.camY) }, { x, y -> p.camX = x; p.camY = y })
    ) + p.keys.map { k -> Node(label(k.key), k, { PointF(k.x, k.y) }, { x, y -> k.x = x; k.y = y }) }

    fun addMode() { adding = true; invalidate() }
    fun recMode() { recWait = true; invalidate() }
    fun finish() { rec = null; recWait = false; adding = false; onSave(); invalidate() }

    fun onKey(k: Int) {
        if (adding) { p.keys.add(KeyMap(k, "TAP", .5f, .5f)); adding = false; onSave() }
        else if (recWait) {
            rec = KeyMap(k, "MACRO", .5f, .5f).also { p.keys.add(it) }; recWait = false; lastTap = 0L
        }
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x / width; val y = e.y / height
        val r = rec
        if (r != null) {
            if (e.action == MotionEvent.ACTION_UP) {
                val n = System.currentTimeMillis()
                r.macro.add(Step(x, y, 40, if (lastTap == 0L) 0 else n - lastTap)); lastTap = n; invalidate()
            }
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                sx = e.x; sy = e.y; moved = false
                drag = nodes().minByOrNull { hypot(it.get().x * width - e.x, it.get().y * height - e.y) }
                    ?.takeIf { hypot(it.get().x * width - e.x, it.get().y * height - e.y) < 40 * d }
                gd.onTouchEvent(e)
            }
            MotionEvent.ACTION_MOVE -> {
                gd.onTouchEvent(e)
                if (hypot(e.x - sx, e.y - sy) > 10 * d) moved = true
                if (moved) { drag?.set?.invoke(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f)); invalidate() }
            }
            MotionEvent.ACTION_UP -> { gd.onTouchEvent(e); if (moved && drag != null) onSave(); drag = null }
            else -> gd.onTouchEvent(e)
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(0x44000000)
        paint.textAlign = Paint.Align.CENTER
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * d; paint.color = 0xFFEDEEF0.toInt()
        paint.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
        c.drawRect((p.camX - p.camRange) * width, (p.camY - p.camRange * width / height) * height,
            (p.camX + p.camRange) * width, (p.camY + p.camRange * width / height) * height, paint)
        paint.pathEffect = null
        c.drawCircle(p.analogX * width, p.analogY * height, p.analogR * width, paint)
        for (n in nodes()) {
            val pt = n.get(); val cx = pt.x * width; val cy = pt.y * height
            if (n.km?.type == "MACRO") continue
            paint.style = Paint.Style.FILL; paint.color = 0xE6EDEEF0.toInt()
            c.drawCircle(cx, cy, 24 * d, paint)
            paint.style = Paint.Style.STROKE; paint.color = 0xFF3A3F47.toInt()
            paint.strokeWidth = if (n.km?.type == "HOLD") 5 * d else 2 * d
            c.drawCircle(cx, cy, 24 * d, paint)
            paint.style = Paint.Style.FILL; paint.textSize = 11 * d
            c.drawText(n.label, cx, cy - (paint.ascent() + paint.descent()) / 2, paint)
        }
        rec?.macro?.forEachIndexed { i, s ->
            paint.style = Paint.Style.FILL; paint.color = 0xFF3A3F47.toInt()
            c.drawCircle(s.x * width, s.y * height, 16 * d, paint)
            paint.color = Color.WHITE; paint.textSize = 12 * d
            c.drawText("${i + 1}", s.x * width, s.y * height - (paint.ascent() + paint.descent()) / 2, paint)
        }
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE; paint.textSize = 14 * d
        c.drawText(when {
            adding -> "Tekan tombol keyboard/mouse yang mau ditambahkan"
            recWait -> "Tekan tombol pemicu makro"
            rec != null -> "Rekam: tap layar berurutan, lalu pilih Simpan"
            else -> "Seret = pindah • Tap = TAP/HOLD (garis tebal) • Tahan = hapus"
        }, width / 2f, 36 * d, paint)
    }
}
