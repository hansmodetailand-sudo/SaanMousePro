package com.saan.mousepro

import android.content.Context
import android.util.Base64
import android.util.Log
import java.io.File
import android.view.KeyEvent
import com.google.gson.Gson
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

const val M_LEFT = 1001; const val M_RIGHT = 1002; const val M_MID = 1003
const val M_WUP = 1004; const val M_WDN = 1005

data class Step(val x: Float = 0f, val y: Float = 0f, val hold: Long = 40, val delay: Long = 0)

/** type: TAP, HOLD, REPEAT, DOUBLE, MACRO */
data class KeyMap(
    var key: Int = -1, var type: String = "TAP",
    var x: Float = .5f, var y: Float = .5f,
    val macro: MutableList<Step> = mutableListOf(),
    var interval: Long = 80, var size: Float = 1f
)

/** Satu slot konfigurasi keymapping. */
data class Config(
    var name: String = "",
    val keys: MutableList<KeyMap> = mutableListOf(),
    var camX: Float = .72f, var camY: Float = .45f, var camRange: Float = .12f,
    var analogX: Float = .14f, var analogY: Float = .72f, var analogR: Float = .08f,
    var sensX: Float = 1f, var sensY: Float = 1f, var adsMul: Float = .7f
)

data class Profile(
    var sensX: Float = 1f, var sensY: Float = 1f, var adsMul: Float = 0.7f,
    var smooth: Float = 0.2f, var invertY: Boolean = false,
    var camX: Float = 0.72f, var camY: Float = 0.45f, var camRange: Float = 0.12f,
    var analogX: Float = 0.14f, var analogY: Float = 0.72f, var analogR: Float = 0.08f,
    var sound: Boolean = true, var soundVol: Float = 0.8f, var showOverlay: Boolean = false,
    // mouse
    var mouseSpeed: Float = 1f, var hz: Int = 500, var accel: Float = 0f,
    var antiFreeze: Boolean = true, var relMs: Int = 0, var glideK: Float = 0.6f, var camArea: Float = 1f,
    var pointerSize: Float = 1f, var pointerStyle: Int = 0, var pointerColor: Int = 4, var pointerVer: Int = 0,
    // bidik
    var crossOn: Boolean = false, var crossStyle: Int = 0, var crossSize: Float = 28f,
    var crossOffX: Float = 0f, var crossOffY: Float = 0f, var crossColor: Int = 0,
    // tampilan & fps
    var accent: Int = 0, var fpsOn: Boolean = false, var fpsFake: Boolean = false,
    var fpsMin: Int = 180, var fpsMax: Int = 220,
    // overlay keyboard: 0 mati, 1 full, 2 60%, 3 sepertiga
    var kbStyle: Int = 0, var kbColor: Int = 0, var kbScale: Float = 1f,
    var kbX: Float = .25f, var kbY: Float = .8f, var kbAlpha: Float = .9f,
    // aplikasi
    var userName: String = "Pemain", var games: MutableList<String> = mutableListOf(),
    var kCursor: Int = 57, var kMenu: Int = 68, var kSensi: Int = -1, var sensAlt: Float = .5f,
    var ptrStyle: Int = 0, var mouseRot: Int = 0, var lang: Int = 0, var playMs: Long = 0L, var fpsPos: Int = 0, var fpsX: Float = 0f, var kRefresh: Int = -1, var kRecord: Int = -1, var soundType: Int = 0, var recW: Int = 720, var recBitrate: Int = 0, var recFps: Int = 30, var recAudio: Int = 0, var ballX: Int = -1, var ballY: Int = -1,
    var active: Int = 0, var slots: MutableList<Config> = mutableListOf(),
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
    -1 -> "?"
    M_LEFT -> "LMB"; M_RIGHT -> "RMB"; M_MID -> "MMB"; M_WUP -> "WhU"; M_WDN -> "WhD"
    else -> KeyEvent.keyCodeToString(k).removePrefix("KEYCODE_")
}

private val gson = Gson()
fun copyKey(k: KeyMap): KeyMap = gson.fromJson(gson.toJson(k), KeyMap::class.java)

fun Profile.snapshot(name: String): Config {
    val c = Config(name)
    keys.forEach { c.keys.add(copyKey(it)) }
    c.camX = camX; c.camY = camY; c.camRange = camRange
    c.analogX = analogX; c.analogY = analogY; c.analogR = analogR
    c.sensX = sensX; c.sensY = sensY; c.adsMul = adsMul
    return c
}

fun Profile.applyConfig(c: Config) {
    keys.clear(); c.keys.forEach { keys.add(copyKey(it)) }
    camX = c.camX; camY = c.camY; camRange = c.camRange
    analogX = c.analogX; analogY = c.analogY; analogR = c.analogR
    sensX = c.sensX; sensY = c.sensY; adsMul = c.adsMul
}

fun Profile.ensureSlots() {
    if (slots.isEmpty()) slots.add(snapshot("Konfigurasi 1"))
    while (slots.size < 5) {
        val c = Config("Konfigurasi ${slots.size + 1}")
        defaultKeys().forEach { c.keys.add(it) }
        slots.add(c)
    }
    if (active !in slots.indices) active = 0
    if (pointerColor !in 0..4) pointerColor = 4
    if (crossColor !in 0..4) crossColor = 0
    if (kbStyle !in 0..3) kbStyle = 0
    if (kbColor !in 0..7) kbColor = 0
    if (fpsMax < fpsMin + 10) fpsMax = fpsMin + 10
    if (ptrStyle !in listOf(0, 1, 2, 7)) ptrStyle = 0
    fpsX = fpsX.coerceIn(0f, 1f)
    if (mouseRot !in 0..3) mouseRot = 0
    if (lang !in 0..1) lang = 0
    if (fpsPos !in 0..3) fpsPos = 0
    if (soundType !in 0..2) soundType = 0
    if (recW !in listOf(480, 720, 1080)) recW = 720
    if (recFps !in listOf(30, 50, 60, 90)) recFps = 30
    if (recAudio !in 0..1) recAudio = 0
    Lang.en = lang == 1
}

fun Profile.saveActive() {
    if (active in slots.indices) slots[active] = snapshot(slots[active].name)
}

/** Kode konfigurasi untuk dibagikan: SAANMP1:<base64(gzip(json))> */
object Share {
    private const val PREFIX = "SAANMP1:"
    fun export(c: Config): String {
        val bo = ByteArrayOutputStream()
        GZIPOutputStream(bo).use { it.write(gson.toJson(c).toByteArray(Charsets.UTF_8)) }
        return PREFIX + Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP)
    }

    fun import(raw: String?): Config? {
        if (raw == null) return null
        val s = raw.trim()
        return try {
            val json = when {
                s.startsWith(PREFIX) -> {
                    val b = Base64.decode(s.removePrefix(PREFIX), Base64.NO_WRAP)
                    GZIPInputStream(b.inputStream()).use { String(it.readBytes(), Charsets.UTF_8) }
                }
                s.startsWith("{") -> s
                else -> return null
            }
            val c = gson.fromJson(json, Config::class.java) ?: return null
            c.keys.forEach { it.x = it.x.coerceIn(0f, 1f); it.y = it.y.coerceIn(0f, 1f) }
            c
        } catch (e: Exception) { null }
    }
}

object Store {
    private var cur: Profile? = null

    fun get(c: Context): Profile = cur ?: load(c).also { it.ensureSlots(); cur = it }

    private fun load(c: Context): Profile {
        val sp = c.getSharedPreferences("saan", 0)
        try {
            val s = sp.getString("p2", null)
            if (s != null) { val r = gson.fromJson(s, Profile::class.java); if (r != null) return r }
        } catch (e: Exception) { }
        try {
            val s = sp.getString("p", null)  // migrasi dari versi lama
            if (s != null) {
                val r = gson.fromJson(s, Profile::class.java)
                if (r != null) { r.mouseSpeed = 1f; return r }
            }
        } catch (e: Exception) { }
        return Profile()
    }

    fun save(c: Context) {
        c.getSharedPreferences("saan", 0).edit().putString("p2", gson.toJson(get(c))).apply()
    }
}

/** Jembatan sederhana antar Activity dan Service. */
object Bus {
    var pickDone: (() -> Unit)? = null
    var keyCapture: ((Int) -> Unit)? = null
    var recResult: ((Int, android.content.Intent?, String?) -> Unit)? = null
}

/** Catatan kesalahan: disimpan ke file agar bisa dilihat di Akun Saya. */
object Crash {
    private fun file(c: Context) = File(c.applicationContext.filesDir, "crash.txt")

    fun install(c: Context) {
        val app = c.applicationContext
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { File(app.filesDir, "crash.txt").writeText("FATAL\n" + Log.getStackTraceString(e)) } catch (_: Throwable) {}
            old?.uncaughtException(t, e)
        }
    }

    fun note(c: Context, tag: String, e: Throwable) {
        try { file(c).writeText("$tag\n" + Log.getStackTraceString(e)) } catch (_: Throwable) {}
    }

    fun text(c: Context, s: String) {
        try { file(c).writeText(s) } catch (_: Throwable) {}
    }

    fun read(c: Context): String? = try { file(c).takeIf { it.exists() }?.readText() } catch (_: Throwable) { null }
    fun clear(c: Context) { try { file(c).delete() } catch (_: Throwable) {} }
}


/** Jangkauan (setengah lebar) 'jari' kamera, dibuat lebar supaya jarang dikembalikan ke tengah. */
fun Profile.camH(): Float = minOf(camRange * 1.3f, camX - .45f, .92f - camX).coerceAtLeast(.03f)
fun Profile.camV(ratio: Float): Float = minOf(camRange * 1.8f, camY - .14f, .84f - camY).coerceAtLeast(.03f)
