package com.saan.mousepro

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.abs

/** Overlay keyboard + mouse. Gaya: 1 = full, 2 = 60%, 3 = sepertiga (tombol 1-5, TAB-T, CAPS-G, SHIFT-V). */
class KbMouseView(c: Context, private val p: Profile) : View(c) {
    private class K(val l: String, val code: Int, val x: Float, val y: Float, val w: Float = 1f, val h: Float = .95f)

    private var keys: List<K> = emptyList()
    private var style = -1
    private var kw = 10.4f; private var kh = 5.7f
    private var mouseX = 7.3f; private var mouseY = 0f

    private val down = HashSet<Int>()
    private var mL = false; private var mR = false; private var mM = false
    private var dx = 0f; private var dy = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun aspect() = kw / kh

    /** Muat ulang tata letak sesuai Profile. */
    fun apply() {
        if (p.kbStyle != style) { style = p.kbStyle; build() }
        invalidate()
    }

    fun setKey(c: Int, d: Boolean) { if (d) down += c else down -= c; invalidate() }
    fun setMouse(code: Int, d: Boolean) {
        when (code) { M_LEFT -> mL = d; M_RIGHT -> mR = d; M_MID -> mM = d }; invalidate()
    }
    fun moveDot(x: Float, y: Float) {
        dx = (dx + x * .08f).coerceIn(-1f, 1f); dy = (dy + y * .08f).coerceIn(-1f, 1f); invalidate()
    }

    // ------------------------------------------------------------------ tata letak
    private fun letter(ch: Char) = 29 + (ch - 'A')
    private fun digit(ch: Char) = if (ch == '0') 7 else 8 + (ch - '1')

    private fun mainBlock(out: MutableList<K>, y0: Float, withEsc: Boolean) {
        fun row(r: Int, items: List<Triple<String, Int, Float>>) {
            var x = 0f
            for ((l, c, w) in items) { out.add(K(l, c, x, y0 + r * 1.1f, w)); x += w }
        }
        val top = ArrayList<Triple<String, Int, Float>>()
        top.add(if (withEsc) Triple("Esc", 111, 1f) else Triple("`", 68, 1f))
        for (ch in "1234567890") top.add(Triple(ch.toString(), digit(ch), 1f))
        top.add(Triple("-", 69, 1f)); top.add(Triple("=", 70, 1f)); top.add(Triple("⌫", 67, 2f))
        row(0, top)
        val r1 = arrayListOf(Triple("Tab", 61, 1.5f))
        for (ch in "QWERTYUIOP") r1.add(Triple(ch.toString(), letter(ch), 1f))
        r1.add(Triple("[", 71, 1f)); r1.add(Triple("]", 72, 1f)); r1.add(Triple("\\", 73, 1.5f))
        row(1, r1)
        val r2 = arrayListOf(Triple("Caps", 115, 1.75f))
        for (ch in "ASDFGHJKL") r2.add(Triple(ch.toString(), letter(ch), 1f))
        r2.add(Triple(";", 74, 1f)); r2.add(Triple("'", 75, 1f)); r2.add(Triple("Enter", 66, 2.25f))
        row(2, r2)
        val r3 = arrayListOf(Triple("Shift", 59, 2.25f))
        for (ch in "ZXCVBNM") r3.add(Triple(ch.toString(), letter(ch), 1f))
        r3.add(Triple(",", 55, 1f)); r3.add(Triple(".", 56, 1f)); r3.add(Triple("/", 76, 1f))
        r3.add(Triple("Shift", 60, 2.75f))
        row(3, r3)
        row(4, listOf(Triple("Ctrl", 113, 1.5f), Triple("Alt", 57, 1.5f), Triple("Space", 62, 9f),
            Triple("Alt", 58, 1.5f), Triple("Ctrl", 114, 1.5f)))
    }

    private fun build() {
        val k = ArrayList<K>()
        when (style) {
            3 -> {
                // sepertiga: 1-5, TAB-T, CAPS-G, SHIFT-V, CTRL ALT SPACE
                for (i in 0 until 5) k.add(K("${i + 1}", 8 + i, .8f + i, 0f))
                k.add(K("Tab", 61, 0f, 1.1f, 1.5f))
                var x = 1.6f
                for (ch in "QWERT") { k.add(K(ch.toString(), letter(ch), x, 1.1f)); x += 1f }
                k.add(K("Caps", 115, 0f, 2.2f, 1.8f))
                x = 1.9f
                for (ch in "ASDFG") { k.add(K(ch.toString(), letter(ch), x, 2.2f)); x += 1f }
                k.add(K("Shift", 59, 0f, 3.3f, 2.2f))
                x = 2.3f
                for (ch in "ZXCV") { k.add(K(ch.toString(), letter(ch), x, 3.3f)); x += 1f }
                k.add(K("Ctrl", 113, 0f, 4.4f, 1.5f)); k.add(K("Alt", 57, 1.6f, 4.4f, 1.2f))
                k.add(K("Space", 62, 2.9f, 4.4f, 4f))
                mouseX = 7.3f; mouseY = 0f
                kw = .3f + 7.3f + 2.4f + .3f; kh = .3f + 4.4f + .95f + .3f
            }
            2 -> {
                mainBlock(k, 0f, true)
                mouseX = 15.3f; mouseY = 0f
                kw = .3f + 15.3f + 2.4f + .3f; kh = .3f + 4.4f + .95f + .3f
            }
            else -> {
                // full: baris F, blok utama, navigasi, panah, numpad
                k.add(K("Esc", 111, 0f, 0f))
                for (i in 0 until 12) k.add(K("F${i + 1}", 131 + i, 2f + i + (i / 4) * .5f, 0f))
                val tmp = ArrayList<K>()
                mainBlock(tmp, 1.4f, false)
                k.addAll(tmp)
                val nx = 15.5f
                k.add(K("Ins", 124, nx, 1.4f)); k.add(K("Home", 122, nx + 1, 1.4f)); k.add(K("PgUp", 92, nx + 2, 1.4f))
                k.add(K("Del", 112, nx, 2.5f)); k.add(K("End", 123, nx + 1, 2.5f)); k.add(K("PgDn", 93, nx + 2, 2.5f))
                k.add(K("↑", 19, nx + 1, 4.7f)); k.add(K("←", 21, nx, 5.8f)); k.add(K("↓", 20, nx + 1, 5.8f)); k.add(K("→", 22, nx + 2, 5.8f))
                val px = 19f; val y0 = 1.4f
                k.add(K("Num", 143, px, y0)); k.add(K("/", 154, px + 1, y0)); k.add(K("*", 155, px + 2, y0)); k.add(K("-", 156, px + 3, y0))
                k.add(K("7", 151, px, y0 + 1.1f)); k.add(K("8", 152, px + 1, y0 + 1.1f)); k.add(K("9", 153, px + 2, y0 + 1.1f))
                k.add(K("+", 157, px + 3, y0 + 1.1f, 1f, 2.05f))
                k.add(K("4", 148, px, y0 + 2.2f)); k.add(K("5", 149, px + 1, y0 + 2.2f)); k.add(K("6", 150, px + 2, y0 + 2.2f))
                k.add(K("1", 145, px, y0 + 3.3f)); k.add(K("2", 146, px + 1, y0 + 3.3f)); k.add(K("3", 147, px + 2, y0 + 3.3f))
                k.add(K("⏎", 160, px + 3, y0 + 3.3f, 1f, 2.05f))
                k.add(K("0", 144, px, y0 + 4.4f, 2f)); k.add(K(".", 158, px + 2, y0 + 4.4f))
                mouseX = 23.5f; mouseY = 1.4f
                kw = .3f + 23.5f + 2.4f + .3f; kh = .3f + 5.8f + .95f + .3f
            }
        }
        keys = k
    }

    // ------------------------------------------------------------------ gambar
    private fun box(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, on: Boolean, col: Int,
                    fill: Int = 0xFF262B2F.toInt()) {
        paint.style = Paint.Style.FILL; paint.color = if (on) col else fill
        c.drawRoundRect(l, t, r, b, rad, rad, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.5f
        paint.color = if (on) col else 0xFF3F464C.toInt()
        c.drawRoundRect(l, t, r, b, rad, rad, paint)
    }

    override fun onDraw(c: Canvas) {
        if (keys.isEmpty()) build()
        val col = Palette.colors[p.kbColor.coerceIn(0, 7)]
        val u = minOf(width / kw, height / kh); val o = .3f * u
        paint.style = Paint.Style.FILL; paint.color = 0xD9111517.toInt()
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), u * .4f, u * .4f, paint)
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        for (k in keys) {
            val on = k.code in down
            val l = o + k.x * u; val t = o + k.y * u; val r = l + k.w * u - .1f * u; val b = t + k.h * u
            box(c, l, t, r, b, u * .12f, on, col)
            paint.style = Paint.Style.FILL
            paint.color = if (on) 0xFF0B0F10.toInt() else 0xFFE4E8EA.toInt()
            paint.textSize = u * (if (k.l.length > 2) .3f else .4f)
            c.drawText(k.l, (l + r) / 2, (t + b) / 2 - (paint.ascent() + paint.descent()) / 2, paint)
        }
        val x0 = o + mouseX * u; val y0 = o + mouseY * u
        box(c, x0, y0, x0 + 2.4f * u, y0 + 4.9f * u, u * 1.1f, false, col, 0xFF1A1F22.toInt())
        box(c, x0, y0, x0 + 1.15f * u, y0 + 1.9f * u, u * .5f, mL, col, 0xFF2B3136.toInt())
        box(c, x0 + 1.25f * u, y0, x0 + 2.4f * u, y0 + 1.9f * u, u * .5f, mR, col, 0xFF2B3136.toInt())
        box(c, x0 + 1.05f * u, y0 + .3f * u, x0 + 1.35f * u, y0 + 1f * u, u * .1f, mM, col, 0xFF4A5258.toInt())
        val cxm = x0 + 1.2f * u; val cym = y0 + 3.4f * u
        paint.style = Paint.Style.STROKE; paint.strokeWidth = u * .08f; paint.color = col
        c.drawCircle(cxm, cym, .85f * u, paint)
        paint.style = Paint.Style.FILL; paint.color = col
        c.drawCircle(cxm + dx * .6f * u, cym + dy * .6f * u, .16f * u, paint)
        if (abs(dx) > .01f || abs(dy) > .01f) { dx *= .85f; dy *= .85f; postInvalidateOnAnimation() }
    }
}
