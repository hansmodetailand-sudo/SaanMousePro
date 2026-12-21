package com.saan.mousepro

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.animation.OvershootInterpolator
import android.widget.*
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private lateinit var p: Profile
    private lateinit var status: TextView
    private val DARK = 0xFF3A3F47.toInt()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private val permL = Shizuku.OnRequestPermissionResultListener { _, _ ->
        runOnUiThread { try { Svc.bind(this); refresh() } catch (_: Throwable) {} }
    }
    private val binderL = Shizuku.OnBinderReceivedListener {
        runOnUiThread { try { Svc.bind(this); refresh() } catch (_: Throwable) {} }
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        try {
            build()
        } catch (e: Throwable) {
            setContentView(ScrollView(this).apply {
                addView(TextView(this@MainActivity).apply {
                    text = android.util.Log.getStackTraceString(e)
                    setPadding(32, 64, 32, 32)
                    textSize = 11f
                })
            })
        }
    }

    private fun build() {
        p = Store.get(this)
        try {
            Shizuku.addRequestPermissionResultListener(permL)
            Shizuku.addBinderReceivedListenerSticky(binderL)
        } catch (_: Throwable) {}
        window.statusBarColor = 0xFFD9DCE0.toInt()
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(28), dp(20), dp(28))
        }
        fun card() = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat(); setColor(0xFFEDEEF0.toInt()); setStroke(dp(1), 0xFFC4C8CE.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        }
        fun btn(t: String, a: () -> Unit) = Button(this).apply {
            text = t; isAllCaps = false; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(DARK) }
            setOnClickListener { try { a() } catch (e: Throwable) { toast("Error: ${e.message}") } }
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) }
        }

        val head = card().apply {
            addView(TextView(this@MainActivity).apply {
                text = "SAAN MOUSE PRO"; textSize = 24f; typeface = Typeface.DEFAULT_BOLD
                letterSpacing = .12f; setTextColor(DARK)
            })
            addView(TextView(this@MainActivity).apply { text = "Keyboard & mouse mapper"; setTextColor(0xFF6B7280.toInt()) })
        }
        status = TextView(this).apply { setTextColor(DARK) }
        val setup = card().apply {
            addView(status)
            addView(btn("Izinkan Shizuku") {
                if (!Shizuku.pingBinder()) toast("Jalankan aplikasi Shizuku dulu")
                else Shizuku.requestPermission(1)
            })
            addView(btn("Izinkan Overlay") {
                                val uri = Uri.parse("package:" + packageName)
                val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                i.data = uri
                startActivity(i)
            })
            addView(btn("MULAI") {
                if (!Settings.canDrawOverlays(this@MainActivity)) toast("Izin overlay belum aktif")
                else if (!Svc.ready()) toast("Shizuku belum aktif/diizinkan")
                else startForegroundService(Intent(this@MainActivity, OverlayService::class.java))
            })
            addView(btn("STOP") { stopService(Intent(this@MainActivity, OverlayService::class.java)) })
        }
        val tweaks = card().apply {
            addView(TextView(this@MainActivity).apply { text = "TWEAKS KAMERA"; typeface = Typeface.DEFAULT_BOLD; setTextColor(DARK) })
            slider(this, "Sensi X", .2f, 3f, p.sensX) { p.sensX = it }
            slider(this, "Sensi Y", .2f, 3f, p.sensY) { p.sensY = it }
            slider(this, "Pengali saat scope", .2f, 1.5f, p.adsMul) { p.adsMul = it }
            slider(this, "Smoothing", 0f, .9f, p.smooth) { p.smooth = it }
            slider(this, "Jangkauan kamera", .05f, .3f, p.camRange) { p.camRange = it }
            slider(this, "Radius analog", .04f, .2f, p.analogR) { p.analogR = it }
            toggle(this, "Balik sumbu Y", p.invertY) { p.invertY = it }
            toggle(this, "Suara keyboard", p.sound) { p.sound = it }
            slider(this, "Volume suara", 0f, 1f, p.soundVol) { p.soundVol = it }
            toggle(this, "Tampilkan overlay keyboard & mouse", p.showOverlay) { p.showOverlay = it }
        }
        listOf(head, setup, tweaks).forEach { root.addView(it) }
        setContentView(ScrollView(this).apply { setBackgroundColor(0xFFD9DCE0.toInt()); addView(root) })

        for (i in 0 until root.childCount) root.getChildAt(i).apply {
            alpha = 0f; translationY = dp(40).toFloat(); scaleX = .94f; scaleY = .94f
            animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(i * 90L).setDuration(380).setInterpolator(OvershootInterpolator(1.0f)).start()
        }
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun slider(parent: LinearLayout, name: String, lo: Float, hi: Float, v: Float, set: (Float) -> Unit) {
        val t = TextView(this).apply { setTextColor(DARK); text = "$name: ${"%.2f".format(v)}"; setPadding(0, dp(8), 0, 0) }
        val sb = SeekBar(this)
        sb.max = 100; sb.progress = ((v - lo) / (hi - lo) * 100).toInt().coerceIn(0, 100)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, pr: Int, u: Boolean) {
                val x = lo + (hi - lo) * pr / 100f; set(x); t.text = "$name: ${"%.2f".format(x)}"
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) { Store.save(this@MainActivity) }
        })
        parent.addView(t); parent.addView(sb)
    }

    private fun toggle(parent: LinearLayout, name: String, v: Boolean, set: (Boolean) -> Unit) {
        val sw = Switch(this)
        sw.text = name; sw.isChecked = v; sw.setTextColor(DARK); sw.setPadding(0, dp(8), 0, 0)
        sw.setOnCheckedChangeListener { _, c -> set(c); Store.save(this@MainActivity) }
        parent.addView(sw)
    }

    private fun refresh() {
        if (!::status.isInitialized) return
        val sh = try {
            when {
                !Shizuku.pingBinder() -> "belum berjalan"
                !Svc.ready() -> "belum diizinkan"
                Svc.service != null -> "terhubung ✓"
                else -> "menghubungkan…"
            }
        } catch (_: Throwable) { "tidak tersedia" }
        val ov = if (Settings.canDrawOverlays(this)) "aktif ✓" else "belum aktif"
        status.text = "Shizuku: " + sh + "\nOverlay: " + ov
    }

    override fun onResume() {
        super.onResume()
        try { Svc.onChange = { runOnUiThread { refresh() } }; Svc.bind(this); refresh() } catch (_: Throwable) {}
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(permL)
            Shizuku.removeBinderReceivedListener(binderL)
        } catch (_: Throwable) {}
        super.onDestroy()
    }
}
