package com.saan.mousepro

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.io.File

object T {
    val BG = 0xFF000000.toInt()
    val SURF = 0xFF000000.toInt()
    val SURF2 = 0xFF0A0A0A.toInt()
    val LINE = 0xFF333333.toInt()
    val TEXT = 0xFFE8EEF0.toInt()
    val SUB = 0xFF8A9AA0.toInt()
    val DANGER = 0xFFFF4D5E.toInt()
}

object Palette {
    val names = listOf("Hijau", "Merah", "Biru", "Kuning", "Ungu", "Oranye", "Pink", "Putih")
    val colors = intArrayOf(
        0xFF1DE9A6.toInt(), 0xFFFF3B4E.toInt(), 0xFF3EA6FF.toInt(), 0xFFFFD23F.toInt(),
        0xFFB15CFF.toInt(), 0xFFFF8A3D.toInt(), 0xFFFF5CA8.toInt(), 0xFFF2F4F5.toInt()
    )
    fun accent(p: Profile) = colors[p.accent.coerceIn(0, colors.size - 1)]

    /** Warna pointer / bidik: merah, kuning, hijau, ungu, putih (bawaan). */
    val ptrNames = listOf("Merah", "Kuning", "Hijau", "Ungu", "Putih")
    val ptr = intArrayOf(
        0xFFFF3B4E.toInt(), 0xFFFFD23F.toInt(), 0xFF2BE38A.toInt(), 0xFFB15CFF.toInt(), 0xFFFFFFFF.toInt()
    )
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + .5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun Int.withAlpha(a: Int): Int = (this and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

fun blend(a: Int, b: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    fun m(x: Int, y: Int) = (x + (y - x) * k).toInt()
    return Color.argb(
        m(Color.alpha(a), Color.alpha(b)), m(Color.red(a), Color.red(b)),
        m(Color.green(a), Color.green(b)), m(Color.blue(a), Color.blue(b))
    )
}

fun rounded(fill: Int, radius: Float, stroke: Int = 0, strokePx: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE; cornerRadius = radius; setColor(fill)
        if (strokePx > 0) setStroke(strokePx, stroke)
    }

fun oval(fill: Int, stroke: Int = 0, strokePx: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.OVAL; setColor(fill)
        if (strokePx > 0) setStroke(strokePx, stroke)
    }

/** Animasi tekan halus (tidak menghalangi klik). */
fun View.pressFx() {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(.94f).scaleY(.94f).setDuration(90).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
        }
        false
    }
}

fun txt(c: Context, s: String, sp: Float = 14f, color: Int = T.TEXT, bold: Boolean = false): TextView =
    TextView(c).apply {
        text = tr(s); textSize = sp; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

fun section(c: Context, s: String, accent: Int): TextView =
    txt(c, s, 11f, accent, true).apply {
        letterSpacing = .14f
        setPadding(0, c.dp(16), 0, c.dp(6))
    }

fun chip(c: Context, s: String, accent: Int, selected: Boolean, onClick: () -> Unit): TextView =
    TextView(c).apply {
        text = tr(s); textSize = 12f; gravity = Gravity.CENTER; isSingleLine = true
        setTextColor(if (selected) T.BG else T.TEXT)
        typeface = Typeface.DEFAULT_BOLD
        background = rounded(if (selected) accent else T.SURF2, c.dpf(10f), if (selected) accent else T.LINE, c.dp(1))
        setPadding(c.dp(6), 0, c.dp(6), 0)
        setOnClickListener { onClick() }
        pressFx()
    }

/** Baris chip berbobot sama. */
fun chipRow(c: Context, accent: Int, items: List<String>, selected: Int, onPick: (Int) -> Unit): LinearLayout {
    val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
    var cur = selected
    fun build() {
        row.removeAllViews()
        items.forEachIndexed { i, s ->
            row.addView(chip(c, s, accent, i == cur) { cur = i; onPick(i); build() },
                LinearLayout.LayoutParams(0, c.dp(36), 1f).apply { if (i > 0) leftMargin = c.dp(6) })
        }
    }
    build()
    return row
}

fun actionButton(c: Context, s: String, accent: Int, filled: Boolean = true, danger: Boolean = false,
                 onClick: () -> Unit): TextView =
    TextView(c).apply {
        val col = if (danger) T.DANGER else accent
        text = tr(s); textSize = 13f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (filled) T.BG else col)
        background = rounded(if (filled) col else col.withAlpha(28), c.dpf(12f), col, c.dp(1))
        setPadding(c.dp(12), 0, c.dp(12), 0)
        setOnClickListener { onClick() }
        pressFx()
    }

fun sliderRow(c: Context, accent: Int, name: String, lo: Float, hi: Float, v: Float,
              fmt: (Float) -> String, onChange: (Float) -> Unit, onDone: () -> Unit = {}): View {
    val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(0, c.dp(6), 0, 0) }
    val top = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
    val n = txt(c, name, 13f, T.TEXT)
    val value = txt(c, fmt(v), 13f, accent, true)
    top.addView(n, LinearLayout.LayoutParams(0, -2, 1f)); top.addView(value)
    val sb = SeekBar(c).apply {
        max = 1000
        progress = ((v - lo) / (hi - lo) * 1000).toInt().coerceIn(0, 1000)
        progressTintList = ColorStateList.valueOf(accent)
        thumbTintList = ColorStateList.valueOf(accent)
        progressBackgroundTintList = ColorStateList.valueOf(T.LINE)
        setPadding(c.dp(10), c.dp(6), c.dp(10), c.dp(6))
    }
    sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar, pr: Int, u: Boolean) {
            val x = lo + (hi - lo) * pr / 1000f
            value.text = fmt(x)
            if (u) onChange(x)
        }
        override fun onStartTrackingTouch(s: SeekBar) {}
        override fun onStopTrackingTouch(s: SeekBar) { onDone() }
    })
    box.addView(top); box.addView(sb, LinearLayout.LayoutParams(-1, -2))
    return box
}

class Toggle(c: Context, private val accent: Int, start: Boolean) : View(c) {
    var checked = start; private set
    var onChange: ((Boolean) -> Unit)? = null
    private var t = if (start) 1f else 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var anim: ValueAnimator? = null

    init { setOnClickListener { set(!checked, true) } }

    fun set(v: Boolean, user: Boolean) {
        checked = v
        anim?.cancel()
        anim = ValueAnimator.ofFloat(t, if (v) 1f else 0f).apply {
            duration = 170
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            start()
        }
        if (user) onChange?.invoke(v)
    }

    override fun onMeasure(w: Int, h: Int) { setMeasuredDimension(context.dp(48), context.dp(28)) }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        paint.color = blend(T.LINE, accent, t)
        c.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, paint)
        paint.color = if (t > .5f) T.BG else T.TEXT
        c.drawCircle(h / 2 + (w - h) * t, h / 2, h / 2 - context.dp(4), paint)
    }
}

fun toggleRow(c: Context, accent: Int, name: String, sub: String?, v: Boolean, onChange: (Boolean) -> Unit): View {
    val row = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(0, c.dp(8), 0, c.dp(8))
    }
    val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    col.addView(txt(c, name, 14f, T.TEXT))
    if (sub != null) col.addView(txt(c, sub, 11f, T.SUB))
    row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
    row.addView(Toggle(c, accent, v).also { it.onChange = onChange })
    return row
}

fun numField(c: Context, hint: String, value: String): EditText = EditText(c).apply {
    setText(value); this.hint = hint
    inputType = InputType.TYPE_CLASS_NUMBER
    setTextColor(T.TEXT); setHintTextColor(T.SUB); textSize = 15f
    isSingleLine = true
    imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_DONE
    background = rounded(T.SURF2, c.dpf(10f), T.LINE, c.dp(1))
    setPadding(c.dp(12), c.dp(8), c.dp(12), c.dp(8))
}

fun textField(c: Context, hint: String, value: String): EditText = EditText(c).apply {
    setText(value); this.hint = hint
    inputType = InputType.TYPE_CLASS_TEXT
    setTextColor(T.TEXT); setHintTextColor(T.SUB); textSize = 14f
    isSingleLine = true
    imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_DONE
    background = rounded(T.SURF2, c.dpf(10f), T.LINE, c.dp(1))
    setPadding(c.dp(12), c.dp(8), c.dp(12), c.dp(8))
}

/** Gambar pointer: bawaan (assets) dan PNG buatan pengguna, di-cache. */
object Assets {
    private var bmp: Bitmap? = null
    private var ver = -1
    private val built = arrayOfNulls<Bitmap>(3)
    private val files = arrayOf("ptr_black.png", "ptr_purple.png", "ptr_red.png")
    /** tinggi panah (px) pada tiap gambar bawaan 32x32 */
    val arrowH = floatArrayOf(21f, 27f, 21f)

    fun builtin(c: Context, i: Int): Bitmap? {
        if (i !in 0..2) return null
        built[i]?.let { return it }
        val app = c.applicationContext
        built[i] = try {
            val id = app.resources.getIdentifier(files[i].removeSuffix(".png"), "drawable", app.packageName)
            if (id != 0) BitmapFactory.decodeResource(app.resources, id, BitmapFactory.Options().apply { inScaled = false })
            else app.assets.open(files[i]).use { BitmapFactory.decodeStream(it) }
        } catch (e: Throwable) { null }
        return built[i]
    }

    fun pointer(c: Context, p: Profile): Bitmap? {
        if (ver == p.pointerVer && bmp != null) return bmp
        ver = p.pointerVer
        val f = File(c.filesDir, "pointer.png")
        bmp = if (f.exists()) try { BitmapFactory.decodeFile(f.absolutePath) } catch (e: Throwable) { null } else null
        return bmp
    }
}

/** Menggambar bentuk pointer & bidik. */
object Art {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    private val path = Path()

    /** Gambar pointer style tertentu. 0-2 gambar bawaan, 3 panah warna, 4 bulat, 5 titik, 6 silang, 7 gambar sendiri. */
    fun pointerStyle(c: Canvas, ctx: Context, p: Profile, style: Int, x: Float, y: Float, size: Float) {
        val col = Palette.ptr[p.pointerColor.coerceIn(0, 4)]
        val sw = size * .09f
        paint.pathEffect = null
        when (style) {
            0, 1, 2 -> {
                val b = Assets.builtin(ctx, style)
                if (b != null) {
                    val k = size * 1.05f / Assets.arrowH[style]
                    c.drawBitmap(b, null, RectF(x, y, x + b.width * k, y + b.height * k), paint)
                } else drawVectorArrow(c, x, y, size, col, sw)
            }
            3 -> drawVectorArrow(c, x, y, size, col, sw)
            4 -> {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = sw; paint.color = col
                c.drawCircle(x, y, size * .5f, paint)
                paint.style = Paint.Style.FILL; c.drawCircle(x, y, sw * .8f, paint)
            }
            5 -> {
                paint.style = Paint.Style.FILL; paint.color = col; c.drawCircle(x, y, size * .22f, paint)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = sw * .5f; paint.color = 0xFF000000.toInt()
                c.drawCircle(x, y, size * .22f, paint)
            }
            6 -> {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = sw; paint.color = col
                paint.strokeCap = Paint.Cap.ROUND
                c.drawLine(x - size * .5f, y, x + size * .5f, y, paint)
                c.drawLine(x, y - size * .5f, x, y + size * .5f, paint)
                paint.strokeCap = Paint.Cap.BUTT
            }
            else -> {
                val b = Assets.pointer(ctx, p)
                if (b != null) {
                    val k = size * 1.4f / maxOf(b.width, b.height)
                    c.drawBitmap(b, null, RectF(x, y, x + b.width * k, y + b.height * k), paint)
                } else drawVectorArrow(c, x, y, size, col, sw)
            }
        }
    }

    private fun drawVectorArrow(c: Canvas, x: Float, y: Float, size: Float, col: Int, sw: Float) {
        path.reset()
        path.moveTo(x, y); path.lineTo(x, y + size); path.lineTo(x + size * .27f, y + size * .76f)
        path.lineTo(x + size * .47f, y + size * 1.18f); path.lineTo(x + size * .62f, y + size * 1.11f)
        path.lineTo(x + size * .42f, y + size * .69f); path.lineTo(x + size * .78f, y + size * .69f)
        path.close()
        paint.style = Paint.Style.FILL; paint.color = col; c.drawPath(path, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = sw * .6f; paint.color = 0xFF000000.toInt()
        c.drawPath(path, paint)
    }

    fun pointer(c: Canvas, ctx: Context, p: Profile, x: Float, y: Float, size: Float) =
        pointerStyle(c, ctx, p, p.ptrStyle, x, y, size)

    /** Bidik virtual. style: 0 lingkaran, 1 titik. */
    fun cross(c: Canvas, p: Profile, x: Float, y: Float, sizePx: Float) {
        val col = Palette.ptr[p.crossColor.coerceIn(0, 4)]
        if (p.crossStyle == 0) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = maxOf(2f, sizePx * .07f)
            paint.color = 0xAA000000.toInt(); c.drawCircle(x, y, sizePx / 2, paint.apply { strokeWidth += 2f })
            paint.strokeWidth = maxOf(2f, sizePx * .07f); paint.color = col
            c.drawCircle(x, y, sizePx / 2, paint)
        } else {
            val r = maxOf(2.5f, sizePx * .12f)
            paint.style = Paint.Style.FILL; paint.color = 0xAA000000.toInt(); c.drawCircle(x, y, r + 1.5f, paint)
            paint.color = col; c.drawCircle(x, y, r, paint)
        }
    }
}

/** Ikon garis sederhana (digambar manual, ikut warna aksen). */
object Icons {
    const val KEYMAP = 0; const val RES = 1; const val MOUSE = 2; const val CONFIG = 3
    const val AIM = 4; const val THEME = 5; const val FPS = 6; const val SENSI = 7; const val OVR = 8
    const val GAME = 10; const val USER = 11; const val GEAR = 12; const val SOUND = 13; const val REC = 14

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(c: Canvas, id: Int, cx: Float, cy: Float, r: Float, color: Int) {
        p.style = Paint.Style.STROKE; p.strokeWidth = maxOf(1.5f, r * .11f); p.color = color
        p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        when (id) {
            KEYMAP -> {
                c.drawRoundRect(cx - .55f * r, cy - .34f * r, cx + .55f * r, cy + .34f * r, .1f * r, .1f * r, p)
                p.style = Paint.Style.FILL
                for (i in -2..2) c.drawCircle(cx + i * .2f * r, cy - .14f * r, r * .05f, p)
                for (i in -1..1) c.drawCircle(cx + i * .24f * r, cy + .04f * r, r * .05f, p)
                p.style = Paint.Style.STROKE
                c.drawLine(cx - .28f * r, cy + .21f * r, cx + .28f * r, cy + .21f * r, p)
            }
            RES -> {
                c.drawRoundRect(cx - .5f * r, cy - .4f * r, cx + .5f * r, cy + .2f * r, .08f * r, .08f * r, p)
                c.drawLine(cx, cy + .2f * r, cx, cy + .42f * r, p)
                c.drawLine(cx - .25f * r, cy + .42f * r, cx + .25f * r, cy + .42f * r, p)
            }
            MOUSE -> {
                c.drawRoundRect(cx - .3f * r, cy - .5f * r, cx + .3f * r, cy + .5f * r, .3f * r, .3f * r, p)
                c.drawLine(cx, cy - .5f * r, cx, cy - .1f * r, p)
                c.drawLine(cx - .3f * r, cy - .1f * r, cx + .3f * r, cy - .1f * r, p)
            }
            CONFIG -> {
                val ys = floatArrayOf(-.3f, 0f, .3f); val ks = floatArrayOf(-.15f, .2f, -.25f)
                for (i in 0..2) {
                    p.style = Paint.Style.STROKE
                    c.drawLine(cx - .45f * r, cy + ys[i] * r, cx + .45f * r, cy + ys[i] * r, p)
                    p.style = Paint.Style.FILL
                    c.drawCircle(cx + ks[i] * r, cy + ys[i] * r, r * .1f, p)
                }
            }
            AIM -> {
                c.drawCircle(cx, cy, .33f * r, p)
                c.drawLine(cx, cy - .33f * r, cx, cy - .58f * r, p); c.drawLine(cx, cy + .33f * r, cx, cy + .58f * r, p)
                c.drawLine(cx - .33f * r, cy, cx - .58f * r, cy, p); c.drawLine(cx + .33f * r, cy, cx + .58f * r, cy, p)
                p.style = Paint.Style.FILL; c.drawCircle(cx, cy, r * .06f, p)
            }
            THEME -> {
                c.drawCircle(cx, cy, .46f * r, p)
                p.style = Paint.Style.FILL
                c.drawCircle(cx - .18f * r, cy - .1f * r, r * .07f, p)
                c.drawCircle(cx + .02f * r, cy - .24f * r, r * .07f, p)
                c.drawCircle(cx + .24f * r, cy - .02f * r, r * .07f, p)
                c.drawCircle(cx + .02f * r, cy + .22f * r, r * .09f, p)
            }
            FPS -> {
                c.drawArc(RectF(cx - .5f * r, cy - .45f * r, cx + .5f * r, cy + .55f * r), 180f, 180f, false, p)
                c.drawLine(cx - .5f * r, cy + .05f * r, cx + .5f * r, cy + .05f * r, p)
                c.drawLine(cx, cy + .05f * r, cx + .26f * r, cy - .25f * r, p)
                p.style = Paint.Style.FILL; c.drawCircle(cx, cy + .05f * r, r * .07f, p)
            }
            SENSI -> {
                p.style = Paint.Style.STROKE
                val path = Path()
                path.moveTo(cx - .55f * r, cy); path.quadTo(cx, cy - .6f * r, cx + .55f * r, cy)
                path.quadTo(cx, cy + .6f * r, cx - .55f * r, cy)
                c.drawPath(path, p)
                p.style = Paint.Style.FILL; c.drawCircle(cx, cy, r * .16f, p)
            }
            OVR -> {
                c.drawRoundRect(cx - .5f * r, cy - .1f * r, cx + .3f * r, cy + .45f * r, .08f * r, .08f * r, p)
                c.drawRoundRect(cx - .3f * r, cy - .45f * r, cx + .5f * r, cy + .1f * r, .08f * r, .08f * r, p)
            }
            GAME -> {
                c.drawRoundRect(cx - .6f * r, cy - .32f * r, cx + .6f * r, cy + .32f * r, .3f * r, .3f * r, p)
                c.drawLine(cx - .32f * r, cy - .12f * r, cx - .32f * r, cy + .12f * r, p)
                c.drawLine(cx - .44f * r, cy, cx - .2f * r, cy, p)
                p.style = Paint.Style.FILL
                c.drawCircle(cx + .22f * r, cy - .05f * r, r * .07f, p)
                c.drawCircle(cx + .38f * r, cy + .08f * r, r * .07f, p)
            }
            SOUND -> {
                val pa = Path()
                pa.moveTo(cx - .5f * r, cy - .18f * r); pa.lineTo(cx - .25f * r, cy - .18f * r); pa.lineTo(cx + .05f * r, cy - .45f * r)
                pa.lineTo(cx + .05f * r, cy + .45f * r); pa.lineTo(cx - .25f * r, cy + .18f * r); pa.lineTo(cx - .5f * r, cy + .18f * r); pa.close()
                c.drawPath(pa, p)
                c.drawArc(RectF(cx - .1f * r, cy - .3f * r, cx + .35f * r, cy + .3f * r), -50f, 100f, false, p)
                c.drawArc(RectF(cx - .1f * r, cy - .52f * r, cx + .58f * r, cy + .52f * r), -50f, 100f, false, p)
            }
            REC -> {
                c.drawCircle(cx, cy, .55f * r, p)
                p.style = Paint.Style.FILL; c.drawCircle(cx, cy, .28f * r, p)
            }
            USER -> {
                c.drawCircle(cx, cy - .22f * r, .22f * r, p)
                c.drawArc(RectF(cx - .45f * r, cy + .08f * r, cx + .45f * r, cy + .95f * r), 180f, 180f, false, p)
            }
            GEAR -> {
                c.drawCircle(cx, cy, .22f * r, p)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val ca = Math.cos(a).toFloat(); val sa = Math.sin(a).toFloat()
                    c.drawLine(cx + ca * .36f * r, cy + sa * .36f * r, cx + ca * .54f * r, cy + sa * .54f * r, p)
                }
                c.drawCircle(cx, cy, .36f * r, p)
            }
        }
    }
}

class IconView(c: Context, private val id: Int, var color: Int, private val sizeDp: Int = 24) : View(c) {
    override fun onMeasure(w: Int, h: Int) { setMeasuredDimension(context.dp(sizeDp), context.dp(sizeDp)) }
    override fun onDraw(c: Canvas) { Icons.draw(c, id, width / 2f, height / 2f, width / 2f, color) }
}

/** Pratinjau pointer / bidik di dalam panel. */
class PreviewView(c: Context, private val p: Profile, private val cross: Boolean) : View(c) {
    init { background = rounded(0xFF000000.toInt(), c.dpf(12f), T.LINE, c.dp(1)) }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val d = context.resources.displayMetrics.density
        if (cross) {
            val x = (width / 2f + p.crossOffX * d).coerceIn(0f, width.toFloat())
            val y = (height / 2f + p.crossOffY * d).coerceIn(0f, height.toFloat())
            Art.cross(c, p, x, y, p.crossSize * d)
        } else {
            val s = 28f * d * p.pointerSize
            Art.pointer(c, context, p, width / 2f - s * .3f, height / 2f - s * .5f, s)
        }
    }
}

/** Satu kotak pilihan bentuk pointer. */
class PointerCell(c: Context, private val p: Profile, private val style: Int, private val sel: Boolean,
                  private val accent: Int, onPick: () -> Unit) : View(c) {
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    init {
        background = rounded(if (sel) accent.withAlpha(40) else 0xFF0A1012.toInt(), c.dpf(10f),
            if (sel) accent else T.LINE, c.dp(if (sel) 2 else 1))
        setOnClickListener { onPick() }; pressFx()
    }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val d = resources.displayMetrics.density
        if (style == 7 && Assets.pointer(context, p) == null) {
            tp.color = T.SUB; tp.textSize = 11f * d
            c.drawText("+ PNG", width / 2f, height / 2f + 4f * d, tp); return
        }
        val s = 20f * d
        Art.pointerStyle(c, context, p, style, width / 2f - s * .3f, height / 2f - s * .5f, s)
    }
}
