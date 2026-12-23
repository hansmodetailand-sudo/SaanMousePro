package com.saan.mousepro

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

/** Isi panel kanan. Nomor = urutan menu di RadialMenu. */
object Panels {
    const val SENSI = 1; const val RES = 2; const val MOUSE = 3; const val CONFIG = 4
    const val AIM = 5; const val OVERLAY = 6; const val THEME = 7; const val FPS = 8; const val SOUND = 9; const val REC = 10

    fun title(kind: Int) = when (kind) {
        SENSI -> "SENSITIVITAS"; RES -> "RESOLUSI"; MOUSE -> "MOUSE"; CONFIG -> "KONFIGURASI KEYMAPPING"
        AIM -> "BIDIK / CROSSHAIR"; OVERLAY -> "OVERLAY KEYBOARD"; THEME -> "TAMPILAN"; SOUND -> "SUARA KEYBOARD"; REC -> "REKAM LAYAR"; else -> "FPS PC"
    }

    fun build(kind: Int, h: Host, body: LinearLayout) {
        when (kind) {
            SENSI -> sensi(h, body)
            OVERLAY -> overlay(h, body)
            RES -> resolution(h, body)
            MOUSE -> mouse(h, body)
            CONFIG -> config(h, body)
            AIM -> aim(h, body)
            THEME -> theme(h, body)
            FPS -> fps(h, body)
            SOUND -> sound(h, body)
            REC -> record(h, body)
        }
    }

    // ------------------------------------------------------------------ SENSI
    private fun stepRow(c: Context, a: Int, name: String, lo: Float, hi: Float, step: Float, v: Float,
                        fmt: (Float) -> String, set: (Float) -> Unit): View {
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(0, c.dp(10), 0, 0) }
        val top = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        val value = txt(c, fmt(v), 15f, T.TEXT, true)
        top.addView(txt(c, name, 15f, T.TEXT, true), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(value)
        box.addView(top)
        var cur = v
        val sb = android.widget.SeekBar(c).apply {
            max = 1000
            progress = ((v - lo) / (hi - lo) * 1000).toInt().coerceIn(0, 1000)
            progressTintList = android.content.res.ColorStateList.valueOf(a)
            thumbTintList = android.content.res.ColorStateList.valueOf(a)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(T.LINE)
        }
        fun apply(x: Float) {
            cur = (Math.round(x.coerceIn(lo, hi) * 100) / 100f)
            sb.progress = ((cur - lo) / (hi - lo) * 1000).toInt().coerceIn(0, 1000)
            value.text = fmt(cur); set(cur)
        }
        sb.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: android.widget.SeekBar, pr: Int, u: Boolean) {
                if (!u) return
                cur = Math.round((lo + (hi - lo) * pr / 1000f) * 100) / 100f
                value.text = fmt(cur); set(cur)
            }
            override fun onStartTrackingTouch(s: android.widget.SeekBar) {}
            override fun onStopTrackingTouch(s: android.widget.SeekBar) {}
        })
        fun sq(g: String, d: Float) = TextView(c).apply {
            text = g; textSize = 22f; gravity = Gravity.CENTER; setTextColor(T.TEXT); typeface = android.graphics.Typeface.DEFAULT_BOLD
            background = rounded(T.SURF2, c.dpf(12f), T.LINE, c.dp(1))
            setOnClickListener { apply(cur + d) }; pressFx()
        }
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(sq("−", -step), LinearLayout.LayoutParams(c.dp(44), c.dp(44)))
        row.addView(sb, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = c.dp(6); rightMargin = c.dp(6) })
        row.addView(sq("+", step), LinearLayout.LayoutParams(c.dp(44), c.dp(44)))
        box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = c.dp(4) })
        return box
    }

    private fun sensi(h: Host, body: LinearLayout) {
        val c = h.ctx(); val a = h.accent(); val p = h.prof()
        val y0 = p.sensY; val x0 = p.sensX; val a0 = p.accel
        body.addView(txt(c, "Atur langsung di dalam game. Perubahan langsung terasa.", 12f, T.SUB))
        body.addView(stepRow(c, a, "Sensitivity Y", .2f, 5f, .01f, p.sensY, { "%.2f".format(it) }) { p.sensY = it })
        body.addView(stepRow(c, a, "Sensitivity X", .2f, 5f, .01f, p.sensX, { "%.2f".format(it) }) { p.sensX = it })
        body.addView(stepRow(c, a, "Akselerasi", 0f, 10f, .1f, p.accel, { "%.1f".format(it) }) { p.accel = it })
        body.addView(txt(c, "Akselerasi: makin tinggi, kamera makin jauh bergerak saat mouse digeser cepat. 0 = mati.",
            11f, T.SUB).apply { setPadding(0, c.dp(12), 0, c.dp(10)) })
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(actionButton(c, "Batal", a, false) {
            p.sensY = y0; p.sensX = x0; p.accel = a0; h.save(); h.closePanel()
        }, LinearLayout.LayoutParams(0, c.dp(46), 1f))
        row.addView(actionButton(c, "Simpan", a, true) { h.save(); h.toast("Sensitivitas disimpan"); h.closePanel() },
            LinearLayout.LayoutParams(0, c.dp(46), 1f).apply { leftMargin = c.dp(10) })
        body.addView(row)
    }

    // ------------------------------------------------------------------ OVERLAY KEYBOARD
    private fun overlay(h: Host, body: LinearLayout) {
        val c = h.ctx(); val a = h.accent(); val p = h.prof()
        fun upd() { h.refreshViews() }
        body.addView(section(c, "BENTUK", a).apply { setPadding(0, 0, 0, c.dp(6)) })
        val styles = listOf(0, 1, 2, 3)
        val names = listOf("Mati", "Full", "60%", "1/3")
        val holder = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        fun chips() {
            holder.removeAllViews()
            holder.addView(chipRow(c, a, names, styles.indexOf(p.kbStyle).coerceAtLeast(0)) { i ->
                p.kbStyle = styles[i]; h.save(); upd(); chips()
            })
        }
        chips(); body.addView(holder)
        body.addView(txt(c, "Full = keyboard lengkap + mouse. 60% = tanpa numpad & navigasi. 1/3 = tombol 1-5, TAB-T, CAPS-G, SHIFT-V + mouse.",
            11f, T.SUB).apply { setPadding(0, c.dp(8), 0, 0) })

        body.addView(section(c, "WARNA", a))
        val colorHolder = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        fun colors() {
            colorHolder.removeAllViews()
            for (r in 0 until 2) {
                val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
                swatches(c, row, Palette.colors.toList().subList(r * 4, r * 4 + 4), Palette.names.subList(r * 4, r * 4 + 4),
                    p.kbColor - r * 4, a) { i -> p.kbColor = r * 4 + i; h.save(); upd(); colors() }
                colorHolder.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = c.dp(6) })
            }
        }
        colors(); body.addView(colorHolder)

        body.addView(section(c, "UKURAN & POSISI", a))
        body.addView(sliderRow(c, a, "Ukuran", .4f, 2f, p.kbScale, { "%.2f×".format(it) }, { p.kbScale = it; upd() }, { h.save() }))
        body.addView(sliderRow(c, a, "Posisi kiri ↔ kanan", 0f, 1f, p.kbX, { "${(it * 100).toInt()}%" }, { p.kbX = it; upd() }, { h.save() }))
        body.addView(sliderRow(c, a, "Posisi atas ↕ bawah", 0f, 1f, p.kbY, { "${(it * 100).toInt()}%" }, { p.kbY = it; upd() }, { h.save() }))
        body.addView(sliderRow(c, a, "Transparansi", .3f, 1f, p.kbAlpha, { "${(it * 100).toInt()}%" }, { p.kbAlpha = it; upd() }, { h.save() }))
        body.addView(txt(c, "Tips: seret overlay langsung di area gelap sebelah kiri untuk memindahnya. Ketuk sekali (tanpa menggeser) untuk menutup panel.",
            11f, T.SUB).apply { setPadding(0, c.dp(10), 0, c.dp(8)) })
    }

    // ------------------------------------------------------------------ RESOLUSI
    private fun realSize(c: Context): IntArray {
        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        (c.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(m)
        return intArrayOf(max(m.widthPixels, m.heightPixels), min(m.widthPixels, m.heightPixels), m.densityDpi)
    }

    private var testRunning = false

    private fun resolution(h: Host, body: LinearLayout) {
        val c = h.ctx(); val a = h.accent()
        val cur = realSize(c)
        body.addView(txt(c, "Layar saat ini: ${cur[0]} × ${cur[1]}  •  ${cur[2]} dpi", 12f, T.SUB))
        body.addView(section(c, "LEBAR × TINGGI (LANDSCAPE)", a))
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val fw = numField(c, "Lebar", cur[0].toString())
        val fh = numField(c, "Tinggi", cur[1].toString())
        row.addView(fw, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(txt(c, "×", 18f, T.SUB, true).apply { setPadding(c.dp(10), 0, c.dp(10), 0) })
        row.addView(fh, LinearLayout.LayoutParams(0, -2, 1f))
        body.addView(row)
        body.addView(section(c, "DPI", a))
        val fd = numField(c, "DPI", cur[2].toString())
        body.addView(fd)
        for (f in listOf(fw, fh, fd)) f.setOnEditorActionListener { v, id, _ ->
            if (id == EditorInfo.IME_ACTION_DONE) { h.hideKeyboard(v); true } else false
        }

        val info = txt(c, "Uji coba: resolusi dipakai 10 detik lalu kembali otomatis jika tidak dipertahankan.",
            11f, T.SUB).apply { setPadding(0, c.dp(12), 0, c.dp(6)) }
        body.addView(info)

        fun parse(): IntArray? {
            val w = fw.text.toString().toIntOrNull(); val hh = fh.text.toString().toIntOrNull()
            val d = fd.text.toString().toIntOrNull()
            if (w == null || hh == null || d == null || w !in 320..8000 || hh !in 240..8000 || d !in 72..800) {
                h.toast("Nilai tidak masuk akal. Lebar 320–8000, tinggi 240–8000, DPI 72–800")
                return null
            }
            return intArrayOf(w, hh, d)
        }

        fun cmd(v: IntArray) = "wm size ${min(v[0], v[1])}x${max(v[0], v[1])}; wm density ${v[2]}"

        fun run(command: String, done: (Boolean) -> Unit) {
            Svc.shell(command) { r ->
                val bad = r.startsWith("ERR") || r.contains("Exception", true) || r.contains("Error", true)
                if (bad) h.toast("Gagal: " + r.take(80))
                Handler(Looper.getMainLooper()).postDelayed({ h.applyScreen() }, 700)
                done(!bad)
            }
        }

        val testBox = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            background = rounded(a.withAlpha(30), c.dpf(14f), a, c.dp(1))
            setPadding(c.dp(12), c.dp(10), c.dp(12), c.dp(10))
        }
        val testTv = txt(c, "", 13f, T.TEXT, true)
        testBox.addView(testTv)
        val handler = Handler(Looper.getMainLooper())
        var remaining = 0
        var prev: IntArray? = null
        lateinit var tick: Runnable
        fun revert() {
            handler.removeCallbacks(tick); testRunning = false
            val pv = prev
            if (pv != null) run(cmd(pv)) { h.toast("Resolusi dikembalikan") }
            if (testBox.isAttachedToWindow) testBox.visibility = View.GONE
        }
        tick = Runnable {
            remaining--
            if (remaining <= 0) revert()
            else {
                if (testBox.isAttachedToWindow) testTv.text = "Uji coba… kembali otomatis dalam $remaining dtk"
                handler.postDelayed(tick, 1000)
            }
        }
        val keepRow = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        keepRow.addView(actionButton(c, "Pertahankan", a, true) {
            handler.removeCallbacks(tick); testRunning = false; testBox.visibility = View.GONE
            h.toast("Resolusi dipertahankan")
        }, LinearLayout.LayoutParams(0, c.dp(40), 1f))
        keepRow.addView(actionButton(c, "Kembalikan", a, false, danger = true) { revert() },
            LinearLayout.LayoutParams(0, c.dp(40), 1f).apply { leftMargin = c.dp(8) })
        testBox.addView(keepRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = c.dp(8) })
        body.addView(testBox)

        val btns = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        btns.addView(actionButton(c, "Uji coba", a, false) {
            if (testRunning) { h.toast("Uji coba sedang berjalan"); return@actionButton }
            val v = parse() ?: return@actionButton
            h.hideKeyboard(fw)
            val now = realSize(c); prev = now
            run(cmd(v)) { ok ->
                if (ok) {
                    testRunning = true; remaining = 10
                    testBox.visibility = View.VISIBLE
                    testTv.text = "Uji coba… kembali otomatis dalam 10 dtk"
                    handler.postDelayed(tick, 1000)
                }
            }
        }, LinearLayout.LayoutParams(0, c.dp(44), 1f))
        btns.addView(actionButton(c, "Terapkan", a, true) {
            val v = parse() ?: return@actionButton
            h.hideKeyboard(fw)
            run(cmd(v)) { ok -> if (ok) h.toast("Resolusi diterapkan") }
        }, LinearLayout.LayoutParams(0, c.dp(44), 1f).apply { leftMargin = c.dp(8) })
        body.addView(btns, LinearLayout.LayoutParams(-1, -2).apply { topMargin = c.dp(4) })
        body.addView(actionButton(c, "Reset ke bawaan HP", a, false, danger = true) {
            run("wm size reset; wm density reset") { ok -> if (ok) h.toast("Resolusi dikembalikan ke bawaan") }
        }, LinearLayout.LayoutParams(-1, c.dp(40)).apply { topMargin = c.dp(10) })
        body.addView(txt(c, "Perlu Shizuku aktif. Setelah selesai, ketuk ruang kosong di kiri untuk menutup panel.",
            11f, T.SUB).apply { setPadding(0, c.dp(12), 0, 0) })
    }

    // ------------------------------------------------------------------ MOUSE
    private fun mouse(h: Host, body: LinearLayout) {
        val c = h.ctx(); val a = h.accent(); val p = h.prof()
        lateinit var pv: PreviewView
        body.addView(section(c, "SENSITIVITAS", a).apply { setPadding(0, 0, 0, c.dp(2)) })
        body.addView(sliderRow(c, a, "Kecepatan telunjuk mouse", .2f, 5f, p.mouseSpeed,
            { "%.2f×".format(it) }, { p.mouseSpeed = it }, { h.save() }))
        body.addView(section(c, "UKURAN POINTER", a))
        body.addView(sliderRow(c, a, "Besar pointer", .5f, 3f, p.pointerSize,
            { "%.1f×".format(it) }, { p.pointerSize = it; pv.invalidate(); h.refreshViews() }, { h.save() }))

        body.addView(section(c, "BENTUK MOUSE", a))
        val styleHolder = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        fun styles() {
            styleHolder.removeAllViews()
            val ids = listOf(0, 1, 2, 7)
            ids.forEachIndexed { k, i ->
                styleHolder.addView(PointerCell(c, p, i, i == p.ptrStyle, a) {
                    if (i == 7 && Assets.pointer(c, p) == null) { h.pickPointerImage(); return@PointerCell }
                    p.ptrStyle = i; h.save(); h.refreshViews(); pv.invalidate(); styles()
                }, LinearLayout.LayoutParams(0, c.dp(58), 1f).apply { if (k > 0) leftMargin = c.dp(6) })
            }
        }
        styles()
        body.addView(styleHolder)
        body.addView(txt(c, "Hitam = bawaan. Kotak terakhir = gambar PNG milikmu sendiri.",
            11f, T.SUB).apply { setPadding(0, c.dp(6), 0, 0) })
        body.addView(actionButton(c, "Impor gambar PNG sendiri…", a, false) { h.pickPointerImage() },
            LinearLayout.LayoutParams(-1, c.dp(40)).apply { topMargin = c.dp(8) })
        pv = PreviewView(c, p, false)
        body.addView(pv, LinearLayout.LayoutParams(-1, c.dp(84)).apply { topMargin = c.dp(8) })

        body.addView(section(c, "HZ MOUSE (POLLING RATE)", a))
        val hzs = listOf(125, 250, 500, 1000)
        body.addView(chipRow(c, a, hzs.map { "$it Hz" }, hzs.indexOf(p.hz).let { if (it < 0) 2 else it }) { i ->
            p.hz = hzs[i]; h.save()
            h.toast("Mouse ${hzs[i]} Hz (${1000 / hzs[i]} ms per laporan)")
            h.reopenPanel()
        })
        body.addView(txt(c, "Hz makin tinggi = gerakan makin halus. 125 Hz terasa lebih patah-patah, 1000 Hz paling halus.",
            11f, T.SUB).apply { setPadding(0, c.dp(8), 0, 0) })
        body.addView(section(c, "ARAH MOUSE", a))
        body.addView(chipRow(c, a, listOf("Normal", "90°", "180°", "270°"), p.mouseRot) { i ->
            p.mouseRot = i; h.save(); h.reopenPanel()
        })
        body.addView(txt(c, "Kalau gerakan mouse terbalik atau miring di Android kamu, pilih sudut yang pas.",
            11f, T.SUB).apply { setPadding(0, c.dp(6), 0, 0) })
        body.addView(txt(c, "Alt kiri = mode kursor (pointer bebas untuk menekan menu game). Tombol ` = buka/tutup menu Saan.", 11f, T.SUB)
            .apply { setPadding(0, c.dp(6), 0, c.dp(8)) })
    }

    private fun swatches(c: Context, row: LinearLayout, cols: List<Int>, names: List<String>, sel: Int, accent: Int,
                         onPick: (Int) -> Unit) {
        cols.forEachIndexed { i, col ->
            val cell = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            cell.addView(View(c).apply {
                background = oval(col, if (i == sel) Color.WHITE else T.LINE, if (i == sel) c.dp(3) else c.dp(1))
                setOnClickListener { onPick(i) }; pressFx()
            }, LinearLayout.LayoutParams(c.dp(38), c.dp(38)))
            cell.addView(txt(c, names[i], 10f, if (i == sel) T.TEXT else T.SUB).apply { setPadding(0, c.dp(3), 0, 0) })
            row.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    // ------------------------------------------------------------------ KONFIGURASI
    private fun config(h: Host, body: LinearLayout) {
        val c = h.ctx(); val a = h.accent(); val p = h.prof()
        val list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

        fun rebuild() {
            list.removeAllViews()
            p.slots.forEachIndexed { i, s ->
                val on = i == p.active
                val n = if (on) p.keys.size else s.keys.size
                val row = LinearLayout(c).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = rounded(if (on) a.withAlpha(34) else T.SURF2, c.dpf(14f), if (on) a else T.LINE, c.dp(if (on) 2 else 1))
                    setPadding(c.dp(12), c.dp(8), c.dp(12), c.dp(8))
                    setOnClickListener {
                        if (i != p.active) {
                            p.saveActive(); p.active = i; p.applyConfig(p.slots[i]); h.save(); h.refreshViews()
                            h.toast("Konfigurasi aktif: ${p.slots[i].name}")
                            rebuild()
                        }
                    }
                    pressFx()
                }
                row.addView(txt(c, "${i + 1}", 14f, if (on) T.BG else T.TEXT, true).apply {
                    gravity = Gravity.CENTER; background = oval(if (on) a else T.LINE)
                }, LinearLayout.LayoutParams(c.dp(30), c.dp(30)))
                val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dp(12), 0, 0, 0) }
                col.addView(txt(c, s.name.ifBlank { "Konfigurasi ${i + 1}" }, 14f, T.TEXT, true))
                col.addView(txt(c, "$n tombol" + if (on) "  •  aktif" else "", 11f, if (on) a else T.SUB))
                row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
                list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = c.dp(6) })
            }
        }
        rebuild()
        body.addView(txt(c, "Ketuk salah satu untuk memakai. Perubahan di editor tersimpan ke konfigurasi yang aktif.",
            12f, T.SUB))
        body.addView(section(c, "SLOT", a))
        body.addView(list)

        body.addView(section(c, "NAMA KONFIGURASI AKTIF", a))
        val nameF = textField(c, "Nama", p.slots[p.active].name)
        nameF.setOnEditorActionListener { v, id, _ ->
            if (id == EditorInfo.IME_ACTION_DONE) {
                val t = nameF.text.toString().trim()
                if (t.isNotEmpty()) { p.slots[p.active].name = t; h.save(); rebuild() }
                h.hideKeyboard(v); true
            } else false
        }
        body.addView(nameF)

        body.addView(section(c, "BAGIKAN", a))
        val cm = c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val r1 = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        r1.addView(actionButton(c, "Salin konfigurasi", a, true) {
            p.saveActive()
            val code = Share.export(p.slots[p.active])
            cm.setPrimaryClip(ClipData.newPlainText("Saan Mouse Pro", code))
            h.toast("Kode konfigurasi disalin. Tempel ke teman.")
        }, LinearLayout.LayoutParams(0, c.dp(44), 1f))
        r1.addView(actionButton(c, "Import", a, false) {
            val raw = try { cm.primaryClip?.getItemAt(0)?.coerceToText(c)?.toString() } catch (e: Throwable) { null }
            val cfg = Share.import(raw)
            if (cfg == null) h.toast("Clipboard tidak berisi kode konfigurasi Saan yang valid")
            else if (p.slots.size >= 12) h.toast("Slot penuh (maks 12). Hapus slot dulu.")
            else {
                p.saveActive()
                if (cfg.name.isBlank()) cfg.name = "Import ${p.slots.size + 1}"
                p.slots.add(cfg); p.active = p.slots.size - 1; p.applyConfig(cfg)
                h.save(); h.refreshViews(); rebuild(); h.toast("Konfigurasi diimpor & dipakai")
            }
        }, LinearLayout.LayoutParams(0, c.dp(44), 1f).apply { leftMargin = c.dp(8) })
        body.addView(r1)
        val r2 = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        r2.addView(actionButton(c, "+ Slot baru", a, false) {
            if (p.slots.size >= 12) { h.toast("Slot penuh (maks 12)"); return@actionButton }
            p.saveActive()
            val s = Config("Konfigurasi ${p.slots.size + 1}")
            defaultKeys().forEach { s.keys.add(it) }
            p.slots.add(s); h.save(); rebuild()
        }, LinearLayout.LayoutParams(0, c.dp(40), 1f))
        r2.addView(actionButton(c, "Hapus slot ini", a, false, danger = true) {
            if (p.slots.size <= 5) { h.toast("Minimal 5 slot"); return@actionButton }
            p.slots.removeAt(p.active); p.active = max(0, p.active - 1)
            p.applyConfig(p.slots[p.active]); h.save(); h.refreshViews(); rebuild()
        }, LinearLayout.LayoutParams(0, c.dp(40), 1f).apply { leftMargin = c.dp(8) })
        body.addView(r2, LinearLayout.LayoutParams(-1, -2).apply { topMargin = c.dp(8); bottomMargin = c.dp(8) })
    }

    // ------------------------------------------------------------------ BIDIK
    private fun aim(h: Host, body: LinearLayout) {
        val c = h.ctx(); val a = h.accent(); val p = h.prof()
        lateinit var pv: PreviewView
        fun upd() { pv.invalidate(); h.refreshViews() }
        body.addView(toggleRow(c, a, "Bidik virtual", "Tampil di tengah layar game", p.crossOn) {
            p.crossOn = it; h.save(); upd()
        })
        body.addView(section(c, "BENTUK", a))
        val holder = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        fun shape() {
            holder.removeAllViews()
            holder.addView(chipRow(c, a, listOf("Lingkaran", "Titik"), p.crossStyle) { i ->
                p.crossStyle = i; h.save(); upd(); shape()
            })
        }
        shape(); body.addView(holder)
        body.addView(sliderRow(c, a, "Ukuran", 6f, 140f, p.crossSize, { "${it.toInt()} dp" }, { p.crossSize = it; upd() }, { h.save() }))
        body.addView(sliderRow(c, a, "Geser kiri ← → kanan", -200f, 200f, p.crossOffX, { "${it.toInt()}" }, { p.crossOffX = it; upd() }, { h.save() }))
        body.addView(sliderRow(c, a, "Geser atas ↑ ↓ bawah", -200f, 200f, p.crossOffY, { "${it.toInt()}" }, { p.crossOffY = it; upd() }, { h.save() }))
        body.addView(section(c, "WARNA", a))
        val colorHolder = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        fun colors() {
            colorHolder.removeAllViews()
            swatches(c, colorHolder, Palette.ptr.toList(), Palette.ptrNames, p.crossColor, a) { i ->
                p.crossColor = i; h.save(); upd(); colors()
            }
        }
        colors(); body.addView(colorHolder)
        body.addView(section(c, "PRATINJAU", a))
        pv = PreviewView(c, p, true)
        body.addView(pv, LinearLayout.LayoutParams(-1, c.dp(110)))
        body.addView(txt(c, "Samakan posisi bidik dengan crosshair di game, lalu tutup panel.", 11f, T.SUB)
            .apply { setPadding(0, c.dp(8), 0, c.dp(8)) })
    }

    // ------------------------------------------------------------------ TAMPILAN
    private fun theme(h: Host, body: LinearLayout) {
        val c = h.ctx(); val a = h.accent(); val p = h.prof()
        body.addView(txt(c, "Pilih warna. Garis tepi tombol, menu, dan panel ikut berubah.", 12f, T.SUB))
        body.addView(section(c, "WARNA TEMA", a))
        for (r in 0 until 2) {
            val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
            val sub = Palette.colors.toList().subList(r * 4, r * 4 + 4)
            val nm = Palette.names.subList(r * 4, r * 4 + 4)
            swatchesOffset(c, row, sub, nm, p.accent - r * 4) { i ->
                p.accent = r * 4 + i; h.save(); h.refreshViews(); h.reopenPanel()
            }
            body.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = c.dp(10) })
        }
        body.addView(txt(c, "Warna ini juga dipakai di layar utama aplikasi.", 11f, T.SUB).apply { setPadding(0, c.dp(6), 0, 0) })
    }

    private fun swatchesOffset(c: Context, row: LinearLayout, cols: List<Int>, names: List<String>, sel: Int,
                               onPick: (Int) -> Unit) = swatches(c, row, cols, names, sel, 0, onPick)

    // ------------------------------------------------------------------ FPS
    private fun fps(h: Host, body: LinearLayout) {
        val c = h.ctx(); val a = h.accent(); val p = h.prof()
        val hz = try {
            @Suppress("DEPRECATION")
            ((c.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.refreshRate).toInt()
        } catch (e: Throwable) { 60 }
        body.addView(toggleRow(c, a, "FPS PC", "Tampilkan angka FPS di pojok layar", p.fpsOn) {
            p.fpsOn = it; h.save(); h.refreshViews()
        })
        body.addView(View(c).apply { setBackgroundColor(T.LINE) }, LinearLayout.LayoutParams(-1, 1))
        body.addView(toggleRow(c, a, "FPS palsu (tampilan saja)", "Angka berganti 180–220, bukan FPS sebenarnya", p.fpsFake) {
            p.fpsFake = it; h.save(); h.refreshViews()
        })
        body.addView(section(c, "POSISI", a))
        body.addView(sliderRow(c, a, "Geser kiri ↔ kanan", 0f, 1f, p.fpsX, { "${(it * 100).toInt()}%" },
            { p.fpsX = it; h.refreshViews() }, { h.save() }))
        body.addView(section(c, "ATUR FPS PALSU", a))
        body.addView(sliderRow(c, a, "FPS tertinggi", 60f, 500f, p.fpsMax.toFloat(), { "${it.toInt()}" }, {
            p.fpsMax = it.toInt(); if (p.fpsMin > p.fpsMax - 10) p.fpsMin = p.fpsMax - 10
        }, { h.save(); h.reopenPanel() }))
        body.addView(sliderRow(c, a, "FPS terendah", 20f, 480f, p.fpsMin.toFloat(), { "${it.toInt()}" }, {
            p.fpsMin = it.toInt(); if (p.fpsMax < p.fpsMin + 10) p.fpsMax = p.fpsMin + 10
        }, { h.save(); h.reopenPanel() }))
        body.addView(txt(c, "Jika FPS palsu mati, angka yang tampil adalah FPS asli layar HP kamu (saat ini $hz Hz), " +
            "jadi HP dengan layar 60 Hz akan menampilkan sekitar 60.", 12f, T.SUB).apply { setPadding(0, c.dp(14), 0, c.dp(8)) })
    }

    // ------------------------------------------------------------------ SUARA
    private fun sound(h: Host, body: LinearLayout) {
        val c = h.ctx(); val p = h.prof(); val a = h.accent()
        body.addView(toggleRow(c, a, "Suara keyboard", null, p.sound) { p.sound = it; h.save() })
        body.addView(section(c, "PILIH SUARA", a))
        val holder = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        fun rows() {
            holder.removeAllViews()
            KeySound.names.forEachIndexed { i, n ->
                holder.addView(chip(c, "${i + 1}.  $n", a, p.soundType == i) {
                    p.soundType = i; h.save(); h.engine().sound.playType(i, p.soundVol); rows()
                }, LinearLayout.LayoutParams(-1, c.dp(42)).apply { topMargin = c.dp(6) })
            }
        }
        rows()
        body.addView(holder)
        body.addView(section(c, "VOLUME SUARA", a))
        body.addView(sliderRow(c, a, "Volume", 0f, 1f, p.soundVol, { "${(it * 100).toInt()}%" },
            { p.soundVol = it }, { h.save(); h.engine().sound.playType(p.soundType, p.soundVol) }))
        body.addView(txt(c, "Ketuk nama suara untuk mencoba. Suara berbunyi saat menekan tombol keyboard di game.",
            11f, T.SUB).apply { setPadding(0, c.dp(8), 0, 0) })
    }

    // ------------------------------------------------------------------ REKAM
    private fun record(h: Host, body: LinearLayout) {
        val c = h.ctx(); val p = h.prof(); val a = h.accent()
        val rs = listOf(480, 720, 1080)
        body.addView(section(c, "RESOLUSI REKAMAN", a))
        body.addView(chipRow(c, a, rs.map { "${it}p" }, rs.indexOf(p.recW).coerceAtLeast(0)) { p.recW = rs[it]; h.save() })
        val bs = listOf(0, 2, 5, 10, 15, 20, 25)
        body.addView(section(c, "BITRATE (Mbps)", a))
        body.addView(chipRow(c, a, bs.map { if (it == 0) "Auto" else "$it" }, bs.indexOf(p.recBitrate).coerceAtLeast(0)) { p.recBitrate = bs[it]; h.save() })
        val fs = listOf(30, 50, 60, 90)
        body.addView(section(c, "FRAME RATE", a))
        body.addView(chipRow(c, a, fs.map { "$it" }, fs.indexOf(p.recFps).coerceAtLeast(0)) { p.recFps = fs[it]; h.save() })
        body.addView(section(c, "AUDIO", a))
        body.addView(chipRow(c, a, listOf("Audio internal", "Internal + mikrofon"), p.recAudio) { p.recAudio = it; h.save() })
        body.addView(section(c, "TOMBOL REKAM CEPAT", a))
        val waiting = Bus.keyCapture != null
        body.addView(actionButton(c, if (waiting) "Tekan tombol keyboard… (Esc = batal)" else
            "Tombol rekam  [${if (p.kRecord < 0) "-" else label(p.kRecord)}]", a, !waiting) {
            Bus.keyCapture = { k -> p.kRecord = k; h.save(); h.reopenPanel() }
            h.reopenPanel()
        }, LinearLayout.LayoutParams(-1, c.dp(40)))
        if (p.kRecord >= 0) body.addView(txt(c, "Hapus tombol", 11f, T.DANGER).apply {
            setPadding(0, c.dp(8), 0, c.dp(4)); setOnClickListener { p.kRecord = -1; h.save(); h.reopenPanel() }
        })
        body.addView(txt(c, "Saat main, tekan tombol ini untuk mulai/berhenti rekam. Android tetap menampilkan izin rekam layar (ketuk Mulai) setiap kali mulai merekam.",
            11f, T.SUB).apply { setPadding(0, c.dp(4), 0, c.dp(4)) })
        val on = h.recState() == 1
        body.addView(actionButton(c, if (on) "BERHENTI REKAM" else "MULAI REKAM", a, !on, danger = on) {
            if (on) h.stopRecord() else h.startRecord()
        }, LinearLayout.LayoutParams(-1, c.dp(46)).apply { topMargin = c.dp(16) })
        body.addView(txt(c, "Hasil disimpan di Galeri → Movies/SaanMousePro. Auto = bitrate dihitung dari resolusi & FPS. " +
            "FPS 90 hanya efektif kalau layar HP mendukung 90 Hz. Audio internal butuh Android 10 ke atas.",
            11f, T.SUB).apply { setPadding(0, c.dp(10), 0, 0) })
    }
}
