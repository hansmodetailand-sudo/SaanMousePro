package com.saan.mousepro

import android.content.Context
import android.graphics.*
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import com.google.gson.Gson
import kotlin.math.hypot

class EditorView(c: Context, private val p: Profile, private val onSave: () -> Unit) : View(c) {
    private class Node(val label: String, val km: KeyMap?, val get: () -> PointF, val set: (Float, Float) -> Unit)

    var onExit: (() -> Unit)? = null
    private var snap = ""
    private val d = c.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dark = 0xFF3A3F47.toInt()
    private val light = 0xF2EDEEF0.toInt()
    private var drag: Node? = null
    private var adding = false
    private var recWait = false
    private var rec: KeyMap? = null
    private var lastTap = 0L
    private var sx = 0f; private var sy = 0f; private var moved = false

    private val tbAdd = RectF(); private val tbCancel = RectF(); private val tbOk = RectF()
    private val steps = ArrayList<Triple<RectF, Int, Int>>()
    private var rw = 0; private var rd = 0
    private var stepping = false; private var ui = false
    private val rep = object : Runnable {
        override fun run() { put(rw, get(rw) + rd * .05f); invalidate(); postDelayed(this, 80) }
    }

    override fun onVisibilityChanged(v: View, vis: Int) {
        super.onVisibilityChanged(v, vis)
        if (v === this && vis == VISIBLE) snap = Gson().toJson(p)
    }
    override fun onDetachedFromWindow() { removeCallbacks(rep); super.onDetachedFromWindow() }

    private fun get(w: Int) = when (w) { 0 -> p.sensX; 1 -> p.sensY; else -> p.adsMul }
    private fun put(w: Int, v: Float) {
        val hi = if (w == 2) 1.5f else 5f
        val r = Math.round(v.coerceIn(.2f, hi) * 100) / 100f
        when (w) { 0 -> p.sensX = r; 1 -> p.sensY = r; else -> p.adsMul = r }
    }

    private fun restore() {
        try {
            val o = Gson().fromJson(snap, Profile::class.java) ?: return
            p.sensX = o.sensX; p.sensY = o.sensY; p.adsMul = o.adsMul
            p.smooth = o.smooth; p.invertY = o.invertY
            p.camX = o.camX; p.camY = o.camY; p.camRange = o.camRange
            p.analogX = o.analogX; p.analogY = o.analogY; p.analogR = o.analogR
            p.sound = o.sound; p.soundVol = o.soundVol; p.showOverlay = o.showOverlay
            p.keys.clear(); p.keys.addAll(o.keys)
        } catch (_: Exception) {}
    }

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
        val x = e.x; val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                ui = false
                if (tbAdd.contains(x, y)) { recWait = false; adding = true; ui = true; invalidate(); return true }
                if (tbCancel.contains(x, y)) {
                    restore(); rec = null; adding = false; recWait = false; onSave()
                    ui = true; invalidate(); onExit?.invoke(); return true
                }
                if (tbOk.contains(x, y)) { finish(); ui = true; onExit?.invoke(); return true }
                for ((r, w, dir) in steps) if (r.contains(x, y)) {
                    rw = w; rd = dir; put(w, get(w) + dir * .05f); invalidate()
                    stepping = true; ui = true; postDelayed(rep, 400); return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (stepping) { removeCallbacks(rep); stepping = false; onSave() }
                if (ui) { ui = false; return true }
            }
        }
        if (ui) return true

        val nx = x / width; val ny = y / height
        val r = rec
        if (r != null) {
            if (e.action == MotionEvent.ACTION_UP) {
                val n = System.currentTimeMillis()
                r.macro.add(Step(nx, ny, 40, if (lastTap == 0L) 0 else n - lastTap)); lastTap = n; invalidate()
            }
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                sx = x; sy = y; moved = false
                drag = nodes().minByOrNull { hypot(it.get().x * width - x, it.get().y * height - y) }
                    ?.takeIf { hypot(it.get().x * width - x, it.get().y * height - y) < 40 * d }
                gd.onTouchEvent(e)
            }
            MotionEvent.ACTION_MOVE -> {
                gd.onTouchEvent(e)
                if (hypot(x - sx, y - sy) > 10 * d) moved = true
                if (moved) { drag?.set?.invoke(nx.coerceIn(0f, 1f), ny.coerceIn(0f, 1f)); invalidate() }
            }
            MotionEvent.ACTION_UP -> { gd.onTouchEvent(e); if (moved && drag != null) onSave(); drag = null }
            else -> gd.onTouchEvent(e)
        }
        return true
    }

    private fun tri(c: Canvas, cx: Float, cy: Float, up: Boolean) {
        val s = 9 * d; val path = Path()
        if (up) { path.moveTo(cx, cy - s); path.lineTo(cx - s, cy + s * .6f); path.lineTo(cx + s, cy + s * .6f) }
        else { path.moveTo(cx, cy + s); path.lineTo(cx - s, cy - s * .6f); path.lineTo(cx + s, cy - s * .6f) }
        path.close(); paint.style = Paint.Style.FILL; paint.color = Color.WHITE; c.drawPath(path, paint)
    }

    private fun stepper(c: Canvas, px: Float, cy: Float, name: String, w: Int) {
        val h = 22 * d
        val up = RectF(px - h, cy - 62 * d, px + h, cy - 22 * d)
        val dn = RectF(px - h, cy + 22 * d, px + h, cy + 62 * d)
        steps.add(Triple(up, w, 1)); steps.add(Triple(dn, w, -1))
        paint.style = Paint.Style.FILL; paint.color = 0xAA000000.toInt()
        c.drawRoundRect(RectF(px - h, cy - 62 * d, px + h, cy + 62 * d), 12 * d, 12 * d, paint)
        tri(c, px, up.centerY(), true); tri(c, px, dn.centerY(), false)
        paint.color = 0xFF9FE8C8.toInt(); paint.textSize = 11 * d
        c.drawText(name, px, cy - 8 * d, paint)
        paint.color = Color.WHITE; paint.textSize = 13 * d
        c.drawText("%.2f".format(get(w)), px, cy + 10 * d, paint)
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(0x44000000)
        steps.clear()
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
            paint.style = Paint.Style.FILL; paint.color = light
            c.drawCircle(cx, cy, 24 * d, paint)
            paint.style = Paint.Style.STROKE; paint.color = dark
            paint.strokeWidth = if (n.km?.type == "HOLD") 5 * d else 2 * d
            c.drawCircle(cx, cy, 24 * d, paint)
            paint.style = Paint.Style.FILL; paint.textSize = 11 * d
            c.drawText(n.label, cx, cy - (paint.ascent() + paint.descent()) / 2, paint)
        }
        // stepper X / Y / ADS di dekat CAM
        val ccx = p.camX * width; val ccy = p.camY * height
        val lo = 40 * d; val hi = width - 40 * d
        stepper(c, (ccx - 64 * d).coerceIn(lo, hi), ccy, "X", 0)
        stepper(c, (ccx + 64 * d).coerceIn(lo, hi), ccy, "Y", 1)
        stepper(c, (ccx + 128 * d).coerceIn(lo, hi), ccy, "ADS", 2)

        rec?.macro?.forEachIndexed { i, s ->
            paint.style = Paint.Style.FILL; paint.color = dark
            c.drawCircle(s.x * width, s.y * height, 16 * d, paint)
            paint.color = Color.WHITE; paint.textSize = 12 * d
            c.drawText("${i + 1}", s.x * width, s.y * height - (paint.ascent() + paint.descent()) / 2, paint)
        }

        // toolbar atas
        val bw = 56 * d; val gap = 10 * d; val top = 14 * d
        val total = bw * 3 + gap * 4
        val left = (width - total) / 2
        paint.style = Paint.Style.FILL; paint.color = 0xF2D9DCE0.toInt()
        c.drawRoundRect(RectF(left, top, left + total, top + 56 * d + gap), 18 * d, 18 * d, paint)
        val rs = listOf(tbAdd, tbCancel, tbOk); val tx = listOf("+", "✕", "✓")
        for (i in 0..2) {
            val l = left + gap + i * (bw + gap)
            rs[i].set(l, top + gap / 2, l + bw, top + gap / 2 + 52 * d)
            paint.style = Paint.Style.FILL; paint.color = dark
            c.drawRoundRect(rs[i], 12 * d, 12 * d, paint)
            paint.color = Color.WHITE; paint.textSize = 22 * d
            c.drawText(tx[i], rs[i].centerX(), rs[i].centerY() - (paint.ascent() + paint.descent()) / 2, paint)
        }
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE; paint.textSize = 13 * d
        c.drawText(when {
            adding -> "Tekan tombol keyboard/mouse yang mau ditambahkan"
            recWait -> "Tekan tombol pemicu makro"
            rec != null -> "Rekam: tap layar berurutan, lalu ketuk ✓"
            else -> "Seret = pindah • Tap = TAP/HOLD • Tahan = hapus • ▲▼ = sensi X/Y"
        }, width / 2f, top + 56 * d + gap + 22 * d, paint)
    }
}
