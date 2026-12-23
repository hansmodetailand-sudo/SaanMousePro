package com.saan.mousepro

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Jembatan antara panel/editor dan OverlayService. */
interface Host {
    fun prof(): Profile
    fun engine(): Engine
    fun ctx(): Context
    fun accent(): Int
    fun save()
    /** Perbarui bidik, kursor, FPS, papan keyboard sesuai Profile. */
    fun refreshViews()
    /** Bangun ulang panel yang sedang terbuka (mis. setelah ganti warna). */
    fun reopenPanel()
    fun toast(s: String)
    fun pickPointerImage()
    fun hideKeyboard(v: View)
    fun applyScreen()
    fun closePanel()
    /** 0 = tidak merekam, 1 = sedang merekam */
    fun recState(): Int
    fun startRecord()
    fun stopRecord()
}

/** Menu melingkar: tombol X di tengah, 9 menu mengelilinginya, dua tombol keluar di bawah. */
class RadialMenu(c: Context, private val accent: Int, private val onPick: (Int) -> Unit,
                 private val onExit: () -> Unit, private val onQuit: (Boolean) -> Unit) : View(c) {
    private val labels = listOf("KEYMAP", "SENSI", "RESOLUSI", "MOUSE", "KONFIG", "BIDIK", "OVERLAY", "TAMPILAN", "FPS", "SUARA", "REKAM")
    private val icons = intArrayOf(Icons.KEYMAP, Icons.SENSI, Icons.RES, Icons.MOUSE, Icons.CONFIG,
        Icons.AIM, Icons.OVR, Icons.THEME, Icons.FPS, Icons.SOUND, Icons.REC)
    private var prog = 0f
    private var pressed = -2
    private var armedUntil = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun open() {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420; interpolator = OvershootInterpolator(1.1f)
            addUpdateListener { prog = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun m() = min(width, height).toFloat()
    private fun cx() = width / 2f
    private fun cy() = height * .45f
    private fun big() = m() * .30f
    private fun ang(i: Int) = Math.toRadians(-90.0 + i * 360.0 / labels.size)
    private fun ix(i: Int, k: Float) = cx() + (cos(ang(i)) * big() * k).toFloat()
    private fun iy(i: Int, k: Float) = cy() + (sin(ang(i)) * big() * k).toFloat()

    private fun pill(i: Int): RectF {
        val w = m() * .5f; val h = m() * .095f; val gap = m() * .03f
        val top = height - h - m() * .035f
        val left = if (i == 0) cx() - gap / 2 - w else cx() + gap / 2
        return RectF(left, top, left + w, top + h)
    }

    private fun hit(x: Float, y: Float): Int {
        if (hypot(x - cx(), y - cy()) <= m() * .105f) return -1
        for (i in labels.indices) if (hypot(x - ix(i, 1f), y - iy(i, 1f)) <= m() * .062f * 1.25f) return i
        for (i in 0..1) if (pill(i).contains(x, y)) return 100 + i
        return -2
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = hit(e.x, e.y); invalidate()
                return pressed != -2
            }
            MotionEvent.ACTION_MOVE -> if (pressed != -2 && hit(e.x, e.y) != pressed) { pressed = -3; invalidate() }
            MotionEvent.ACTION_UP -> {
                val h = hit(e.x, e.y)
                val was = pressed
                pressed = -2; invalidate()
                if (was != -2 && was != -3 && was == h) {
                    when {
                        h == -1 -> onExit()
                        h == 100 -> onQuit(false)
                        h == 101 -> {
                            val now = SystemClock.uptimeMillis()
                            if (now < armedUntil) onQuit(true)
                            else { armedUntil = now + 3000; postInvalidateDelayed(3100) }
                        }
                        h >= 0 -> onPick(h)
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> { pressed = -2; invalidate() }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val a = (prog.coerceIn(0f, 1f) * 255).toInt()
        val k = prog.coerceAtLeast(0f)
        val ri = m() * .062f; val rc = m() * .105f

        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.5f * d; paint.color = accent.withAlpha(a / 4)
        paint.pathEffect = DashPathEffect(floatArrayOf(10f * d, 8f * d), 0f)
        c.drawCircle(cx(), cy(), big() * k, paint)
        paint.pathEffect = null

        for (i in labels.indices) {
            val x = ix(i, k); val y = iy(i, k)
            val on = pressed == i
            val rr = ri * (if (on) 1.12f else 1f) * (.55f + .45f * prog.coerceIn(0f, 1f))
            paint.style = Paint.Style.FILL; paint.color = (if (on) blend(T.SURF, accent, .35f) else T.SURF).withAlpha(a)
            c.drawCircle(x, y, rr, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f * d; paint.color = accent.withAlpha(a)
            c.drawCircle(x, y, rr, paint)
            Icons.draw(c, icons[i], x, y, rr * .62f, T.TEXT.withAlpha(a))
            paint.style = Paint.Style.FILL; paint.color = T.TEXT.withAlpha(a); paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.DEFAULT_BOLD; paint.textSize = maxOf(8.5f * d, ri * .36f); paint.letterSpacing = .06f
            c.drawText(labels[i], x, y + rr + paint.textSize * 1.2f, paint)
            paint.letterSpacing = 0f
        }

        val on = pressed == -1
        val rcc = rc * (if (on) 1.06f else 1f) * (.6f + .4f * prog.coerceIn(0f, 1f))
        paint.style = Paint.Style.FILL; paint.color = (if (on) blend(T.SURF, accent, .3f) else T.SURF).withAlpha(a)
        c.drawCircle(cx(), cy(), rcc, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f * d; paint.color = accent.withAlpha(a)
        c.drawCircle(cx(), cy(), rcc, paint)
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE.withAlpha(a); paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD; paint.textSize = rcc * 1.0f
        c.drawText("X", cx(), cy() - (paint.ascent() + paint.descent()) / 2 - rcc * .14f, paint)
        paint.color = accent.withAlpha(a)
        c.drawRoundRect(cx() - rcc * .3f, cy() + rcc * .36f, cx() + rcc * .3f, cy() + rcc * .36f + 3f * d, 2f * d, 2f * d, paint)
        paint.color = T.TEXT.withAlpha(a); paint.textSize = rcc * .2f; paint.letterSpacing = .16f
        c.drawText("Saanmp", cx(), cy() + rcc * .72f, paint)
        paint.letterSpacing = 0f

        // tombol keluar di bawah lingkaran
        val armed = SystemClock.uptimeMillis() < armedUntil
        for (i in 0..1) {
            val r = pill(i)
            val col = if (i == 0) accent else T.DANGER
            val pr = pressed == 100 + i
            paint.style = Paint.Style.FILL
            paint.color = (if (i == 1 && armed) T.DANGER else if (pr) col.withAlpha(90) else col.withAlpha(34)).withAlpha(a.coerceAtMost(if (i == 1 && armed) 255 else 120))
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f * d; paint.color = col.withAlpha(a)
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, paint)
            paint.style = Paint.Style.FILL; paint.color = (if (i == 1 && armed) Color.WHITE else T.TEXT).withAlpha(a)
            paint.typeface = Typeface.DEFAULT_BOLD; paint.letterSpacing = .06f
            paint.textSize = maxOf(9f * d, r.height() * .3f)
            val t = if (i == 0) "KELUAR APLIKASI" else if (armed) "TEKAN LAGI: MATIKAN" else "MATIKAN APLIKASI"
            c.drawText(t, r.centerX(), r.centerY() - (paint.ascent() + paint.descent()) / 2, paint)
            paint.letterSpacing = 0f
        }
    }
}

/** Panel setengah layar di kanan. */
class SidePanel(c: Context, accent: Int, title: String, onClose: () -> Unit) : LinearLayout(c) {
    val body = LinearLayout(c).apply { orientation = VERTICAL }

    init {
        orientation = VERTICAL; isClickable = true
        val r = c.dpf(22f)
        background = GradientDrawable().apply {
            setColor(0xF5101A1D.toInt()); cornerRadii = floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
            setStroke(c.dp(1), accent.withAlpha(130))
        }
        setPadding(c.dp(18), c.dp(12), c.dp(18), c.dp(8))
        val head = LinearLayout(c).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(txt(c, title, 13f, accent, true).apply { letterSpacing = .14f }, LayoutParams(0, -2, 1f))
        head.addView(TextView(c).apply {
            text = "✕"; textSize = 14f; setTextColor(T.TEXT); gravity = Gravity.CENTER
            background = oval(T.SURF2, T.LINE, c.dp(1))
            setOnClickListener { onClose() }; pressFx()
        }, LayoutParams(c.dp(32), c.dp(32)))
        addView(head, LayoutParams(-1, c.dp(40)))
        addView(View(c).apply { setBackgroundColor(T.LINE) }, LayoutParams(-1, 1))
        addView(ScrollView(c).apply {
            isVerticalScrollBarEnabled = false; addView(body)
        }, LayoutParams(-1, 0, 1f))
    }
}

class MaxHeightScroll(c: Context, private val maxH: Int) : ScrollView(c) {
    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST))
    }
}

/** Pointer mouse virtual (mode kursor). */
class CursorView(c: Context, private val p: Profile) : View(c) {
    private var nx = .5f; private var ny = .5f; private var on = false
    fun set(x: Float, y: Float, show: Boolean) { nx = x; ny = y; on = show; invalidate() }
    override fun onDraw(c: Canvas) {
        if (!on) return
        Art.pointer(c, context, p, nx * width, ny * height, 28f * resources.displayMetrics.density * p.pointerSize)
    }
}

/** Bidik virtual. */
class CrosshairView(c: Context, private val p: Profile) : View(c) {
    override fun onDraw(c: Canvas) {
        if (!p.crossOn) return
        val d = resources.displayMetrics.density
        Art.cross(c, p, width / 2f + p.crossOffX * d, height / 2f + p.crossOffY * d, p.crossSize * d)
    }
}

/** Penghitung FPS pojok kiri bawah, gaya monitor PC: asli (mengikuti Hz layar) atau gimmick yang bisa diatur. */
class FpsView(c: Context, private val p: Profile) : TextView(c), Choreographer.FrameCallback {
    private var on = false
    private var fake = false
    private var frames = 0
    private var t0 = 0L
    private var fakeVal = 0
    private var nextFake = 0L

    init {
        text = "FPS  --"; setTextColor(0xFFE2E2E2.toInt()); textSize = 9f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        letterSpacing = .12f
        background = GradientDrawable().apply { setColor(0xFF000000.toInt()); cornerRadius = c.dpf(2f) }
        setPadding(c.dp(6), c.dp(2), c.dp(7), c.dp(2))
        visibility = GONE
    }

    fun configure(enabled: Boolean, fakeMode: Boolean) {
        if (fakeMode != fake) { frames = 0; t0 = 0L; nextFake = 0L }
        fake = fakeMode
        if (enabled == on) return
        on = enabled
        if (enabled) {
            visibility = VISIBLE; frames = 0; t0 = 0L; nextFake = 0L
            Choreographer.getInstance().postFrameCallback(this)
        } else {
            visibility = GONE
            Choreographer.getInstance().removeFrameCallback(this)
        }
    }

    private fun pickFake(): Int {
        val lo = minOf(p.fpsMin, p.fpsMax - 10); val hi = maxOf(p.fpsMax, lo + 10)
        val span = hi - lo
        val r = Random.nextInt(100)
        var v: Int
        var tries = 0
        do {
            v = when {
                r < 50 -> hi - Random.nextInt(0, maxOf(1, (span * .3f).toInt()))
                r < 80 -> hi - (span * .3f).toInt() - Random.nextInt(0, maxOf(1, (span * .35f).toInt()))
                else -> lo + Random.nextInt(0, maxOf(1, (span * .3f).toInt()))
            }
            tries++
        } while (kotlin.math.abs(v - fakeVal) < minOf(5, span / 3) && tries < 8)
        return v.coerceIn(lo, hi)
    }

    override fun doFrame(ns: Long) {
        if (!on) return
        val now = ns / 1_000_000L
        if (t0 == 0L) t0 = now
        frames++
        if (fake) {
            if (now >= nextFake) {
                fakeVal = pickFake(); text = "FPS  $fakeVal"
                nextFake = now + Random.nextLong(1100, 2000)
            }
            frames = 0; t0 = now
        } else if (now - t0 >= 1000) {
            text = "FPS  " + (frames * 1000f / (now - t0)).roundToInt()
            frames = 0; t0 = now
        }
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(this); on = false
        super.onDetachedFromWindow()
    }
}
