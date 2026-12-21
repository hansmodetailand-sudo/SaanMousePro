package com.saan.mousepro

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.abs

class KbMouseView(c: Context) : View(c) {
    private class K(val l: String, val code: Int, val x: Float, val y: Float, val w: Float = 1f)
    private val keys = listOf(
        K("1", 8, .8f, 0f), K("2", 9, 1.8f, 0f), K("3", 10, 2.8f, 0f), K("4", 11, 3.8f, 0f), K("5", 12, 4.8f, 0f),
        K("Tab", 61, 0f, 1.1f, 1.5f), K("Q", 45, 1.6f, 1.1f), K("W", 51, 2.6f, 1.1f), K("E", 33, 3.6f, 1.1f),
        K("R", 46, 4.6f, 1.1f), K("T", 48, 5.6f, 1.1f),
        K("Caps", 115, 0f, 2.2f, 1.8f), K("A", 29, 1.9f, 2.2f), K("S", 47, 2.9f, 2.2f), K("D", 32, 3.9f, 2.2f),
        K("F", 34, 4.9f, 2.2f), K("G", 35, 5.9f, 2.2f),
        K("Shift", 59, 0f, 3.3f, 2.2f), K("Z", 54, 2.3f, 3.3f), K("X", 52, 3.3f, 3.3f),
        K("C", 31, 4.3f, 3.3f), K("V", 50, 5.3f, 3.3f),
        K("Ctrl", 113, 0f, 4.4f, 1.5f), K("Alt", 57, 1.6f, 4.4f, 1.2f), K("Space", 62, 2.9f, 4.4f, 4f)
    )
    private val down = HashSet<Int>()
    private var mL = false; private var mR = false; private var mM = false
    private var dx = 0f; private var dy = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private val bg = 0xE6D9DCE0.toInt(); private val key = 0xFFEDEEF0.toInt()
    private val dark = 0xFF3A3F47.toInt(); private val line = 0xFF9AA0A8.toInt()

    fun setKey(c: Int, d: Boolean) { if (d) down += c else down -= c; invalidate() }
    fun setMouse(code: Int, d: Boolean) {
        when (code) { M_LEFT -> mL = d; M_RIGHT -> mR = d; M_MID -> mM = d }; invalidate()
    }
    fun moveDot(x: Float, y: Float) {
        dx = (dx + x * .08f).coerceIn(-1f, 1f); dy = (dy + y * .08f).coerceIn(-1f, 1f); invalidate()
    }

    private fun box(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, on: Boolean) {
        p.style = Paint.Style.FILL; p.color = if (on) dark else key
        c.drawRoundRect(l, t, r, b, rad, rad, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = line
        c.drawRoundRect(l, t, r, b, rad, rad, p)
    }

    override fun onDraw(c: Canvas) {
        val u = minOf(width / 10.4f, height / 5.7f); val o = .3f * u
        p.style = Paint.Style.FILL; p.color = bg
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), u * .4f, u * .4f, p)
        p.textAlign = Paint.Align.CENTER; p.textSize = u * .38f
        for (k in keys) {
            val on = k.code in down
            val l = o + k.x * u; val t = o + k.y * u; val r = l + k.w * u - .1f * u; val b = t + .95f * u
            box(c, l, t, r, b, u * .12f, on)
            p.style = Paint.Style.FILL; p.color = if (on) Color.WHITE else dark
            c.drawText(k.l, (l + r) / 2, (t + b) / 2 - (p.ascent() + p.descent()) / 2, p)
        }
        val x0 = o + 7.3f * u
        box(c, x0, o, x0 + 2.4f * u, o + 4.9f * u, u * 1.1f, false)
        box(c, x0, o, x0 + 1.15f * u, o + 1.9f * u, u * .5f, mL)
        box(c, x0 + 1.25f * u, o, x0 + 2.4f * u, o + 1.9f * u, u * .5f, mR)
        box(c, x0 + 1.1f * u, o + .3f * u, x0 + 1.3f * u, o + 1f * u, u * .1f, mM)
        val cxm = x0 + 1.2f * u; val cym = o + 3.4f * u
        p.style = Paint.Style.STROKE; p.strokeWidth = u * .08f; p.color = dark
        c.drawCircle(cxm, cym, .85f * u, p)
        p.style = Paint.Style.FILL; p.color = dark
        c.drawCircle(cxm + dx * .6f * u, cym + dy * .6f * u, .16f * u, p)
        if (abs(dx) > .01f || abs(dy) > .01f) { dx *= .85f; dy *= .85f; postInvalidateOnAnimation() }
    }
}
