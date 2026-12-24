package com.saan.mousepro

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.input.InputManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.*
import rikka.shizuku.Shizuku
import kotlin.math.max

class MainActivity : Activity() {
    private lateinit var p: Profile
    private var accent = 0
    private var tab = 0
    private lateinit var pages: Array<View>
    private lateinit var navItems: List<LinearLayout>
    private lateinit var pageHost: FrameLayout
    private var mouseChip: TextView? = null
    private var kbChip: TextView? = null
    private var statusTv: TextView? = null
    private var svcTv: TextView? = null
    private var crashTv: TextView? = null
    private lateinit var crashBtns: LinearLayout

    private val permL = Shizuku.OnRequestPermissionResultListener { _, _ ->
        runOnUiThread { try { Svc.bind(this); refresh() } catch (_: Throwable) {} }
    }
    private val binderL = Shizuku.OnBinderReceivedListener {
        runOnUiThread { try { Svc.bind(this); refresh() } catch (_: Throwable) {} }
    }
    private val inputL = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) { updateChips() }
        override fun onInputDeviceChanged(id: Int) { updateChips() }
        override fun onInputDeviceRemoved(id: Int) { updateChips() }
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        Crash.install(this)
        p = Store.get(this)
        try {
            Shizuku.addRequestPermissionResultListener(permL)
            Shizuku.addBinderReceivedListenerSticky(binderL)
        } catch (_: Throwable) {}
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        try {
            build()
        } catch (e: Throwable) {
            setContentView(ScrollView(this).apply {
                addView(TextView(this@MainActivity).apply {
                    text = android.util.Log.getStackTraceString(e)
                    setPadding(32, 64, 32, 32); textSize = 11f
                })
            })
        }
    }

    private fun immersive(w: android.view.Window) {
        @Suppress("DEPRECATION")
        w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    // ------------------------------------------------------------------ UI
    private fun build() {
        accent = Palette.accent(p)
        window.statusBarColor = T.BG; window.navigationBarColor = T.BG
        if (Build.VERSION.SDK_INT >= 28)
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        immersive(window)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setBackgroundColor(T.BG)
        }
        root.setOnApplyWindowInsetsListener { v, ins ->
            var l = 0; var r = 0
            if (Build.VERSION.SDK_INT >= 28) {
                val cut = ins.displayCutout
                if (cut != null) { l = cut.safeInsetLeft; r = cut.safeInsetRight }
            }
            v.setPadding(l, 0, r, 0); ins
        }

        pageHost = FrameLayout(this)
        pages = arrayOf(homePage(), connectionPage(), settingsPage())
        pages.forEach { pageHost.addView(it, FrameLayout.LayoutParams(-1, -1)); it.visibility = View.GONE }
        pages[0].visibility = View.VISIBLE
        root.addView(pageHost, LinearLayout.LayoutParams(0, -1, 1f))
        root.addView(rail(), LinearLayout.LayoutParams(dp(86), -1).apply { setMargins(0, dp(10), dp(10), dp(10)) })
        setContentView(root)
        tab = 0; styleNav()
        refresh(); updateChips()

        pages[0].apply {
            alpha = 0f; translationX = -dp(18).toFloat()
            animate().alpha(1f).translationX(0f).setDuration(380).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    /** Menu di kanan: kotak hitam panjang ke bawah dengan garis tepi putih tipis. */
    private fun rail(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = rounded(0xFF000000.toInt(), dpf(18f), 0x66FFFFFF, dp(1))
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        val defs = listOf("Mulai Game" to Icons.GAME, "Connection" to Icons.USER, "Pengaturan" to Icons.GEAR)
        val list = ArrayList<LinearLayout>()
        defs.forEachIndexed { i, (name, icon) ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                addView(IconView(this@MainActivity, icon, Color.WHITE, 26))
                addView(txt(this@MainActivity, name, 9.5f, Color.WHITE, true).apply {
                    gravity = Gravity.CENTER; isSingleLine = true; setPadding(0, dp(3), 0, 0)
                })
                setOnClickListener { selectTab(i) }
            }
            list.add(item); box.addView(item, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(4) })
        }
        navItems = list
        // tombol + di bawah Pengaturan: tambah game
        box.addView(txt(this, "+", 34f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = rounded(0xFF111111.toInt(), dpf(14f), 0x66FFFFFF, dp(1))
            setOnClickListener { showAddGame() }; pressFx()
        }, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(2) })
        return box
    }

    private fun styleNav() {
        navItems.forEachIndexed { i, it ->
            val on = i == tab
            it.background = if (on) rounded(0xFF111111.toInt(), dpf(12f), accent, dp(2)) else null
            val col = if (on) accent else Color.WHITE
            (it.getChildAt(0) as IconView).apply { color = col; invalidate() }
            (it.getChildAt(1) as TextView).setTextColor(col)
        }
    }

    private fun selectTab(i: Int) {
        if (i == tab) return
        val old = pages[tab]; val nw = pages[i]
        tab = i; styleNav()
        old.animate().alpha(0f).setDuration(130).withEndAction { old.visibility = View.GONE; old.alpha = 1f }.start()
        nw.visibility = View.VISIBLE; nw.alpha = 0f; nw.translationX = -dp(14).toFloat()
        nw.animate().alpha(1f).translationX(0f).setDuration(260).setStartDelay(90)
            .setInterpolator(DecelerateInterpolator()).start()
        refresh(); updateChips()
    }

    private fun logo(size: Int): View = object : View(this) {
        private val pt = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onMeasure(w: Int, h: Int) { setMeasuredDimension(dp(size), dp(size)) }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val r = w / 2
            pt.style = Paint.Style.STROKE; pt.strokeWidth = w * .09f; pt.color = accent
            c.drawCircle(r, r, r * .88f, pt)
            pt.style = Paint.Style.FILL; pt.textAlign = Paint.Align.CENTER; pt.typeface = Typeface.DEFAULT_BOLD
            pt.textSize = w * .56f
            c.drawText("S", r, r - (pt.ascent() + pt.descent()) / 2, pt)
        }
    }

    private fun statusChip(icon: Int): TextView {
        val tv = txt(this, "Tidak tersambung", 12f, T.SUB, true).apply {
            isSingleLine = true; gravity = Gravity.CENTER_VERTICAL
        }
        return tv
    }

    private fun chipBox(icon: Int, tv: TextView): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = rounded(T.SURF, dpf(20f), T.LINE, dp(1))
        setPadding(dp(14), dp(8), dp(16), dp(8))
        addView(IconView(this@MainActivity, icon, T.SUB, 20).apply { tag = "ic" })
        addView(tv.apply { setPadding(dp(8), 0, 0, 0) })
    }

    // ---- Halaman 1: Mulai Game
    private lateinit var gamesRow: LinearLayout
    private lateinit var emptyTv: TextView

    private fun homePage(): View {
        val page = FrameLayout(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(14), dp(24), dp(8))
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(logo(46))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
        titles.addView(txt(this, "SAAN MOUSE PRO", 18f, T.TEXT, true).apply { letterSpacing = .1f })
        titles.addView(txt(this, "Keyboard & mouse mapper", 12f, T.SUB))
        head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        mouseChip = statusChip(Icons.MOUSE); kbChip = statusChip(Icons.KEYMAP)
        head.addView(chipBox(Icons.MOUSE, mouseChip!!))
        head.addView(chipBox(Icons.KEYMAP, kbChip!!), LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(10) })
        col.addView(head, LinearLayout.LayoutParams(-1, -2))

        val center = FrameLayout(this)
        emptyTv = txt(this, "Belum ada game.\nTekan tombol + di menu kanan lalu pilih game yang ingin dimainkan.", 14f, T.SUB)
            .apply { gravity = Gravity.CENTER }
        center.addView(emptyTv, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        gamesRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        center.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(gamesRow, FrameLayout.LayoutParams(-2, -1))
            isFillViewport = true
        }, FrameLayout.LayoutParams(-1, -1))
        col.addView(center, LinearLayout.LayoutParams(-1, 0, 1f))
        page.addView(col, FrameLayout.LayoutParams(-1, -1))
        renderGames()
        return page
    }

    private fun renderGames() {
        gamesRow.removeAllViews()
        emptyTv.visibility = if (p.games.isEmpty()) View.VISIBLE else View.GONE
        for (pkg in p.games.toList()) {
            val pm = packageManager
            val name = try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { null }
            val icon = try { pm.getApplicationIcon(pkg) } catch (e: Exception) { null }
            if (name == null) continue
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setOnLongClickListener { confirmRemove(pkg, name); true }
            }
            val iconBox = FrameLayout(this)
            iconBox.addView(ImageView(this).apply { setImageDrawable(icon); setOnClickListener { startGame(pkg) } },
                FrameLayout.LayoutParams(dp(92), dp(92), Gravity.CENTER))
            iconBox.addView(TextView(this).apply {
                text = "✕"; textSize = 14f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE); background = rounded(0xFF000000.toInt(), dpf(4f), 0xCCFFFFFF.toInt(), dp(1))
                setOnClickListener { confirmRemove(pkg, name) }; pressFx()
            }, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP or Gravity.END))
            card.addView(iconBox, LinearLayout.LayoutParams(dp(130), dp(100)))
            card.addView(txt(this, name, 16f, T.TEXT, true).apply {
                gravity = Gravity.CENTER; isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            card.addView(txt(this, "Mulai Game", 14f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = rounded(accent, dpf(22f))
                setOnClickListener { startGame(pkg) }; pressFx()
            }, LinearLayout.LayoutParams(dp(160), dp(44)).apply { topMargin = dp(12) })
            gamesRow.addView(card, LinearLayout.LayoutParams(dp(190), -2).apply { setMargins(dp(8), 0, dp(8), 0) })
            card.alpha = 0f; card.scaleX = .9f; card.scaleY = .9f
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(320).start()
        }
    }

    private fun confirmRemove(pkg: String, name: String) {
        AlertDialog.Builder(this).setTitle(tr("Hapus game?"))
            .setMessage("$name akan dihapus dari daftar (aplikasinya tidak ikut terhapus).")
            .setPositiveButton(tr("Hapus")) { _, _ -> p.games.remove(pkg); Store.save(this); renderGames() }
            .setNegativeButton(tr("Batal"), null).show()
    }

    private fun showAddGame() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val known = setOf("com.dts.freefireth", "com.dts.freefiremax", "com.tencent.ig", "com.pubg.imobile", "com.pubg.krmobile",
            "com.vng.pubgmobile", "com.activision.callofduty.shooter", "com.mobile.legends", "com.garena.game.codm",
            "com.miHoYo.GenshinImpact", "com.supercell.clashofclans", "com.supercell.brawlstars", "com.roblox.client",
            "com.mojang.minecraftpe", "com.epicgames.fortnite", "com.garena.game.kgid", "com.levelinfinite.sgameGlobal")
        fun isGame(pkg: String): Boolean = pkg in known || try {
            val ai = pm.getApplicationInfo(pkg, 0)
            @Suppress("DEPRECATION")
            (ai.category == android.content.pm.ApplicationInfo.CATEGORY_GAME) || (ai.flags and android.content.pm.ApplicationInfo.FLAG_IS_GAME) != 0
        } catch (e: Throwable) { false }
        val gameSet = HashSet<String>()
        val all = pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != packageName && it.first !in p.games }
            .onEach { if (isGame(it.first)) gameSet.add(it.first) }
            .sortedWith(compareByDescending<Pair<String, String>> { it.first in gameSet }.thenBy { it.second.lowercase() })
        val shown = ArrayList(all)
        val dlg = Dialog(this)
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(16))
            background = rounded(0xFF000000.toInt(), dpf(4f), 0x88FFFFFF.toInt(), dp(1))
        }
        box.addView(txt(this, "PILIH GAME", 12f, accent, true).apply { letterSpacing = .14f })
        if (gameSet.isNotEmpty()) {
            box.addView(actionButton(this, "Tambah semua game terdeteksi (${gameSet.size})", accent, true) {
                p.games.addAll(gameSet); Store.save(this); renderGames(); dlg.dismiss()
            }, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(8) })
        }
        val search = textField(this, "Cari aplikasi…", "")
        box.addView(search, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(8) })
        val lv = ListView(this).apply { divider = null; setBackgroundColor(Color.TRANSPARENT) }
        val ad = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, cv: View?, parent: ViewGroup?): View {
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(6), dp(8), dp(6), dp(8))
                }
                val (pkg, name) = shown[i]
                row.addView(ImageView(this@MainActivity).apply {
                    try { setImageDrawable(pm.getApplicationIcon(pkg)) } catch (e: Exception) {}
                }, LinearLayout.LayoutParams(dp(38), dp(38)))
                row.addView(txt(this@MainActivity, name, 15f, T.TEXT).apply { setPadding(dp(14), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
                if (pkg in gameSet) row.addView(txt(this@MainActivity, "GAME", 10f, accent, true))
                return row
            }
        }
        lv.adapter = ad
        lv.setOnItemClickListener { _, _, i, _ ->
            p.games.add(shown[i].first); Store.save(this); renderGames(); dlg.dismiss()
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                val q = s.toString().trim().lowercase()
                shown.clear(); shown.addAll(all.filter { it.second.lowercase().contains(q) }); ad.notifyDataSetChanged()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        box.addView(lv, LinearLayout.LayoutParams(-1, 0, 1f))
        box.addView(actionButton(this, "Tutup", accent, false) { dlg.dismiss() },
            LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(8) })
        dlg.setContentView(box)
        dlg.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(dp(440), (resources.displayMetrics.heightPixels * .9f).toInt())
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dlg.show()
        dlg.window?.let { immersive(it) }
    }

    private fun startGame(pkg: String) {
        if (!Settings.canDrawOverlays(this)) {
            toast("Izinkan Overlay dulu")
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (!Svc.ready()) {
            try {
                if (!Shizuku.pingBinder()) toast("Jalankan aplikasi Shizuku dulu")
                else Shizuku.requestPermission(1)
            } catch (e: Throwable) { toast("Shizuku tidak tersedia") }
            selectTab(1)
            return
        }
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch == null) { toast("Game tidak ditemukan"); return }
        try {
            startForegroundService(Intent(this, OverlayService::class.java)
                .setAction(OverlayService.ACT_GAME).putExtra("pkg", pkg))
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launch)
        } catch (e: Throwable) { toast("Gagal memulai: ${e.message}") }
    }

    // ---- Halaman 2: Akun Saya
    private fun scrollPage(inner: LinearLayout): View = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false; addView(inner)
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(14), dp(18), dp(16))
        background = rounded(T.SURF, dpf(20f), T.LINE, dp(1))
    }

    private var shizukuTv: TextView? = null
    private var wifiTv: TextView? = null
    private var rootTv: TextView? = null
    @Volatile private var rootState = "belum dicek"

    private fun dotRow(title: String): Pair<LinearLayout, TextView> {
        val box = card()
        box.addView(txt(this, title, 11f, accent, true).apply { letterSpacing = .14f })
        val tv = txt(this, "", 14f, T.TEXT).apply { setPadding(0, dp(8), 0, dp(6)); setLineSpacing(0f, 1.15f) }
        box.addView(tv)
        return box to tv
    }

    private fun connectionPage(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(dp(24), dp(20), dp(24), dp(20))
        }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Shizuku
        val (shBox, shTv) = dotRow("KONEKSI SHIZUKU"); shizukuTv = shTv
        val b1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        b1.addView(actionButton(this, "Izinkan Shizuku", accent, true) {
            try {
                if (!Shizuku.pingBinder()) toast("Jalankan aplikasi Shizuku dulu")
                else Shizuku.requestPermission(1)
            } catch (e: Throwable) { toast("Shizuku tidak tersedia") }
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        b1.addView(actionButton(this, "Buka Shizuku", accent, false) {
            val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (i != null) startActivity(i) else toast("Aplikasi Shizuku belum terpasang")
        }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { leftMargin = dp(10) })
        shBox.addView(b1)
        left.addView(shBox)

        // Wireless debugging (tampilan seperti halaman Aktivasi Shizuku)
        val wBox = card()
        wifiTv = null
        wBox.addView(txt(this, "Mulai via Wireless Debugging", 19f, T.TEXT, true).apply { setPadding(0, dp(2), 0, dp(12)) })
        wBox.addView(txt(this, "Pada Android 11 atau lebih baru, Anda dapat mengaktifkan Wireless debugging dan memulai langsung dari perangkat Anda, tanpa terhubung komputer.",
            14f, T.SUB).apply { setLineSpacing(0f, 1.15f); setPadding(0, 0, 0, dp(14)) })
        wBox.addView(txt(this, "Silakan lihat panduan langkah demi langkah terlebih dahulu.",
            14f, T.SUB).apply { setPadding(0, 0, 0, dp(16)) })
        fun pill(label: String, onClick: () -> Unit) {
            wBox.addView(TextView(this).apply {
                text = label; textSize = 15f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xFF000000.toInt()); setPadding(dp(26), 0, dp(26), 0)
                background = rounded(accent, dpf(30f), accent, 0)
                setOnClickListener { onClick() }; pressFx()
            }, LinearLayout.LayoutParams(-2, dp(48)).apply { bottomMargin = dp(10) })
        }
        pill("↗  Instruksi") {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/guide/setup/#start-via-wireless-debugging")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e: Throwable) { toast("Tidak bisa membuka link") }
        }
        pill("⛓  Pairing") {
            toast("Aktifkan Wireless debugging → Pasangkan perangkat dengan kode pairing")
            try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            catch (e: Throwable) { toast("Tidak bisa membuka Opsi pengembang") }
        }
        pill("▶  Start") {
            val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (i != null) startActivity(i) else toast("Aplikasi Shizuku belum terpasang")
        }
        left.addView(wBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })

        // Root
        val (rBox, rTv) = dotRow("IZIN ROOT"); rootTv = rTv
        rBox.addView(txt(this, "Kalau HP kamu di-root, Shizuku bisa dijalankan langsung dengan root (buka Shizuku → Mulai).",
            11f, T.SUB).apply { setPadding(0, 0, 0, dp(8)) })
        rBox.addView(actionButton(this, "Cek izin root", accent, true) {
            rootState = "memeriksa…"; refresh()
            Thread {
                rootState = try {
                    val pr = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
                    val out = pr.inputStream.bufferedReader().readText()
                    pr.waitFor()
                    if (out.contains("uid=0")) "tersedia ✓" else "ditolak"
                } catch (e: Throwable) { "tidak tersedia" }
                runOnUiThread { refresh() }
            }.start()
        }, LinearLayout.LayoutParams(-1, dp(44)))
        right.addView(rBox)

        // Overlay & layanan
        val ov = card()
        ov.addView(txt(this, "IZIN & LAYANAN", 11f, accent, true).apply { letterSpacing = .14f })
        statusTv = txt(this, "", 14f, T.TEXT).apply { setPadding(0, dp(8), 0, dp(6)); setLineSpacing(0f, 1.15f) }
        ov.addView(statusTv)
        ov.addView(actionButton(this, "Izinkan Overlay", accent, true) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }, LinearLayout.LayoutParams(-1, dp(44)))
        svcTv = txt(this, "", 14f, T.TEXT).apply { setPadding(0, dp(12), 0, dp(6)) }
        ov.addView(svcTv)
        ov.addView(actionButton(this, "Hentikan layanan Saan", accent, false, danger = true) {
            stopService(Intent(this, OverlayService::class.java)); refresh()
        }, LinearLayout.LayoutParams(-1, dp(44)))
        crashTv = txt(this, "", 10f, T.SUB).apply { setPadding(0, dp(14), 0, dp(6)) }
        ov.addView(crashTv)
        crashBtns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        crashBtns.addView(actionButton(this, "Salin log", accent, false) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("log", Crash.read(this) ?: ""))
            toast("Log disalin")
        }, LinearLayout.LayoutParams(0, dp(40), 1f))
        crashBtns.addView(actionButton(this, "Hapus log", accent, false) { Crash.clear(this); refresh() },
            LinearLayout.LayoutParams(0, dp(40), 1f).apply { leftMargin = dp(10) })
        ov.addView(crashBtns)
        right.addView(ov, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })

        root.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(right, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(16) })
        return scrollPage(root)
    }

    // ---- Halaman 3: Pengaturan
    private var timeTv: TextView? = null
    private val tick = object : Runnable {
        override fun run() {
            timeTv?.text = tr("Sesi ini") + "   " + fmtTime(OverlayService.sessionMs()) + "\n" +
                tr("Total") + "   " + fmtTime(OverlayService.totalMs(p))
            timeTv?.postDelayed(this, 1000)
        }
    }

    private fun fmtTime(ms: Long): String {
        val s = ms / 1000
        return "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60)
    }

    private fun link(label: String, value: String, url: String): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, dp(10))
        addView(txt(this@MainActivity, label, 12f, T.SUB))
        addView(txt(this@MainActivity, value, 15f, accent, true).apply {
            paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
        })
        isClickable = true; pressFx()
        setOnClickListener {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e: Throwable) { toast("Gagal: " + (e.message ?: "tidak bisa membuka link")) }
        }
    }

    private fun settingsPage(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(dp(24), dp(20), dp(24), dp(20))
        }
        fun save() = Store.save(this)
        val a = card()
        a.addView(txt(this, "WAKTU BERMAIN", 11f, accent, true).apply { letterSpacing = .14f })
        timeTv = txt(this, "", 17f, T.TEXT, true).apply { setPadding(0, dp(8), 0, dp(4)); setLineSpacing(0f, 1.15f) }
        a.addView(timeTv)
        a.addView(txt(this, "BAHASA", 11f, accent, true).apply { letterSpacing = .14f; setPadding(0, dp(16), 0, dp(6)) })
        a.addView(chipRow(this, accent, listOf("Indonesia", "English"), p.lang) { i ->
            if (i != p.lang) {
                p.lang = i; Lang.en = i == 1; save(); recreate()
            }
        })
        a.addView(View(this).apply { setBackgroundColor(T.LINE) },
            LinearLayout.LayoutParams(-1, 1).apply { topMargin = dp(14) })
        a.addView(txt(this, "Developer", 12f, T.SUB).apply { setPadding(0, dp(10), 0, 0) })
        a.addView(txt(this, "Saan", 15f, T.TEXT, true).apply { setPadding(0, 0, 0, dp(4)) })
        a.addView(link("Saluran WhatsApp", "Saluran WhatsApp Saan",
            "https://whatsapp.com/channel/0029Vb9WU9tFi8xVgKMvAV1s"))
        a.addView(link("TikTok", "tiktok.com/@saaaan__01", "https://www.tiktok.com/@saaaan__01"))

        val b = card()
        b.addView(txt(this, "DI DALAM GAME", 11f, accent, true).apply { letterSpacing = .14f })
        b.addView(txt(this, "Overlay keyboard, sensitivitas, FPS, dan lainnya diatur langsung di dalam game: ketuk bola S.",
            12f, T.SUB).apply { setPadding(0, dp(10), 0, 0) })
        b.addView(txt(this, "Tips: bawaan tombol ` (di bawah Esc) = buka/tutup menu Saan, Alt kiri = mode kursor. Semua tombol ini bisa diganti di Keymap → CAM.",
            12f, T.SUB).apply { setPadding(0, dp(14), 0, 0) })
        root.addView(a, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(16) })
        return scrollPage(root)
    }

    // ------------------------------------------------------------------ status
    private fun toast(t: String) = Toast.makeText(this, tr(t), Toast.LENGTH_SHORT).show()

    private fun refresh() {
        val st = statusTv ?: return
        val sh = try {
            when {
                !Shizuku.pingBinder() -> "belum berjalan"
                !Svc.ready() -> "belum diizinkan"
                Svc.service != null -> "terhubung ✓"
                else -> "menghubungkan…"
            }
        } catch (_: Throwable) { "tidak tersedia" }
        val ov = if (Settings.canDrawOverlays(this)) "aktif ✓" else "belum aktif"
        st.text = "Overlay: ${tr(ov)}"
        val adbOn = try { Settings.Global.getInt(contentResolver, "adb_enabled", 0) == 1 } catch (_: Throwable) { false }
        val wifiOn = try { Settings.Global.getInt(contentResolver, "adb_wifi_enabled", 0) == 1 } catch (_: Throwable) { false }
        shizukuTv?.text = "Shizuku: ${tr(sh)}"
        wifiTv?.text = "Wireless debugging: " + tr(if (wifiOn) "aktif ✓" else "belum aktif") +
            "\nUSB debugging: " + tr(if (adbOn) "aktif ✓" else "belum aktif")
        rootTv?.text = "Root: " + tr(rootState)
        svcTv?.text = tr("Layanan Saan: ") + tr(if (OverlayService.instance != null) "berjalan ✓" else "berhenti")
        val log = Crash.read(this)
        crashTv?.text = if (log == null) tr("Log kesalahan: tidak ada") else tr("LOG KESALAHAN TERAKHIR:\n") + log.take(1200)
        if (::crashBtns.isInitialized) crashBtns.visibility = if (log == null) View.GONE else View.VISIBLE
    }

    private fun updateChips() {
        var mouse = false; var kb = false
        try {
            for (id in InputDevice_ids()) {
                val d = android.view.InputDevice.getDevice(id) ?: continue
                if (d.isVirtual) continue
                val s = d.sources
                if (s and android.view.InputDevice.SOURCE_MOUSE == android.view.InputDevice.SOURCE_MOUSE) mouse = true
                if (s and android.view.InputDevice.SOURCE_KEYBOARD == android.view.InputDevice.SOURCE_KEYBOARD &&
                    d.keyboardType == android.view.InputDevice.KEYBOARD_TYPE_ALPHABETIC) kb = true
            }
        } catch (_: Throwable) {}
        fun set(tv: TextView?, on: Boolean) {
            tv ?: return
            tv.text = tr(if (on) "Tersambung" else "Tidak tersambung")
            tv.setTextColor(if (on) accent else T.SUB)
            ((tv.parent as? LinearLayout)?.findViewWithTag<IconView>("ic"))?.let { it.color = if (on) accent else T.SUB; it.invalidate() }
        }
        set(mouseChip, mouse); set(kbChip, kb)
    }

    @Suppress("FunctionName")
    private fun InputDevice_ids(): IntArray = android.view.InputDevice.getDeviceIds()

    override fun onResume() {
        super.onResume()
        OverlayService.instance?.setMode(0)
        try {
            (getSystemService(Context.INPUT_SERVICE) as InputManager).registerInputDeviceListener(inputL, null)
        } catch (_: Throwable) {}
        try { Svc.onChange = { runOnUiThread { refresh() } }; Svc.bind(this) } catch (_: Throwable) {}
        if (Palette.accent(p) != accent) { build(); return }
        refresh(); updateChips()
        timeTv?.removeCallbacks(tick); timeTv?.post(tick)
    }

    override fun onPause() {
        timeTv?.removeCallbacks(tick)
        try { (getSystemService(Context.INPUT_SERVICE) as InputManager).unregisterInputDeviceListener(inputL) } catch (_: Throwable) {}
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive(window)
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(permL)
            Shizuku.removeBinderReceivedListener(binderL)
        } catch (_: Throwable) {}
        super.onDestroy()
    }
}
