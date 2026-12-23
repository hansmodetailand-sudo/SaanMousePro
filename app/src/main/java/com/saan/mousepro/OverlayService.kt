package com.saan.mousepro

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.*
import android.view.WindowManager.LayoutParams as WL
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class OverlayService : Service(), Host {
    companion object {
        @Volatile var instance: OverlayService? = null
        const val ACT_STOP = "com.saan.mousepro.STOP"
        const val ACT_GAME = "com.saan.mousepro.GAME"
        @Volatile var gamePkg: String? = null
        @Volatile var sessionStart = 0L
        @Volatile var liveSince = 0L

        /** Lama layanan berjalan sejak dinyalakan (ms). */
        fun sessionMs(): Long = if (instance != null && sessionStart > 0)
            android.os.SystemClock.elapsedRealtime() - sessionStart else 0L
        /** Total waktu bermain tersimpan + sesi yang sedang berjalan. */
        fun totalMs(p: Profile): Long = p.playMs + if (instance != null && liveSince > 0)
            android.os.SystemClock.elapsedRealtime() - liveSince else 0L
    }

    private lateinit var wm: WindowManager
    private lateinit var p: Profile
    private lateinit var eng: Engine
    private lateinit var root: Capture
    private lateinit var kb: KbMouseView
    private lateinit var cross: CrosshairView
    private lateinit var cursor: CursorView
    private lateinit var uiCursor: CursorView
    private var vx = 0f; private var vy = 0f
    private var vDown = false; private var vDownTime = 0L; private var vLast = 0
    private lateinit var fpsV: FpsView
    private lateinit var uiLayer: FrameLayout
    private lateinit var scrim: View
    private lateinit var ball: TextView
    private lateinit var rp: WL
    private lateinit var fp: WL
    private lateinit var orient: View
    private lateinit var op: WL
    private var opening = false
    private var recorder: Recorder? = null
    private lateinit var recInd: TextView
    private lateinit var notif: Notification
    private var recSettings: List<Any> = emptyList()
    @Volatile private var releasing = false
    private var wd: Thread? = null
    @Volatile private var beat = 0L
    private val crumbs = java.util.ArrayDeque<String>()
    private var radial: RadialMenu? = null
    private var panel: SidePanel? = null
    private var panelKind = -1
    private var editor: EditorLayer? = null
    private var pickHidden = false
    private val ui = Handler(Looper.getMainLooper())

    /** 0 = diam (sentuhan lewat), 1 = game (mouse ditangkap), 2 = menu/pengaturan */
    var mode = -1; private set

    private fun dp(v: Int) = (v * resources.displayMetrics.density + .5f).toInt()

    // ------------------------------------------------------------------ Host
    override fun prof(): Profile = p
    override fun engine(): Engine = eng
    override fun ctx(): Context = this
    override fun accent(): Int = Palette.accent(p)
    override fun save() { Store.save(this) }
    override fun toast(s: String) { Toast.makeText(this, tr(s), Toast.LENGTH_SHORT).show() }
    override fun applyScreen() { updateScreen() }

    override fun refreshViews() {
        cross.invalidate(); cursor.invalidate(); if (::uiCursor.isInitialized) uiCursor.invalidate()
        fpsV.configure(p.fpsOn, p.fpsFake)
        placeFps()
        layoutKb()
        styleBall()
    }

    /** FPS menempel di pojok layar HP. */
    private fun placeFps() {
        if (!::fpsV.isInitialized) return
        val lp = fpsV.layoutParams as FrameLayout.LayoutParams
        val m = dp(2)
        lp.gravity = Gravity.BOTTOM or Gravity.START
        val free = (eng.sw - dp(60) - 2 * m).coerceAtLeast(0)
        lp.setMargins(m + (p.fpsX * free).toInt(), m, m, m)
        fpsV.layoutParams = lp
    }

    private fun crumb(s: String) {
        synchronized(crumbs) {
            crumbs.addLast(android.os.SystemClock.uptimeMillis().toString() + " " + s)
            while (crumbs.size > 25) crumbs.removeFirst()
        }
    }

    /** Pengawas: kalau thread utama macet >2,5 detik, tulis jejaknya ke log (Akun Saya). */
    private fun startWatchdog() {
        beat = android.os.SystemClock.uptimeMillis()
        val main = Looper.getMainLooper().thread
        wd = Thread {
            var reported = false
            try {
                while (!Thread.currentThread().isInterrupted) {
                    ui.post { beat = android.os.SystemClock.uptimeMillis() }
                    Thread.sleep(700)
                    val lag = android.os.SystemClock.uptimeMillis() - beat
                    if (lag > 2500 && !reported) {
                        reported = true
                        val sb = StringBuilder("MACET ${lag} ms (mode=$mode)\n")
                        synchronized(crumbs) { crumbs.forEach { sb.append(it).append('\n') } }
                        sb.append("--- thread utama ---\n")
                        main.stackTrace.take(25).forEach { sb.append("  at ").append(it).append('\n') }
                        Crash.text(this@OverlayService, sb.toString())
                    } else if (lag < 1000) reported = false
                }
            } catch (_: InterruptedException) {}
        }.apply { isDaemon = true; start() }
    }

    private fun commitPlay() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (liveSince > 0) { p.playMs += now - liveSince; liveSince = now; Store.save(this) }
    }

    /** Ukuran, posisi, warna, dan bentuk overlay keyboard sesuai Profile. */
    private fun layoutKb() {
        if (!::kb.isInitialized) return
        kb.apply()
        if (p.kbStyle == 0 || pickHidden) { kb.visibility = View.GONE; return }
        val base = when (p.kbStyle) { 1 -> 560; 2 -> 420; else -> 250 }
        val wpx = (dp(base) * p.kbScale).toInt().coerceAtLeast(dp(60))
        val hpx = (wpx / kb.aspect()).toInt().coerceAtLeast(dp(30))
        val lp = kb.layoutParams as FrameLayout.LayoutParams
        lp.width = wpx; lp.height = hpx; lp.gravity = Gravity.TOP or Gravity.START
        lp.leftMargin = (p.kbX * eng.sw - wpx / 2f).toInt()
        lp.topMargin = (p.kbY * eng.sh - hpx / 2f).toInt()
        kb.layoutParams = lp
        kb.alpha = p.kbAlpha
        kb.visibility = View.VISIBLE
    }

    override fun reopenPanel() { if (panelKind > 0) openPanel(panelKind, false) }

    override fun hideKeyboard(v: View) {
        try {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
        } catch (_: Throwable) {}
        v.clearFocus(); root.requestFocus()
    }

    override fun pickPointerImage() {
        pickHidden = true
        root.visibility = View.INVISIBLE
        applyFlags()
        Bus.pickDone = {
            Bus.pickDone = null
            pickHidden = false
            root.visibility = View.VISIBLE
            applyFlags(); refreshViews(); reopenPanel()
        }
        try {
            startActivity(Intent(this, PickImageActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Throwable) { Bus.pickDone?.invoke(); toast("Tidak bisa membuka pemilih gambar") }
    }

    // ------------------------------------------------------------------ tangkap input
    inner class Capture(c: Context) : FrameLayout(c) {
        private var last = 0
        init { isFocusable = true; isFocusableInTouchMode = true }

        override fun onPointerCaptureChange(hasCapture: Boolean) {
            super.onPointerCaptureChange(hasCapture)
            // terima tiap laporan mouse langsung, tidak ditumpuk per frame layar (penyebab gerakan tersendat)
            if (hasCapture && Build.VERSION.SDK_INT >= 30) requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_TRACKBALL)
            // tangkapan mouse hilang sendiri (mis. jendela game merebut fokus) -> ambil lagi supaya kursor HP tidak muncul
            if (!hasCapture && mode != 0 && !releasing) postDelayed({ if (mode != 0 && !releasing) requestPointerCapture() }, 120)
        }

        override fun onKeyDown(k: Int, e: KeyEvent): Boolean {
            if (opening) return true
            if (k == p.kMenu && !(mode == 2 && editor?.isListening() == true)) {
                if (mode == 1) openUi() else if (mode == 2) setMode(1)
                return true
            }
            if (mode == 2) {
                val cap = Bus.keyCapture
                if (cap != null) { Bus.keyCapture = null; if (k != KeyEvent.KEYCODE_ESCAPE) cap(k) else reopenPanel(); return true }
                if (k == KeyEvent.KEYCODE_ESCAPE) { backUi(); return true }
                editor?.onKey(k); return true
            }
            if (mode == 1 && e.repeatCount == 0) {
                if (p.kRefresh >= 0 && k == p.kRefresh) { refreshDown(); return true }
                if (p.kRecord >= 0 && k == p.kRecord) { if (recState() == 1) stopRecord() else startRecord(); return true }
                if (k == p.kCursor) { eng.toggleCursor(); return true }
                eng.key(k, true)
            }
            return true
        }

        override fun onKeyUp(k: Int, e: KeyEvent): Boolean {
            if (mode == 1 && p.kRefresh >= 0 && k == p.kRefresh) { refreshUp(); return true }
            if (p.kRecord >= 0 && k == p.kRecord) return true
            if (mode == 1 && k != p.kCursor) eng.key(k, false)
            return true
        }

        override fun onWindowFocusChanged(hasFocus: Boolean) {
            super.onWindowFocusChanged(hasFocus)
            if (hasFocus && mode != 0) postDelayed({ if (mode != 0) requestPointerCapture() }, 150)
        }

        override fun onCapturedPointerEvent(e: MotionEvent): Boolean {
            if (mode == 0) return false
            if (opening) return true
            if (mode == 2) { menuPointer(e); return true }
            if (e.actionMasked == MotionEvent.ACTION_SCROLL) {
                val c = if (e.getAxisValue(MotionEvent.AXIS_VSCROLL) > 0) M_WUP else M_WDN
                eng.key(c, true); eng.key(c, false)
            } else if (isMotion(e)) {
                var dx = e.x; var dy = e.y
                for (i in 0 until e.historySize) { dx += e.getHistoricalX(i); dy += e.getHistoricalY(i) }
                if (dx != 0f || dy != 0f) when (p.mouseRot) {
                    1 -> eng.mouseMove(-dy, dx)
                    2 -> eng.mouseMove(-dx, -dy)
                    3 -> eng.mouseMove(dy, -dx)
                    else -> eng.mouseMove(dx, dy)
                }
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

    /** Saat tombol mouse ditekan/dilepas, Android mengulang delta yang sama di beberapa event.
     *  Hanya event gerak yang dihitung, supaya bidikan tidak meloncat ketika menembak. */
    private fun isMotion(e: MotionEvent) =
        e.actionMasked == MotionEvent.ACTION_MOVE || e.actionMasked == MotionEvent.ACTION_HOVER_MOVE

    override fun onBind(i: Intent?): IBinder? = null

    // ------------------------------------------------------------------ siklus hidup
    override fun onCreate() {
        super.onCreate()
        Crash.install(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("s", "Saan Mouse Pro", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0,
            Intent(this, OverlayService::class.java).setAction(ACT_STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "s").setContentTitle("Saan Mouse Pro aktif")
            .setContentText("Ketuk Berhenti untuk menutup layanan")
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_delete), "Berhenti", stop).build())
            .build()
        notif = n
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(1, n, 0x40000000) // FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        else startForeground(1, n)

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        p = Store.get(this)
        eng = Engine(this, p)
        Svc.onChange = { updateScreen() }
        Svc.bind(this)

        root = Capture(this)
        kb = KbMouseView(this, p).apply { visibility = View.GONE }
        root.addView(kb, FrameLayout.LayoutParams(dp(250), dp(165), Gravity.TOP or Gravity.START))
        cross = CrosshairView(this, p); root.addView(cross, FrameLayout.LayoutParams(-1, -1))
        cursor = CursorView(this, p); root.addView(cursor, FrameLayout.LayoutParams(-1, -1))
        fpsV = FpsView(this, p)
        root.addView(fpsV, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
        placeFps()
        recInd = TextView(this).apply {
            text = "● REC 00:00"; textSize = 10f; setTextColor(0xFFFF3B3B.toInt()); typeface = Typeface.DEFAULT_BOLD
            background = rounded(0xFF000000.toInt(), dpf(2f)); setPadding(dp(6), dp(2), dp(6), dp(2)); visibility = View.GONE
        }
        root.addView(recInd, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, dp(2), dp(2), 0) })
        uiLayer = FrameLayout(this).apply { visibility = View.GONE }
        scrim = View(this).apply { setBackgroundColor(0xCC000000.toInt()) }
        setupScrimTouch()
        uiLayer.addView(scrim, FrameLayout.LayoutParams(-1, -1))
        root.addView(uiLayer, FrameLayout.LayoutParams(-1, -1))
        uiCursor = CursorView(this, p); uiCursor.visibility = View.GONE
        root.addView(uiCursor, FrameLayout.LayoutParams(-1, -1))

        eng.listener = { k, d -> kb.post { if (k >= 1000) kb.setMouse(k, d) else kb.setKey(k, d) } }
        eng.moveListener = { x, y -> kb.moveDot(x, y) }
        eng.cursorListener = { x, y, on -> cursor.set(x, y, on) }
        eng.clickGuard = { x, y -> clickOnBall(x, y) }

        rp = WL(-1, -1, WL.TYPE_APPLICATION_OVERLAY, 0, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START; alpha = .8f
        }
        wm.addView(root, rp)
        orient = View(this)
        op = WL(1, 1, WL.TYPE_APPLICATION_OVERLAY,
            WL.FLAG_NOT_FOCUSABLE or WL.FLAG_NOT_TOUCHABLE or WL.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.TOP or Gravity.START }
        try { wm.addView(orient, op) } catch (_: Exception) {}
        buildBall()
        sessionStart = android.os.SystemClock.elapsedRealtime(); liveSince = sessionStart
        ui.postDelayed(object : Runnable { override fun run() { commitPlay(); ui.postDelayed(this, 30000) } }, 30000)
        startWatchdog()
        // penjaga: pastikan tangkapan mouse selalu aktif selama game/menu
        ui.postDelayed(object : Runnable {
            override fun run() {
                if (mode != 0 && !opening && !releasing && !root.hasPointerCapture()) {
                    if (root.hasWindowFocus()) root.requestPointerCapture() else applyFlags()
                }
                ui.postDelayed(this, 500)
            }
        }, 1000)
        updateScreen()
        instance = this
        setMode(0)
        refreshViews()
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        when (i?.action) {
            ACT_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACT_GAME -> {
                i.getStringExtra("pkg")?.let { gamePkg = it }
                ui.postDelayed({ if (mode != 2) setMode(1) }, 1200)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        try { recorder?.stop() } catch (_: Throwable) {}
        commitPlay(); liveSince = 0L; sessionStart = 0L
        instance = null
        wd?.interrupt()
        ui.removeCallbacksAndMessages(null)
        try { eng.releaseAll() } catch (_: Throwable) {}
        Svc.onChange = null
        try { wm.removeView(root) } catch (_: Exception) {}
        try { wm.removeView(ball) } catch (_: Exception) {}
        try { wm.removeView(orient) } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); updateScreen() }

    // ------------------------------------------------------------------ bola S
    private fun buildBall() {
        ball = TextView(this).apply {
            text = "S"; gravity = Gravity.CENTER; textSize = 20f; typeface = Typeface.DEFAULT_BOLD
            elevation = dp(6).toFloat()
        }
        fp = WL(dp(46), dp(46), WL.TYPE_APPLICATION_OVERLAY, WL.FLAG_NOT_FOCUSABLE or WL.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = dp(10); y = dp(70) }
        wm.addView(ball, fp)
        styleBall()

        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        ball.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY; ox = fp.x; oy = fp.y; moved = false
                    ball.animate().scaleX(.92f).scaleY(.92f).setDuration(90).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - sx) > dp(6) || abs(e.rawY - sy) > dp(6)) moved = true
                    if (moved) {
                        fp.x = ox + (e.rawX - sx).toInt(); fp.y = oy + (e.rawY - sy).toInt()
                        try { wm.updateViewLayout(ball, fp) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    ball.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                    if (moved) {
                        // bola tidak bisa dipindah permanen: kembali ke tempat semula
                        val fx = fp.x; val fy = fp.y; val hx = dp(10); val hy = dp(70)
                        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                            duration = 180
                            addUpdateListener {
                                val t = it.animatedValue as Float
                                fp.x = (fx + (hx - fx) * t).toInt(); fp.y = (fy + (hy - fy) * t).toInt()
                                try { wm.updateViewLayout(ball, fp) } catch (_: Exception) {}
                            }
                            start()
                        }
                    }
                    if (e.action == MotionEvent.ACTION_UP && !moved) { crumb("bola diketuk"); ui.post { openUi() } }
                }
            }
            true
        }
    }

    private fun styleBall() {
        if (!::ball.isInitialized) return
        val a = accent()
        ball.background = oval(0xFF000000.toInt(), a, dp(2))
        ball.setTextColor(a)
        ball.alpha = if (mode == 1) 1f else .9f
    }

    // ------------------------------------------------------------------ mode
    private fun applyFlags() {
        var f = WL.FLAG_LAYOUT_IN_SCREEN or WL.FLAG_LAYOUT_NO_LIMITS
        if (pickHidden) f = f or WL.FLAG_NOT_FOCUSABLE or WL.FLAG_NOT_TOUCHABLE
        else {
            if (mode == 0) f = f or WL.FLAG_NOT_FOCUSABLE or WL.FLAG_NOT_TOUCHABLE
            if (mode == 1) f = f or WL.FLAG_NOT_TOUCHABLE
        }
        rp.flags = f
        try { wm.updateViewLayout(root, rp) } catch (_: Exception) {}
    }

    /** Paksa landscape selama game/menu aktif, supaya mouse tidak terbalik. */
    private fun applyOrientation() {
        if (!::op.isInitialized) return
        op.screenOrientation = if (mode == 0) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        try { wm.updateViewLayout(orient, op) } catch (_: Exception) {}
    }

    /** Tahan tombol refresh: kursor mouse muncul (tangkapan dilepas) dan kamera berhenti. */
    private fun refreshDown() {
        eng.pauseCamera()
        eng.setCursorMode(true)   // kursor Saan muncul di tengah; klik kiri = sentuhan jari di game
    }

    /** Lepas tombol refresh: kembali ke mode kamera dari tengah. */
    private fun refreshUp() {
        eng.setCursorMode(false)
        eng.refreshMouse()
        try { root.requestPointerCapture() } catch (_: Throwable) {}
    }

    private fun refreshMouse() {
        eng.refreshMouse()
        // lepas lalu ambil lagi tangkapan mouse dengan cepat; kursor Saan kembali ke tengah
        releasing = true
        try { root.releasePointerCapture() } catch (_: Throwable) {}
        ui.postDelayed({
            releasing = false
            if (mode != 0) { try { root.requestPointerCapture() } catch (_: Throwable) {} }
        }, 40)
    }

    /** Mouse di dalam menu Saan: kursor Saan digerakkan sendiri, klik diteruskan sebagai sentuhan ke menu. */
    private fun menuPointer(e: MotionEvent) {
        val ed = editor
        if (e.actionMasked == MotionEvent.ACTION_SCROLL) {
            val v = e.getAxisValue(MotionEvent.AXIS_VSCROLL)
            if (ed != null && ed.isListening()) { ed.onKey(if (v > 0) M_WUP else M_WDN); return }
            val pp = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE })
            val pc = arrayOf(MotionEvent.PointerCoords().apply { x = vx; y = vy; setAxisValue(MotionEvent.AXIS_VSCROLL, v) })
            val now = SystemClock.uptimeMillis()
            val ev = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, pp, pc, 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_MOUSE, 0)
            try { uiLayer.dispatchGenericMotionEvent(ev) } catch (_: Throwable) {} finally { ev.recycle() }
            return
        }
        var dx = 0f; var dy = 0f
        if (isMotion(e)) {
            dx = e.x; dy = e.y
            for (i in 0 until e.historySize) { dx += e.getHistoricalX(i); dy += e.getHistoricalY(i) }
        }
        val (rx, ry) = when (p.mouseRot) { 1 -> -dy to dx; 2 -> -dx to -dy; 3 -> dy to -dx; else -> dx to dy }
        val k = p.mouseSpeed.coerceAtLeast(.3f)
        vx = (vx + rx * k).coerceIn(0f, root.width.toFloat().coerceAtLeast(1f))
        vy = (vy + ry * k).coerceIn(0f, root.height.toFloat().coerceAtLeast(1f))
        uiCursor.set(vx / root.width.coerceAtLeast(1), vy / root.height.coerceAtLeast(1), true)

        val b = e.buttonState
        val primary = b and MotionEvent.BUTTON_PRIMARY != 0
        val wasPrimary = vLast and MotionEvent.BUTTON_PRIMARY != 0
        // saat editor menunggu tombol: klik mouse dipakai sebagai tombol
        if (ed != null && ed.isListening()) {
            if (primary && !wasPrimary) ed.onKey(M_LEFT)
            else if (b and MotionEvent.BUTTON_SECONDARY != 0 && vLast and MotionEvent.BUTTON_SECONDARY == 0) ed.onKey(M_RIGHT)
            else if (b and MotionEvent.BUTTON_TERTIARY != 0 && vLast and MotionEvent.BUTTON_TERTIARY == 0) ed.onKey(M_MID)
            vLast = b; return
        }
        val now = SystemClock.uptimeMillis()
        if (primary && !wasPrimary) { vDown = true; vDownTime = now; sendTouch(MotionEvent.ACTION_DOWN, now) }
        else if (primary && vDown) sendTouch(MotionEvent.ACTION_MOVE, now)
        else if (!primary && wasPrimary && vDown) { vDown = false; sendTouch(MotionEvent.ACTION_UP, now) }
        vLast = b
    }

    private fun sendTouch(action: Int, now: Long) {
        val ev = MotionEvent.obtain(vDownTime, now, action, vx, vy, 0)
        ev.source = InputDevice.SOURCE_TOUCHSCREEN
        try { uiLayer.dispatchTouchEvent(ev) } catch (_: Throwable) {} finally { ev.recycle() }
    }

    /** Klik kiri mouse di mode kursor tepat di bola S = buka menu. */
    private fun clickOnBall(nx: Float, ny: Float): Boolean {
        if (mode != 1 || !::ball.isInitialized) return false
        val x = nx * eng.sw; val y = ny * eng.sh
        val pad = dp(8)
        if (x >= fp.x - pad && x <= fp.x + fp.width + pad && y >= fp.y - pad && y <= fp.y + fp.height + pad) {
            ui.post { openUi() }
            return true
        }
        return false
    }

    fun setMode(m: Int) {
        if (m == mode) return
        val old = mode
        mode = m
        // lepas semua sentuhan & tangkapan mouse SEBELUM jendela berubah, supaya game tidak menggantung
        eng.live = (m == 1)
        if (m == 1) ui.postDelayed({ if (mode == 1) eng.enterCamera() }, 400)
        if (m == 0) try { root.releasePointerCapture() } catch (_: Throwable) {}
        if (m != 1 && old == 1) try { eng.releaseAll() } catch (_: Throwable) {}
        if (m == 2) {
            // kursor Saan tetap dipakai di menu (mulai dari posisi bola S)
            vx = eng.sw / 2f; vy = eng.sh / 2f
            vDown = false; vLast = 0
            uiCursor.set(vx / eng.sw, vy / eng.sh, true)
            uiCursor.visibility = View.VISIBLE
        } else if (::uiCursor.isInitialized) { uiCursor.visibility = View.GONE }
        applyFlags()
        applyOrientation()
        uiLayer.visibility = if (m == 2) View.VISIBLE else View.GONE
        if (m != 2) clearUi()
        ball.visibility = if (m == 2) View.GONE else View.VISIBLE
        if (m != 2) try { wm.updateViewLayout(ball, fp) } catch (_: Exception) {}
        if (m != 0) {
            root.requestFocus()
            root.postDelayed({ if (mode != 0) root.requestPointerCapture() }, 250)
        }
        refreshViews()
    }

    private fun updateScreen() {
        val m = DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
        eng.sw = max(m.widthPixels, m.heightPixels); eng.sh = min(m.widthPixels, m.heightPixels)
        try { Svc.service?.setScreen(eng.sw, eng.sh) } catch (_: Exception) {}
        layoutKb()
    }

    // ------------------------------------------------------------------ menu / panel / editor
    private fun openUi() {
        if (mode == 2 || opening) return
        opening = true
        crumb("openUi: mulai")
        // 1) lepas semua sentuhan buatan & tangkapan mouse dulu
        try { eng.releaseAll() } catch (_: Throwable) {}
        crumb("openUi: sentuhan dilepas")
        // 2) beri waktu sebentar supaya game menerima 'angkat jari', baru ganti jendela
        ui.postDelayed({
            opening = false
            try {
                setMode(2)
                crumb("openUi: mode 2 aktif")
                makeRadial()
                scrim.alpha = 0f; scrim.animate().alpha(1f).setDuration(220).start()
                crumb("openUi: selesai")
            } catch (e: Throwable) {
                Crash.note(this, "openUi", e)
                toast("Menu gagal dibuka: " + (e.message ?: e.javaClass.simpleName))
                setMode(1)
            }
        }, 120)
    }

    private fun clearUi() {
        uiLayer.removeAllViews(); uiLayer.addView(scrim, FrameLayout.LayoutParams(-1, -1))
        scrim.visibility = View.VISIBLE
        radial = null; panel = null; editor = null; panelKind = -1
    }

    private fun makeRadial() {
        radial?.let { uiLayer.removeView(it) }
        val r = RadialMenu(this, accent(), { onMenuPick(it) }, { setMode(1) }, { quit(it) })
        radial = r
        uiLayer.addView(r, FrameLayout.LayoutParams(-1, -1))
        r.open()
    }

    private fun onMenuPick(i: Int) {
        try {
            if (i == 0) openEditor() else openPanel(i, true)
        } catch (e: Throwable) {
            Crash.note(this, "menu $i", e)
            toast("Gagal membuka menu: " + (e.message ?: e.javaClass.simpleName))
        }
    }

    /** Keluar dari Saan; killGame = matikan juga game yang sedang dimainkan. */
    private fun quit(killGame: Boolean) {
        val pkg = gamePkg
        ui.postDelayed({ stopSelf() }, 3500)
        if (killGame && pkg != null) Svc.shell("am force-stop $pkg") { stopSelf() } else stopSelf()
    }

    private fun openPanel(kind: Int, animate: Boolean) {
        radial?.visibility = View.GONE
        panel?.let { uiLayer.removeView(it) }
        panelKind = kind
        scrim.animate().alpha(if (kind == Panels.OVERLAY) .35f else 1f).setDuration(150).start()
        val w = resources.displayMetrics.widthPixels / 2
        val pn = SidePanel(this, accent(), Panels.title(kind)) { closePanel() }
        Panels.build(kind, this, pn.body)
        uiLayer.addView(pn, FrameLayout.LayoutParams(w, -1, Gravity.END))
        panel = pn
        if (animate) {
            pn.translationX = w.toFloat()
            pn.animate().translationX(0f).setDuration(280).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    // ------------------------------------------------------------------ rekam layar
    override fun recState() = if (recorder?.running == true) 1 else 0

    override fun startRecord() {
        if (recState() == 1) return
        Bus.recResult = { res, data, err -> ui.post { onRecResult(res, data, err) } }
        setMode(0)
        try {
            startActivity(Intent(this, RecordActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("audio", p.recAudio == 1))
        } catch (e: Throwable) { setMode(1); toast("Tidak bisa memulai rekam: " + (e.message ?: "")) }
    }

    private fun onRecResult(res: Int, data: Intent?, err: String?) {
        Bus.recResult = null
        setMode(1)
        if (res != android.app.Activity.RESULT_OK || data == null) { toast(err ?: "Rekam dibatalkan"); return }
        try {
            var type = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (Build.VERSION.SDK_INT >= 34) type = type or 0x40000000
            startForeground(1, notif, type)
            val mpm = getSystemService(android.media.projection.MediaProjectionManager::class.java)
            val mp = mpm.getMediaProjection(res, data)
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
            val r = Recorder(this)
            recorder = r
            r.onFinished = { name -> ui.post {
                recInd.visibility = View.GONE
                toast(if (r.lastError != null) "Rekaman berhenti: ${r.lastError}" else if (name != null) "Rekaman disimpan: $name" else "Rekaman selesai")
            } }
            val ps = p
            Thread {
                val e = r.start(mp, dm.widthPixels, dm.heightPixels, dm.densityDpi, ps.recW, ps.recBitrate, ps.recFps,
                    true, ps.recAudio == 1)
                ui.post {
                    if (e != null) { toast("Gagal merekam: $e"); recorder = null }
                    else { toast(if (r.audioFailed) "Merekam dimulai (tanpa audio: izin/HP tidak mendukung)" else "Merekam dimulai"); startRecTimer() }
                }
            }.start()
        } catch (e: Throwable) {
            Crash.note(this, "rekam", e); toast("Gagal merekam: " + (e.message ?: e.javaClass.simpleName))
        }
    }

    private fun startRecTimer() {
        recInd.visibility = View.VISIBLE
        val t = object : Runnable {
            override fun run() {
                val r = recorder ?: return
                if (!r.running) return
                val s = (System.currentTimeMillis() - r.startedAt) / 1000
                recInd.text = "● REC %02d:%02d".format(s / 60, s % 60)
                ui.postDelayed(this, 1000)
            }
        }
        ui.post(t)
    }

    override fun stopRecord() {
        recorder?.stop()
        toast("Menyimpan rekaman…")
        reopenPanel()
    }

    override fun closePanel() {
        val pn = panel ?: return
        val wasOverlay = panelKind == Panels.OVERLAY
        panel = null; panelKind = -1
        if (wasOverlay) scrim.animate().alpha(1f).setDuration(150).start()
        try {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(pn.windowToken, 0)
        } catch (_: Throwable) {}
        root.requestFocus()
        pn.animate().translationX(pn.width.toFloat()).setDuration(220).withEndAction { uiLayer.removeView(pn) }.start()
        makeRadial()
        save()
    }

    private fun onScrim() {
        if (panel != null) closePanel() else if (radial != null) setMode(1)
    }

    /** Ketuk area kosong = tutup. Saat panel Overlay terbuka, seret area kosong = geser overlay keyboard. */
    private fun setupScrimTouch() {
        var sx = 0f; var sy = 0f; var offX = 0f; var offY = 0f; var drag = false
        scrim.setOnTouchListener { v, e ->
            val dragging = panelKind == Panels.OVERLAY && p.kbStyle != 0
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.x; sy = e.y; drag = false
                    offX = p.kbX * v.width - e.x; offY = p.kbY * v.height - e.y
                }
                MotionEvent.ACTION_MOVE -> if (dragging) {
                    if (!drag && (abs(e.x - sx) > dp(8) || abs(e.y - sy) > dp(8))) drag = true
                    if (drag) {
                        p.kbX = ((e.x + offX) / v.width).coerceIn(0f, 1f)
                        p.kbY = ((e.y + offY) / v.height).coerceIn(0f, 1f)
                        layoutKb()
                    }
                }
                MotionEvent.ACTION_UP -> { if (drag) save() else onScrim(); drag = false }
            }
            true
        }
    }

    private fun openEditor() {
        radial?.let { uiLayer.removeView(it) }; radial = null
        scrim.visibility = View.GONE
        val ed = EditorLayer(this, this) { closeEditor() }
        editor = ed
        uiLayer.addView(ed, FrameLayout.LayoutParams(-1, -1))
        ed.alpha = 0f; ed.animate().alpha(1f).setDuration(220).start()
    }

    private fun closeEditor() {
        editor?.let { uiLayer.removeView(it) }; editor = null
        scrim.visibility = View.VISIBLE
        makeRadial()
    }

    private fun backUi() {
        if (panel != null) closePanel() else if (editor == null) setMode(1)
    }
}
