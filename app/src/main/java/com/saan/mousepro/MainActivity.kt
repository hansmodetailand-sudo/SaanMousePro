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
                startActivity(Intent(Settings.ACTION_MANAGE_
