package com.saan.mousepro

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.*
import android.view.WindowManager.LayoutParams as WL
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var p: Profile
    private lateinit var eng: Engine
    private lateinit var root: Capture
    private lateinit var kb: KbMouseView
    private lateinit var editor: EditorView
    private lateinit var dock: LinearLayout
    private lateinit var fab: TextView
    private lateinit var menu: LinearLayout
    private lateinit var rp: WL
    private lateinit var fp: WL
    private var mode = 0

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val DARK = 0xFF3A3F47.toInt()

    inner class Capture(c: Context) : FrameLayout(c) {
        private var last = 0
        init { isFocusable = true; isFocusableInTouchMode = true }

        override fun onKeyDown(k: Int, e: KeyEvent): Boolean {
            if (k == KeyEvent.KEYCODE_GRAVE) { setMode(if (mode == 1) 0 else 1); return true }
            if (mode == 2) { editor.onKey(k); return true }
            if (mode == 1 && e.repeatCount == 0) eng.key(k, true)
            return true
        }
        override fun onKeyUp(k: Int, e: KeyEvent): Boolean { if (mode == 1) eng.key(k, false); return true }

        override fun onCapturedPointerEvent(e: MotionEvent): Boolean {
            if (mode != 1) return false
            if (e.actionMasked == MotionEvent.ACTION_SCROLL) {
                val c = if (e.getAxisValue(MotionEvent.AXIS_VSCROLL) > 0) M_WUP else M_WDN
                eng.key(c, true); eng.key(c, false)
            } else {
                var dx = e.x; var dy = e.y
                for (i in 0 until e.historySize) { dx += e.getHistoricalX(i); dy += e.getHistoricalY(i) }
                if (dx != 0f || dy != 0f) eng.mouseMove(dx, dy)
            }
            val b = e.buttonState
            btn(b, last, MotionEvent.BUTTON_PRIMARY, M_LEFT)
            btn(b, last, MotionEvent.BUTTON_SECONDARY, M_RIGHT)
            btn(b, last, MotionEvent.BUTTON_TERTIARY, M_MID)
            last = b
            return true
        }
        private fun btn(n: Int, o: Int, f: Int, code: Int) {
            val a = n and f; val b = o and f
            if (a != 0 && b == 0) eng.key(code, true) else if (a == 0 && b != 0) eng.key(code, false)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("s", "Saan Mouse Pro", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "s").setContentTitle("Saan Mouse Pro aktif")
            .setSmallIcon(android.R.drawable.ic_menu_edit).build()
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        p = Store.get(this)
        eng = Engine(this, p)
        Svc.onChange = { updateScreen() }
        Svc.bind(this)

        root = Capture(this)
        kb = KbMouseView(this).apply { alpha = .9f; visibility = View.GONE }
        root.addView(kb, FrameLayout.LayoutParams(dp(250), dp(165), Gravity.BOTTOM or Gravity.START)
            .apply { setMargins(dp(12), 0, 0, dp(12)) })
        editor = EditorView(this, p) { Store.save(this) }.apply { visibility = View.GONE }
        editor.onExit = { setMode(0) }
        root.addView(editor, FrameLayout.LayoutParams(-1, -1))
        eng.listener = { k, d -> kb.post { if (k >= 1000) kb.setMouse(k, d) else kb.setKey(k, d) } }
        eng.moveListener = { x, y -> kb.moveDot(x, y) }

        rp = WL(-1, -1, WL.TYPE_APPLICATION_OVERLAY, 0, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START; alpha = .8f
        }
        wm.addView(root, rp)
        buildDock()
        updateScreen()
        setMode(0)
    }

    private fun buildDock() {
        fab = TextView(this).apply {
            text = "S"; gravity = Gravity.CENTER; textSize = 18f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(DARK); elevation = dp(6).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(0xF2EDEEF0.toInt()); setStroke(dp(2), 0xFF9AA0A8.toInt())
            }
        }
        menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat(); setColor(0xF2D9DCE0.toInt()); setStroke(dp(1), 0xFF9AA0A8.toInt())
            }
        }
        fun item(t: String, a: () -> Unit) = TextView(this).apply {
            text = t; textSize = 14f; setTextColor(DARK)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnClickListener { a(); toggleMenu() }
        }
        menu.addView(item("▶  Mode Game  (tombol `)") { setMode(1) })
        menu.addView(item("✎  Edit tombol") { setMode(2) })
        menu.addView(item("＋  Tambah tombol") { setMode(2); editor.addMode() })
        menu.addView(item("●  Rekam makro") { setMode(2); editor.recMode() })
        menu.addView(item("✓  Simpan & selesai") { editor.finish(); Store.save(this); setMode(0) })
        menu.addView(item("⚙  Tweaks") {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        menu.addView(item("⏻  Keluar") { stopSelf() })

        dock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        dock.addView(fab, LinearLayout.LayoutParams(dp(48), dp(48)))
        dock.addView(menu, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
        fp = WL(-2, -2, WL.TYPE_APPLICATION_OVERLAY, WL.FLAG_NOT_FOCUSABLE or WL.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(80) }
        wm.addView(dock, fp)

        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        fab.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = fp.x; oy = fp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - sx) > dp(6) || abs(e.rawY - sy) > dp(6)) moved = true
                    if (moved) { fp.x = ox + (e.rawX - sx).toInt(); fp.y = oy + (e.rawY - sy).toInt(); wm.updateViewLayout(dock, fp) }
                }
                MotionEvent.ACTION_UP -> if (!moved) toggleMenu()
            }
            true
        }
    }

    private fun toggleMenu() {
        if (menu.visibility == View.VISIBLE) {
            menu.animate().alpha(0f).scaleY(.6f).setDuration(150).withEndAction { menu.visibility = View.GONE }.start()
        } else {
            menu.visibility = View.VISIBLE; menu.pivotY = 0f
            menu.alpha = 0f; menu.scaleX = .8f; menu.scaleY = .6f
            menu.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(OvershootInterpolator(1.1f)).start()
        }
    }

    private fun setMode(m: Int) {
        mode = m
        var f = WL.FLAG_LAYOUT_IN_SCREEN or WL.FLAG_LAYOUT_NO_LIMITS
        if (m == 0) f = f or WL.FLAG_NOT_FOCUSABLE or WL.FLAG_NOT_TOUCHABLE
        if (m == 1) f = f or WL.FLAG_NOT_TOUCHABLE
        rp.flags = f
        wm.updateViewLayout(root, rp)
        editor.visibility = if (m == 2) View.VISIBLE else View.GONE
        kb.visibility = if (m == 1 && p.showOverlay) View.VISIBLE else View.GONE
        if (m == 1) {
            root.requestFocus()
            root.postDelayed({ root.requestPointerCapture() }, 250)
        } else { root.releasePointerCapture(); eng.releaseAll() }
        fab.text = when (m) { 1 -> "▶"; 2 -> "✎"; else -> "S" }
    }

    private fun updateScreen() {
        val m = DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
        eng.sw = maxOf(m.widthPixels, m.heightPixels); eng.sh = minOf(m.widthPixels, m.heightPixels)
        try { Svc.service?.setScreen(eng.sw, eng.sh) } catch (_: Exception) {}
    }

    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); updateScreen() }

    override fun onDestroy() {
        eng.releaseAll(); Svc.onChange = null
        try { wm.removeView(root); wm.removeView(dock) } catch (_: Exception) {}
        super.onDestroy()
    }
}
