package com.saan.mousepro

import android.content.Context
import android.graphics.*
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.google.gson.Gson
import kotlin.math.hypot

/** Editor keymapping: palet komponen, seret untuk memindah, ketuk untuk mengatur. */
class EditorLayer(ctx: Context, private val h: Host, private val onDone: () -> Unit) : FrameLayout(ctx) {
    private val p = h.prof()
    private val a: Int get() = h.accent()
    private val d = ctx.resources.displayMetrics.density
    private val gson = Gson()

    private var sel: Any? = null            // KeyMap, "WASD" atau "CAM"
    private var deleteMode = false
    private var listening = false
    private var paletteOn = true
    private var rec: KeyMap? = null
    private var lastTap = 0L
    private val history = ArrayList<String>()

    private val canvas = EditorCanvas(ctx)
    private val bar = LinearLayout(ctx)
    private val hint: TextView
    private val palette = LinearLayout(ctx)
    private val popupScroll: MaxHeightScroll
    private val popup = LinearLayout(ctx)
    private lateinit var btnDel: TextView
    private lateinit var btnAdd: TextView

    init {
        addView(canvas, LayoutParams(-1, -1))

        // ---- bar atas
        bar.orientation = LinearLayout.HORIZONTAL; bar.gravity = Gravity.CENTER_VERTICAL
        bar.background = rounded(0xF2101A1D.toInt(), dpf(26f), a.withAlpha(120), dp(1))
        bar.setPadding(dp(8), dp(6), dp(8), dp(6))
        fun barBtn(g: String, click: () -> Unit): TextView = TextView(context).apply {
            text = g; textSize = 20f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
            setTextColor(T.TEXT); background = oval(T.SURF2, a, dp(1))
            setOnClickListener { click() }; pressFx()
        }
        bar.addView(barBtn("↶") { undo() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        btnAdd = barBtn("＋") { togglePalette() }
        bar.addView(btnAdd, LinearLayout.LayoutParams(dp(44), dp(44)).apply { leftMargin = dp(8) })
        btnDel = barBtn("✕") { toggleDelete() }
        bar.addView(btnDel, LinearLayout.LayoutParams(dp(44), dp(44)).apply { leftMargin = dp(8) })
        bar.addView(barBtn("✓") { ok() }.apply {
            setTextColor(T.BG); background = oval(a)
        }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { leftMargin = dp(8) })
        addView(bar, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(10) })

        hint = txt(context, "", 12f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            background = rounded(0xCC000000.toInt(), dpf(12f))
            setPadding(dp(12), dp(5), dp(12), dp(5))
        }
        addView(hint, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(66) })

        // ---- palet komponen
        palette.orientation = LinearLayout.VERTICAL
        palette.background = rounded(0xF2101A1D.toInt(), dpf(18f), a.withAlpha(120), dp(1))
        palette.setPadding(dp(12), dp(10), dp(12), dp(12))
        palette.addView(txt(context, "KOMPONEN", 11f, a, true).apply { letterSpacing = .14f; setPadding(0, 0, 0, dp(6)) })
        val comps = listOf(
            Triple("●", "Klik", "TAP"), Triple("◉", "Tahan", "HOLD"), Triple("↻", "Repetitif", "REPEAT"),
            Triple("2×", "Double klik", "DOUBLE"), Triple("⏺", "Makro", "MACRO")
        )
        for ((g, n, t) in comps) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = rounded(T.SURF2, dpf(12f), T.LINE, dp(1))
                setPadding(dp(10), 0, dp(12), 0)
                setOnClickListener { addNode(t) }; pressFx()
            }
            row.addView(txt(context, g, 16f, a, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(30), -1))
            row.addView(txt(context, n, 13f, T.TEXT, true))
            palette.addView(row, LinearLayout.LayoutParams(dp(150), dp(40)).apply { topMargin = dp(6) })
        }
        addView(palette, LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = dp(12); topMargin = dp(40) })

        // ---- popup pengaturan tombol
        popup.orientation = LinearLayout.VERTICAL
        popup.background = rounded(0xF5101A1D.toInt(), dpf(18f), a.withAlpha(150), dp(1))
        popup.setPadding(dp(14), dp(10), dp(14), dp(12))
        val maxH = (ctx.resources.displayMetrics.heightPixels * .84f).toInt()
        popupScroll = MaxHeightScroll(ctx, maxH).apply {
            isVerticalScrollBarEnabled = false; visibility = GONE; addView(popup)
        }
        addView(popupScroll, LayoutParams(dp(290), -2, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(12); topMargin = dp(36)
        })
        updateHint(); updateBar()
    }

    private fun dp(v: Int) = context.dp(v)
    private fun dpf(v: Float) = context.dpf(v)

    // ------------------------------------------------------------------ aksi bar
    private fun togglePalette() {
        if (rec != null) return
        if (sel != null) { closePopup(); paletteOn = true } else paletteOn = !paletteOn
        applyPalette(); updateBar()
    }

    private fun applyPalette() {
        palette.visibility = if (paletteOn && sel == null && rec == null) VISIBLE else GONE
    }

    private fun toggleDelete() {
        if (rec != null) return
        deleteMode = !deleteMode
        if (deleteMode) closePopup()
        updateBar(); updateHint(); canvas.invalidate()
    }

    private fun updateBar() {
        btnDel.background = oval(if (deleteMode) T.DANGER else T.SURF2, if (deleteMode) T.DANGER else a, dp(1))
        btnDel.setTextColor(if (deleteMode) Color.WHITE else T.TEXT)
        btnAdd.background = oval(if (paletteOn && rec == null) a.withAlpha(60) else T.SURF2, a, dp(1))
    }

    private fun ok() {
        if (rec != null) {
            rec = null; lastTap = 0L; h.save(); showPopup(); updateHint(); canvas.invalidate(); return
        }
        closePopup()
        p.saveActive(); h.save()
        onDone()
    }

    // ------------------------------------------------------------------ undo
    private fun checkpoint() {
        history.add(gson.toJson(p.snapshot("")))
        if (history.size > 40) history.removeAt(0)
    }

    private fun undo() {
        if (history.isEmpty()) { h.toast("Tidak ada yang bisa dibatalkan"); return }
        val c = gson.fromJson(history.removeAt(history.size - 1), Config::class.java)
        p.applyConfig(c)
        sel = null; listening = false; rec = null
        showPopup(); updateHint(); canvas.invalidate(); h.save()
    }

    // ------------------------------------------------------------------ node
    private fun addNode(type: String) {
        checkpoint()
        val n = p.keys.size
        val k = KeyMap(-1, type, .5f + ((n % 5) - 2) * .03f, .5f + ((n % 3) - 1) * .04f)
        p.keys.add(k)
        deleteMode = false
        sel = k; listening = true
        showPopup(); updateBar(); updateHint(); canvas.invalidate()
    }

    private fun allNodes(): List<Any> = listOf<Any>("WASD", "CAM") + p.keys

    private fun pos(o: Any): PointF = when (o) {
        is KeyMap -> PointF(o.x, o.y)
        "WASD" -> PointF(p.analogX, p.analogY)
        else -> PointF(p.camX, p.camY)
    }

    private fun setPos(o: Any, x: Float, y: Float) {
        when (o) {
            is KeyMap -> { o.x = x; o.y = y }
            "WASD" -> { p.analogX = x; p.analogY = y }
            else -> { p.camX = x; p.camY = y }
        }
    }

    private fun sizeOf(o: Any) = 1f

    private fun closePopup() {
        val s = sel
        if (s is KeyMap && s.key == -1) p.keys.remove(s)
        sel = null; listening = false; lt = 0
        showPopup(); updateHint(); canvas.invalidate()
    }

    private fun select(o: Any?) {
        val old = sel
        if (old is KeyMap && old.key == -1 && old !== o) p.keys.remove(old)
        sel = o; listening = false; lt = 0
        showPopup(); updateHint(); canvas.invalidate()
    }

    fun onKey(k: Int) {
        val s = sel
        if (listening && lt != 0) {
            if (lt == 3) p.kSensi = k
            else if (k >= 1000) { h.toast("Tombol ini hanya bisa keyboard"); return }
            else when (lt) { 1 -> p.kCursor = k; 2 -> p.kMenu = k; else -> p.kRefresh = k }
            listening = false; lt = 0
            h.save(); showPopup(); updateHint()
        } else if (listening && s is KeyMap) {
            checkpoint(); s.key = k; listening = false
            h.save(); showPopup(); updateHint(); canvas.invalidate()
        }
    }

    private var swallowUp = false
    fun isListening() = listening
    /** 0 = tombol keymap yang dipilih, 1 = tombol mode kursor, 2 = tombol menu Saan, 3 = tombol sensi cepat/lambat */
    private var lt = 0
    private fun listeningAny() = listening && (lt != 0 || sel is KeyMap)

    /** Saat menunggu tombol: klik mouse (kiri/kanan/tengah) ikut dipakai sebagai tombol. */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val mouse = (e.source and android.view.InputDevice.SOURCE_MOUSE) == android.view.InputDevice.SOURCE_MOUSE
        if (mouse) {
            if (swallowUp) {
                if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) swallowUp = false
                return true
            }
            if (listeningAny() && e.actionMasked == MotionEvent.ACTION_DOWN) {
                val b = e.buttonState
                val code = when {
                    b and MotionEvent.BUTTON_SECONDARY != 0 -> M_RIGHT
                    b and MotionEvent.BUTTON_TERTIARY != 0 -> M_MID
                    else -> M_LEFT
                }
                swallowUp = true
                onKey(code)
                return true
            }
        }
        return super.dispatchTouchEvent(e)
    }

    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        if (listeningAny() && e.actionMasked == MotionEvent.ACTION_SCROLL) {
            onKey(if (e.getAxisValue(MotionEvent.AXIS_VSCROLL) > 0) M_WUP else M_WDN)
            return true
        }
        return super.dispatchGenericMotionEvent(e)
    }

    // ------------------------------------------------------------------ popup
    private fun slider(name: String, lo: Float, hi: Float, v: Float, fmt: (Float) -> String, set: (Float) -> Unit): View {
        var cp = false
        return sliderRow(context, a, name, lo, hi, v, fmt, {
            if (!cp) { checkpoint(); cp = true }
            set(it); canvas.invalidate()
        }, { cp = false; h.save() })
    }

    private fun showPopup() {
        popup.removeAllViews()
        val s = sel
        if (s == null || rec != null) {
            popupScroll.visibility = GONE
            applyPalette(); updateBar(); return
        }
        palette.visibility = GONE
        val node = pos(s)
        (popupScroll.layoutParams as LayoutParams).gravity =
            (if (node.x > .45f) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
        (popupScroll.layoutParams as LayoutParams).let { it.leftMargin = dp(12); it.rightMargin = dp(12) }
        popupScroll.requestLayout()

        val title = when (s) { is KeyMap -> "TOMBOL  ${label(s.key)}"; "WASD" -> "JOYSTICK WASD"; else -> "KAMERA / LIHAT" }
        val head = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(txt(context, title, 13f, a, true).apply { letterSpacing = .1f }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(TextView(context).apply {
            text = "✕"; textSize = 13f; gravity = Gravity.CENTER; setTextColor(T.TEXT)
            background = oval(T.SURF2, T.LINE, dp(1)); setOnClickListener { closePopup() }; pressFx()
        }, LinearLayout.LayoutParams(dp(28), dp(28)))
        popup.addView(head)

        when (s) {
            is KeyMap -> keyPopup(s)
            "WASD" -> popup.addView(slider("Radius joystick", .04f, .2f, p.analogR, { "%.2f".format(it) }) { p.analogR = it })
            else -> {
                popup.addView(section(context, "REFRESH MOUSE", a))
                if (listening && lt == 4) popup.addView(txt(context, "Tekan tombol sekarang…", 12f, Color.WHITE, true).apply {
                    background = rounded(a.withAlpha(60), dpf(10f), a, dp(1)); setPadding(dp(10), dp(8), dp(10), dp(8))
                }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
                keyBtn("Tombol refresh mouse", p.kRefresh, 4)
                popup.addView(txt(context, "Tekan tombol ini di game: mouse dimunculkan lalu langsung dikembalikan seperti semula.", 11f, T.SUB)
                    .apply { setPadding(0, dp(4), 0, dp(4)) })
                popup.addView(section(context, "SENSITIVITAS", a))
                popup.addView(slider("Sensi X", .2f, 3f, p.sensX, { "%.2f".format(it) }) { p.sensX = it })
                popup.addView(slider("Sensi Y", .2f, 3f, p.sensY, { "%.2f".format(it) }) { p.sensY = it })
                popup.addView(slider("Akselerasi", 0f, 10f, p.accel, { "%.1f".format(it) }) { p.accel = it })
                popup.addView(slider("Jangkauan kamera", .05f, .3f, p.camRange, { "%.2f".format(it) }) { p.camRange = it })
                popup.addView(section(context, "TOMBOL PINTAS", a))
                if (listening && lt != 0) popup.addView(txt(context, "Tekan tombol sekarang…", 12f, Color.WHITE, true).apply {
                    background = rounded(a.withAlpha(60), dpf(10f), a, dp(1)); setPadding(dp(10), dp(8), dp(10), dp(8))
                }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
                keyBtn("Mode kursor", p.kCursor, 1)
                keyBtn("Buka/tutup menu Saan", p.kMenu, 2)
                keyBtn("Sensi cepat/lambat (tahan)", p.kSensi, 3)
                popup.addView(slider("Pengali sensi saat ditahan", .1f, 3f, p.sensAlt, { "%.2f×".format(it) }) { p.sensAlt = it })
            }
        }
        popupScroll.visibility = VISIBLE
        popupScroll.alpha = 0f; popupScroll.scaleX = .94f; popupScroll.scaleY = .94f
        popupScroll.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start()
    }

    private fun keyBtn(name: String, v: Int, target: Int) {
        val on = listening && lt == target
        popup.addView(actionButton(context, if (on) "Menunggu tombol…" else "$name  [${if (v < 0) "-" else label(v)}]", a, !on) {
            listening = true; lt = target; showPopup(); updateHint()
        }, LinearLayout.LayoutParams(-1, dp(38)).apply { topMargin = dp(6) })
    }

    private fun keyPopup(k: KeyMap) {
        val c = context
        if (listening) {
            popup.addView(txt(c, "Tekan tombol keyboard sekarang…\n(atau klik / putar roda mouse)", 12f, Color.WHITE, true).apply {
                background = rounded(a.withAlpha(60), dpf(10f), a, dp(1))
                setPadding(dp(10), dp(8), dp(10), dp(8))
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }
        popup.addView(section(c, "TOMBOL", a))
        popup.addView(actionButton(c, if (listening) "Menunggu tombol…" else "Ubah tombol keyboard  [${label(k.key)}]", a, !listening) {
            listening = true; showPopup(); updateHint()
        }, LinearLayout.LayoutParams(-1, dp(40)))
        if (k.type == "MACRO") {
            popup.addView(section(c, "MAKRO", a))
            val tot = k.macro.sumOf { it.delay + it.hold }
            popup.addView(txt(c, "${k.macro.size} langkah • total $tot ms", 12f, T.SUB))
            k.macro.forEachIndexed { i, st ->
                popup.addView(slider("Langkah ${i + 1} (ms)", 40f, 3000f, (st.delay + st.hold).toFloat(),
                    { "${it.toInt()} ms" }) { v ->
                    val cur = k.macro[i]; val total = v.toLong()
                    val hold = minOf(cur.hold, total)
                    k.macro[i] = cur.copy(hold = hold, delay = total - hold)
                })
            }
            popup.addView(actionButton(c, "Rekam langkah baru", a, true) {
                checkpoint(); k.macro.clear(); rec = k; lastTap = 0L
                showPopup(); updateHint(); canvas.invalidate()
            }, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(6) })
        } else {
            popup.addView(section(c, "JENIS", a))
            val types = listOf("TAP" to "Klik", "HOLD" to "Tahan", "REPEAT" to "Repetitif", "DOUBLE" to "Double klik")
            for (r in 0 until 2) {
                val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
                for (j in 0 until 2) {
                    val (code, name) = types[r * 2 + j]
                    row.addView(chip(c, name, a, k.type == code) {
                        checkpoint(); k.type = code; h.save(); showPopup(); canvas.invalidate()
                    }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { if (j > 0) leftMargin = dp(6) })
                }
                popup.addView(row, LinearLayout.LayoutParams(-1, -2).apply { if (r > 0) topMargin = dp(6) })
            }
            if (k.type == "REPEAT") {
                popup.addView(slider("Jeda ulang", 30f, 400f, k.interval.toFloat(), { "${it.toInt()} ms" }) { k.interval = it.toLong() })
            }
        }
        popup.addView(actionButton(c, "Hapus tombol ini", a, false, danger = true) {
            checkpoint(); p.keys.remove(k); sel = null; listening = false
            h.save(); showPopup(); updateHint(); canvas.invalidate()
        }, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(12) })
    }

    private fun updateHint() {
        val r = rec
        val t = when {
            r != null -> "Rekam makro: ketuk layar berurutan (${r.macro.size} langkah), lalu tekan ✓"
            listening -> "Tekan tombol keyboard, klik mouse, atau putar roda…"
            deleteMode -> "Mode hapus: ketuk tombol yang ingin dihapus. Tekan ✕ lagi untuk keluar"
            else -> "Seret = pindah  •  Ketuk = atur  •  ＋ = tambah  •  ✕ = hapus  •  ✓ = selesai"
        }
        hint.text = t
        hint.setTextColor(if (deleteMode) T.DANGER else Color.WHITE)
    }

    // ------------------------------------------------------------------ kanvas
    private inner class EditorCanvas(c: Context) : View(c) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var drag: Any? = null
        private var sx = 0f; private var sy = 0f; private var moved = false

        private fun hit(x: Float, y: Float): Any? {
            var best: Any? = null; var bd = Float.MAX_VALUE
            for (o in allNodes()) {
                val q = pos(o)
                val dist = hypot(q.x * width - x, q.y * height - y)
                if (dist < maxOf(28f, 24f * sizeOf(o)) * d && dist < bd) { bd = dist; best = o }
            }
            return best
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val x = e.x; val y = e.y
            val r = rec
            if (r != null) {
                if (e.actionMasked == MotionEvent.ACTION_UP) {
                    val n = System.currentTimeMillis()
                    r.macro.add(Step(x / width, y / height, 40, if (lastTap == 0L) 0 else n - lastTap))
                    lastTap = n; updateHint(); invalidate()
                }
                return true
            }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = x; sy = y; moved = false; drag = hit(x, y) }
                MotionEvent.ACTION_MOVE -> {
                    val dr = drag
                    if (dr != null && !deleteMode) {
                        if (!moved && hypot(x - sx, y - sy) > 10 * d) { moved = true; checkpoint() }
                        if (moved) { setPos(dr, (x / width).coerceIn(0f, 1f), (y / height).coerceIn(0f, 1f)); invalidate() }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val dr = drag
                    if (dr != null) {
                        if (moved) { h.save(); if (sel === dr) showPopup() }
                        else tapNode(dr)
                    } else if (sel != null) select(null)
                    drag = null
                }
                MotionEvent.ACTION_CANCEL -> drag = null
            }
            return true
        }

        private fun tapNode(o: Any) {
            if (deleteMode) {
                if (o is KeyMap) {
                    checkpoint(); p.keys.remove(o); if (sel === o) sel = null
                    h.save(); showPopup(); invalidate()
                } else h.toast("WASD dan kamera tidak bisa dihapus")
            } else select(o)
        }

        override fun onDraw(c: Canvas) {
            c.drawColor(0x66000000)
            paint.textAlign = Paint.Align.CENTER

            // area kamera & joystick
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * d; paint.color = a.withAlpha(150)
            paint.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
            c.drawRect((p.camX - p.camRange) * width, (p.camY - p.camRange * width / height) * height,
                (p.camX + p.camRange) * width, (p.camY + p.camRange * width / height) * height, paint)
            c.drawCircle(p.analogX * width, p.analogY * height, p.analogR * width, paint)
            paint.pathEffect = null

            for (o in allNodes()) {
                val q = pos(o); val cx = q.x * width; val cy = q.y * height
                val r = 24 * d * sizeOf(o)
                val isSel = sel === o
                if (isSel) {
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = 3 * d; paint.color = a.withAlpha(110)
                    c.drawCircle(cx, cy, r + 7 * d, paint)
                }
                paint.style = Paint.Style.FILL; paint.color = 0xEE172125.toInt()
                c.drawCircle(cx, cy, r, paint)
                val km = o as? KeyMap
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = if (km?.type == "HOLD") 5 * d else 2.5f * d
                paint.color = if (deleteMode && km != null) T.DANGER else a
                c.drawCircle(cx, cy, r, paint)
                paint.style = Paint.Style.FILL; paint.color = Color.WHITE; paint.typeface = Typeface.DEFAULT_BOLD
                val name = when { o == "WASD" -> "WASD"; o == "CAM" -> "CAM"; else -> label(km!!.key) }
                paint.textSize = (if (name.length > 3) 10f else 13f) * d * maxOf(.8f, sizeOf(o))
                c.drawText(name, cx, cy - (paint.ascent() + paint.descent()) / 2, paint)
                val badge = when (km?.type) { "REPEAT" -> "↻"; "DOUBLE" -> "2×"; "MACRO" -> "M"; else -> null }
                if (badge != null) {
                    paint.color = a; c.drawCircle(cx + r * .75f, cy - r * .75f, 9 * d, paint)
                    paint.color = T.BG; paint.textSize = 10 * d
                    c.drawText(badge, cx + r * .75f, cy - r * .75f - (paint.ascent() + paint.descent()) / 2, paint)
                }
                if (km?.type == "MACRO" && (isSel || rec === km)) drawSteps(c, km)
            }
            paint.typeface = Typeface.DEFAULT
            val r = rec
            if (r != null) drawSteps(c, r)
        }

        private fun drawSteps(c: Canvas, k: KeyMap) {
            k.macro.forEachIndexed { i, s ->
                paint.style = Paint.Style.FILL; paint.color = a
                c.drawCircle(s.x * width, s.y * height, 14 * d, paint)
                paint.color = T.BG; paint.textSize = 12 * d; paint.typeface = Typeface.DEFAULT_BOLD
                c.drawText("${i + 1}", s.x * width, s.y * height - (paint.ascent() + paint.descent()) / 2, paint)
            }
        }
    }
}
