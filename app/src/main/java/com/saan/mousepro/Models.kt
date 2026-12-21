package com.saan.mousepro

import android.content.Context
import android.view.KeyEvent
import com.google.gson.Gson

const val M_LEFT = 1001; const val M_RIGHT = 1002; const val M_MID = 1003
const val M_WUP = 1004; const val M_WDN = 1005

data class Step(val x: Float, val y: Float, val hold: Long, val delay: Long)

data class KeyMap(
    var key: Int, var type: String,
    var x: Float, var y: Float,
    val macro: MutableList<Step> = mutableListOf()
)

data class Profile(
    var sensX: Float = 1f, var sensY: Float = 1f, var adsMul: Float = 0.7f,
    var smooth: Float = 0.2f, var invertY: Boolean = false,
    var camX: Float = 0.72f, var camY: Float = 0.45f, var camRange: Float = 0.12f,
    var analogX: Float = 0.14f, var analogY: Float = 0.72f, var analogR: Float = 0.08f,
    var sound: Boolean = true, var soundVol: Float = 0.8f, var showOverlay: Boolean = true,
    var mouseSpeed: Float = 1.5f, var cursorSize: Float = 1f, var cursorStyle: Int = 0, var cursorColor: Int = 0xFF1DE9A6.toInt(),
    val keys: MutableList<KeyMap> = defaultKeys()
)

fun defaultKeys() = mutableListOf(
    KeyMap(M_LEFT, "HOLD", .87f, .62f),
    KeyMap(M_RIGHT, "TAP", .80f, .45f),
    KeyMap(62, "TAP", .93f, .82f),
    KeyMap(31, "TAP", .86f, .84f),
    KeyMap(54, "TAP", .78f, .84f),
    KeyMap(46, "TAP", .70f, .80f),
    KeyMap(34, "TAP", .60f, .60f),
    KeyMap(35, "TAP", .66f, .92f),
    KeyMap(8, "TAP", .42f, .92f),
    KeyMap(9, "TAP", .50f, .92f),
    KeyMap(10, "TAP", .58f, .92f),
    KeyMap(61, "TAP", .10f, .12f)
)

fun label(k: Int) = when (k) {
    M_LEFT -> "LMB"; M_RIGHT -> "RMB"; M_MID -> "MMB"; M_WUP -> "WhU"; M_WDN -> "WhD"
    else -> KeyEvent.keyCodeToString(k).removePrefix("KEYCODE_")
}

object Store {
    private var cur: Profile? = null
    fun get(c: Context): Profile = cur ?: (try {
        Gson().fromJson(c.getSharedPreferences("saan", 0).getString("p", null), Profile::class.java)
    } catch (e: Exception) { null } ?: Profile()).also { cur = it }
    fun save(c: Context) {
        c.getSharedPreferences("saan", 0).edit().putString("p", Gson().toJson(get(c))).apply()
    }
}
