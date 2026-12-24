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
    private var panelOpen = false
    private var rec: KeyMap? = null
    private var lastTap = 0L
    private val history = ArrayList<String>()

    private val canvas = EditorCanvas(ctx)
    private val hint: TextView
    private val panel = LinearLayout(ctx)
    private val popupScroll: MaxHeightScroll
    private val popup = LinearLayout(ctx)
    private val gear: TextView
    private val delBtn: TextView
    private val nodeBar = LinearLayout(ctx)
    private val nodeName: TextView
    private val initial: String = gson.toJson(p.snapshot(""))
    private val camBtns = ArrayList<Pair<RectF, () -> Unit>>()
    private val nodeBtns = ArrayList<Pair<RectF, () -> Unit>>()

    init {
        addView(canvas, LayoutParams(-1, -1))

        // bar atas: kotak panjang hitam pekat, tombol bertulisan (gaya editor X-KEYMOUSE)
        val topBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(0xFF000000.toInt(), dpf(2f), 0xAAFFFFFF.toInt(), dp(1))
        }
        fun barBtn(g: String, color: Int, click: () -> Unit): TextView = TextView(ctx).apply {
            text = tr(g); textSize = 12f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD; isSingleLine = true
            setTextColor(color); setOnClickListener { click() }; pressFx()
        }
        fun sep() = topBar.addView(View(ctx).apply { setBackgroundColor(0x44FFFFFF) }, LinearLayout.LayoutParams(1, -1).apply { topMargin = dp(8); bottomMargin = dp(8) })
        topBar.addView(barBtn("✕ Keluar", T.DANGER) { cancelAll() }, LinearLayout.LayoutParams(0, -1, 1f)); sep()
        topBar.addView(barBtn("↶ Undo", Color.WHITE) { undo() }, LinearLayout.LayoutParams(0, -1, 1f)); sep()
        topBar.addView(barBtn("+ Tambah", Color.WHITE) { onAdd() }, LinearLayout.LayoutParams(0, -1, 1f)); sep()
        delBtn = barBtn("⌫ Hapus", Color.WHITE) { toggleDelete() }
        topBar.addView(delBtn, LinearLayout.LayoutParams(0, -1, 1f)); sep()
        gear = barBtn("⚙ Setelan", Color.WHITE) { onGear() }
        topBar.addView(gear, LinearLayout.LayoutParams(0, -1, 1f)); sep()
        topBar.addView(barBtn("✓ Simpan", 0xFF3DDC84.toInt()) { ok() }, LinearLayout.LayoutParams(0, -1, 1f))
        addView(topBar, LayoutParams(-1, dp(40), Gravity.TOP).apply { topMargin = dp(6); leftMargin = dp(10); rightMargin = dp(10) })

        hint = txt(context, "", 12f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            background = rounded(0xFF000000.toInt(), dpf(2f), 0x55FFFFFF, dp(1))
            setPadding(dp(12), dp(5), dp(12), dp(5))
        }
        addView(hint, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(52) })

        // bar kecil di dekat tombol yang dipilih
        nodeBar.orientation = LinearLayout.HORIZONTAL
        nodeBar.gravity = Gravity.CENTER_VERTICAL
        nodeBar.background = rounded(0xFF000000.toInt(), dpf(2f), 0xAAFFFFFF.toInt(), dp(1))
        nodeName = txt(context, "", 12f, Color.WHITE, true).apply { setPadding(dp(10), 0, dp(10), 0); isSingleLine = true }
        nodeBar.addView(nodeName, LinearLayout.LayoutParams(0, -1, 1f))
        nodeBar.addView(TextView(ctx).apply {
            text = tr("⚙ Setelan"); textSize = 12f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE); setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener { panelOpen = true; lastShown = false; showPopup(); updateHint() }; pressFx()
        }, LinearLayout.LayoutParams(-2, -1))
        nodeBar.addView(TextView(ctx).apply {
            text = tr("Hapus"); textSize = 12f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
            setTextColor(T.DANGER); setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener {
                val k = sel
                if (k is KeyMap) { checkpoint(); p.keys.remove(k); sel = null; h.save(); showPopup(); updateHint(); canvas.invalidate() }
                else h.toast("WASD dan kamera tidak bisa dihapus")
            }; pressFx()
        }, LinearLayout.LayoutParams(-2, -1))
        nodeBar.visibility = GONE
        addView(nodeBar, LayoutParams(dp(230), dp(34), Gravity.TOP or Gravity.START))

        // ---- jendela setelan di tengah (kotak hitam pekat)
        panel.orientation = LinearLayout.VERTICAL
        panel.background = rounded(0xFF000000.toInt(), dpf(2f), 0xAAFFFFFF.toInt(), dp(1))
        popup.orientation = LinearLayout.VERTICAL
        popup.setPadding(dp(16), dp(10), dp(16), dp(8))
        val maxH = (ctx.resources.displayMetrics.heightPixels * .92f).toInt() - dp(60)
        popupScroll = MaxHeightScroll(ctx, maxH).apply { isVerticalScrollBarEnabled = false; addView(popup) }
        panel.addView(popupScroll, LinearLayout.LayoutParams(-1, -2))
        val foot = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END; setPadding(dp(14), dp(6), dp(14), dp(10)) }
        foot.addView(TextView(ctx).apply {
            text = tr("Selesai"); textSize = 13f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE); background = rounded(a, dpf(2f))
            setOnClickListener { closePopup() }; pressFx()
        }, LinearLayout.LayoutParams(dp(120), dp(40)))
        panel.addView(foot, LinearLayout.LayoutParams(-1, -2))
        panel.visibility = GONE
        addView(panel, LayoutParams(dp(440), -2, Gravity.CENTER).apply { topMargin = dp(24) })
        updateHint(); showPopup()
    }

    private fun dp(v: Int) = context.dp(v)
    private fun dpf(v: Float) = context.dpf(v)

    // ------------------------------------------------------------------ aksi
    private fun onGear() {
        if (rec != null) return
        if (deleteMode) { deleteMode = false; panelOpen = true }
        else panelOpen = !panelOpen
        lastShown = false
        showPopup(); updateHint(); canvas.invalidate()
    }

    /** Tambah: buka daftar komponen. */
    private fun onAdd() {
        if (rec != null) return
        deleteMode = false
        val o = sel
        if (o is KeyMap && o.key == -1) p.keys.remove(o)
        sel = null; listening = false; lt = 0; panelOpen = true; lastShown = false
        showPopup(); updateHint(); canvas.invalidate()
    }

    private fun updateNodeBar() { nodeBar.visibility = GONE }

    /** X = batal: kembalikan semua perubahan sejak editor dibuka. */
    private fun cancelAll() {
        try { p.applyConfig(gson.fromJson(initial, Config::class.java)) } catch (_: Throwable) {}
        rec = null; sel = null; listening = false; lt = 0
        h.save(); onDone()
    }

    private fun toggleDelete() {
        if (rec != null) return
        deleteMode = !deleteMode
        if (deleteMode) { sel = null; panelOpen = false }
        lastShown = false
        showPopup(); updateHint(); canvas.invalidate()
    }

    private fun updateBar() { showPopup() }

    private fun ok() {
        if (rec != null) {
            rec = null; lastTap = 0L; h.save(); showPopup(); updateHint(); canvas.invalidate(); return
        }
        sel = null; listening = false; lt = 0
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
        sel = k; listening = true; panelOpen = true
        showPopup(); updateHint(); canvas.invalidate()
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
        if (s is KeyMap && s.key == -1) { p.keys.remove(s); sel = null }
        listening = false; lt = 0; panelOpen = false; h.save()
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
            if (k >= 1000) { h.toast("Tombol ini hanya bisa keyboard"); return }
            else if (lt == 5) p.kCursor = k else p.kRefresh = k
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
        gear.setTextColor(if (panelOpen) a else Color.WHITE)
        delBtn.setTextColor(if (deleteMode) T.DANGER else Color.WHITE)
        updateNodeBar()
        if (rec != null || deleteMode || !panelOpen) { panel.visibility = GONE; lastShown = false; return }
        panel.visibility = VISIBLE
        if (s == null) { paletteContent(); animatePanel(); return }

        val title = when (s) { is KeyMap -> "Setelan Tombol ${label(s.key)}"; "WASD" -> "Setelan Joystick WASD"; else -> "Setelan Kamera" }
        val head = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(txt(context, title, 15f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(TextView(context).apply {
            text = "✕"; textSize = 13f; gravity = Gravity.CENTER; setTextColor(T.TEXT)
            background = rounded(0xFF141414.toInt(), dpf(2f), 0x66FFFFFF, dp(1)); setOnClickListener { closePopup() }; pressFx()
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
                popup.addView(txt(context, "TAHAN tombol ini di game: mouse Saan muncul di tengah layar, klik kiri = menekan tombol game seperti jari. LEPAS: kembali ke mode kamera.", 11f, T.SUB)
                    .apply { setPadding(0, dp(4), 0, dp(4)) })
                popup.addView(section(context, "KAMERA", a))
                if (listening && lt == 5) popup.addView(txt(context, "Tekan tombol sekarang…", 12f, Color.WHITE, true).apply {
                    background = rounded(a.withAlpha(60), dpf(2f), a, dp(1)); setPadding(dp(10), dp(8), dp(10), dp(8))
                }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
                keyBtn("Tombol mode kamera", p.kCursor, 5)
                popup.addView(txt(context, "Tombol ini keluar/masuk mode kamera (mouse bebas ↔ kamera).", 11f, T.SUB)
                    .apply { setPadding(0, dp(4), 0, dp(6)) })
                popup.addView(txt(context, "Atur sensitivitas X / Y dengan tombol panah ▲ ▼ di samping CAM.", 11f, T.SUB)
                    .apply { setPadding(0, 0, 0, dp(4)) })
                popup.addView(slider("Akselerasi", 0f, 10f, p.accel, { "%.1f".format(it) }) { p.accel = it })
                popup.addView(slider("Luas area kamera (tidak terlihat)", .2f, 1f, p.camArea, { "%.2f".format(it) }) { p.camArea = it })
                popup.addView(slider("Kehalusan gerak (0 = mati)", 0f, 2f, p.glideK, { "%.1f".format(it) }) { p.glideK = it })
                popup.addView(toggleRow(context, a, "Sentuhan bergantian (anti-freeze Free Fire)", "Jari baru disentuh dulu, baru jari lama diangkat", p.antiFreeze) { p.antiFreeze = it; h.save() })
                popup.addView(slider("Lepas-ulang berkala (ms, 0 = mati)", 0f, 2000f, p.relMs.toFloat(), { "${it.toInt()}" }) { p.relMs = (it / 50f).toInt() * 50 })
            }
        }
        animatePanel()
    }

    private var lastShown = false
    private fun animatePanel() {
        if (!lastShown || panel.alpha < 1f) {
            panel.alpha = 0f; panel.scaleX = .96f; panel.scaleY = .96f
            panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start()
        }
        lastShown = true
    }

    /** Isi panel saat tidak ada tombol yang dipilih: daftar komponen untuk ditambahkan. */
    private fun paletteContent() {
        val c = context
        val head = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(txt(c, "Tambah tombol", 15f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(TextView(c).apply {
            text = "✕"; textSize = 13f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = rounded(0xFF141414.toInt(), dpf(2f), 0x66FFFFFF, dp(1)); setOnClickListener { panelOpen = false; lastShown = false; showPopup(); updateHint() }; pressFx()
        }, LinearLayout.LayoutParams(dp(28), dp(28)))
        popup.addView(head)
        popup.addView(section(c, "TAMBAH TOMBOL", a))
        val comps = listOf("Klik" to "TAP", "Tahan" to "HOLD", "Repetitif" to "REPEAT", "Double klik" to "DOUBLE", "Makro" to "MACRO")
        for (r in 0 until 3) {
            val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
            for (j in 0 until 2) {
                val i = r * 2 + j
                if (i >= comps.size) { row.addView(View(c), LinearLayout.LayoutParams(0, dp(64), 1f)); continue }
                val (name, type) = comps[i]
                row.addView(TextView(c).apply {
                    text = tr(name); textSize = 13f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE); background = rounded(0xFF111111.toInt(), dpf(2f), 0x55FFFFFF, dp(1))
                    setOnClickListener { addNode(type) }; pressFx()
                }, LinearLayout.LayoutParams(0, dp(64), 1f).apply { if (j > 0) leftMargin = dp(8) })
            }
            popup.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        popup.addView(section(c, "ALAT", a))
        popup.addView(actionButton(c, "Mode hapus tombol", a, false, danger = true) { toggleDelete() },
            LinearLayout.LayoutParams(-1, dp(42)))
        popup.addView(txt(c, "Seret tombol di layar untuk memindah. Ketuk tombol untuk mengaturnya. Ketuk CAM untuk atur kamera.",
            11f, T.SUB).apply { setPadding(0, dp(12), 0, 0) })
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
                popup.addView(slider("Langkah ${i + 1} (ms)", 1f, 500f, (st.delay + st.hold).toFloat(),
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
            deleteMode -> "Mode hapus: ketuk tombol yang ingin dihapus. Tekan ⌫ Hapus lagi untuk keluar"
            else -> "Seret = pindah  •  Ketuk = pilih  •  ⚙ Setelan = atur tombol"
        }
        hint.text = t
        hint.setTextColor(if (deleteMode) T.DANGER else Color.WHITE)
    }

    // ------------------------------------------------------------------ kanvas
    private inner class EditorCanvas(c: Context) : View(c) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var drag: Any? = null
        private var sx = 0f; private var sy = 0f; private var moved = false
        private var widgetDown = false
        private var repAct: (() -> Unit)? = null
        private val repRun = object : Runnable {
            override fun run() { repAct?.let { it(); postDelayed(this, 110) } }
        }

        private fun hit(x: Float, y: Float): Any? {
            var best: Any? = null; var bd = Float.MAX_VALUE
            for (o in allNodes()) {
                val q = pos(o)
                val dist = hypot(q.x * width - x, q.y * height - y)
                if (dist < maxOf(24f, 18f * sizeOf(o)) * d && dist < bd) { bd = dist; best = o }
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
            if (e.actionMasked == MotionEvent.ACTION_DOWN && !deleteMode) {
                for ((rc, act) in nodeBtns + camBtns) if (rc.contains(x, y)) {
                    act(); widgetDown = true
                    repAct = act; removeCallbacks(repRun); postDelayed(repRun, 400)
                    return true
                }
            }
            if (widgetDown) {
                if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                    widgetDown = false; repAct = null; removeCallbacks(repRun)
                }
                return true
            }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = x; sy = y; moved = false; drag = hit(x, y) }
                MotionEvent.ACTION_MOVE -> {
                    val dr = drag
                    if (dr != null && !deleteMode) {
                        if (!moved && hypot(x - sx, y - sy) > 10 * d) { moved = true; checkpoint() }
                        if (moved) { setPos(dr, (x / width).coerceIn(0f, 1f), (y / height).coerceIn(0f, 1f)); if (sel === dr) updateNodeBar(); invalidate() }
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
            c.drawColor(0x99000000.toInt())
            camBtns.clear(); nodeBtns.clear()
            paint.textAlign = Paint.Align.CENTER

            // area kamera & joystick
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * d; paint.color = a.withAlpha(150)
            paint.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
            val ch = p.camH(); val cv = p.camV(width.toFloat() / height)
            c.drawCircle(p.analogX * width, p.analogY * height, p.analogR * width, paint)
            paint.pathEffect = null

            for (o in allNodes()) {
                val q = pos(o); val cx = q.x * width; val cy = q.y * height
                val r = 18 * d * sizeOf(o)
                val isSel = sel === o
                if (isSel) {
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = 3 * d; paint.color = a.withAlpha(110)
                    c.drawCircle(cx, cy, r + 7 * d, paint)
                }
                paint.style = Paint.Style.FILL; paint.color = 0xFF000000.toInt()
                c.drawCircle(cx, cy, r, paint)
                val km = o as? KeyMap
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = if (km?.type == "HOLD") 5 * d else 2.5f * d
                paint.color = if (deleteMode && km != null) T.DANGER else a
                c.drawCircle(cx, cy, r, paint)
                paint.style = Paint.Style.FILL; paint.color = Color.WHITE; paint.typeface = Typeface.DEFAULT_BOLD
                val name = when { o == "WASD" -> "WASD"; o == "CAM" -> "CAM"; else -> label(km!!.key) }
                paint.textSize = (if (name.length > 3) 8f else 11f) * d * maxOf(.8f, sizeOf(o))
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
            if (rec == null && !deleteMode) { drawCamWidget(c); drawNodeBtns(c) }
            val r = rec
            if (r != null) drawSteps(c, r)
        }

        /** ✕ (hapus) di kiri-atas dan ⚙ (setelan) di kanan-atas tombol yang dipilih. */
        private fun drawNodeBtns(c: Canvas) {
            val o = sel ?: return
            if (panelOpen) return
            val q = pos(o); val cx = q.x * width; val cy = q.y * height; val r = 18 * d
            val s = 8 * d
            if (o is KeyMap) {
                val x = cx - r * .75f; val y = cy - r * .85f
                paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
                for ((col, w) in listOf(0xFF000000.toInt() to 6.5f, 0xFFFF4D4D.toInt() to 4f)) {
                    paint.color = col; paint.strokeWidth = w * d
                    c.drawLine(x - s * .8f, y - s * .8f, x + s * .8f, y + s * .8f, paint)
                    c.drawLine(x - s * .8f, y + s * .8f, x + s * .8f, y - s * .8f, paint)
                }
                paint.strokeCap = Paint.Cap.BUTT
                nodeBtns.add(RectF(x - 20 * d, y - 20 * d, x + 20 * d, y + 20 * d) to {
                    checkpoint(); p.keys.remove(o); sel = null; h.save(); showPopup(); updateHint(); invalidate()
                })
            }
            val gx = cx + r * .8f; val gy = cy - r * .85f
            for ((col, w) in listOf(0xFF000000.toInt() to 5f, Color.WHITE to 2.6f)) {
                paint.style = Paint.Style.STROKE; paint.color = col; paint.strokeWidth = w * d
                c.drawCircle(gx, gy, s * .55f, paint)
                for (k in 0 until 8) {
                    val ang = Math.PI / 4 * k
                    c.drawLine(gx + (s * .8f * Math.cos(ang)).toFloat(), gy + (s * .8f * Math.sin(ang)).toFloat(),
                        gx + (s * 1.25f * Math.cos(ang)).toFloat(), gy + (s * 1.25f * Math.sin(ang)).toFloat(), paint)
                }
            }
            nodeBtns.add(RectF(gx - 20 * d, gy - 20 * d, gx + 20 * d, gy + 20 * d) to {
                panelOpen = true; lastShown = false; showPopup(); updateHint()
            })
        }

        /** Sensitivitas kamera: kecil & jelas. X di kiri bola CAM, Y di kanan. Tiap ketukan 0,1. */
        private fun drawCamWidget(c: Canvas) {
            val q = pos("CAM")
            val nodeX = q.x * width; val nodeY = q.y * height
            val r = 18 * d
            val colW = 32 * d
            for (i in 0..1) {
                val mid = if (i == 0) nodeX - r - 6 * d - colW / 2 else nodeX + r + 6 * d + colW / 2
                val v = if (i == 0) p.sensX else p.sensY
                paint.typeface = Typeface.DEFAULT_BOLD; paint.textAlign = Paint.Align.CENTER
                fun txtAt(t: String, y: Float, size: Float) {
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = 3 * d; paint.color = 0xFF000000.toInt(); paint.textSize = size
                    c.drawText(t, mid, y, paint)
                    paint.style = Paint.Style.FILL; paint.color = Color.WHITE
                    c.drawText(t, mid, y, paint)
                }
                txtAt(if (i == 0) "X" else "Y", nodeY - 26 * d, 9 * d)
                val up = RectF(mid - 15 * d, nodeY - 22 * d, mid + 15 * d, nodeY - 6 * d)
                val dn = RectF(mid - 15 * d, nodeY + 14 * d, mid + 15 * d, nodeY + 30 * d)
                txtAt("%.2f".format(v), nodeY + 4 * d, 11 * d)
                for ((rc, isUp) in listOf(up to true, dn to false)) {
                    val ax = rc.centerX(); val ay = rc.centerY(); val s = 5 * d
                    val pa = Path()
                    if (isUp) { pa.moveTo(ax - s, ay + s * .5f); pa.lineTo(ax, ay - s * .6f); pa.lineTo(ax + s, ay + s * .5f) }
                    else { pa.moveTo(ax - s, ay - s * .5f); pa.lineTo(ax, ay + s * .6f); pa.lineTo(ax + s, ay - s * .5f) }
                    paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
                    paint.strokeWidth = 5f * d; paint.color = 0xFF000000.toInt(); c.drawPath(pa, paint)
                    paint.strokeWidth = 2.4f * d; paint.color = Color.WHITE; c.drawPath(pa, paint)
                    paint.strokeCap = Paint.Cap.BUTT
                    val delta = if (isUp) .1f else -.1f
                    camBtns.add(RectF(rc.left, rc.top - 4 * d, rc.right, rc.bottom + 4 * d) to {
                        checkpoint()
                        val nv = { x: Float -> (Math.round((x + delta) * 10) / 10f).coerceIn(.1f, 5f) }
                        if (i == 0) p.sensX = nv(p.sensX) else p.sensY = nv(p.sensY)
                        h.save(); invalidate()
                    })
                }
            }
            paint.typeface = Typeface.DEFAULT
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
