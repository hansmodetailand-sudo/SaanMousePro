package com.saan.mousepro

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Mesin kamera (tidak bergantung pada Android) — dipakai di dua tempat:
 *  - di proses Shizuku (membaca mouse langsung dari /dev/input, paling mulus)
 *  - di aplikasi (cadangan, membaca mouse lewat Android)
 *
 * Satu 'jari' virtual selalu mulai dari titik CAM. Kalau keluar area, jari diangkat, disentuh lagi
 * di titik CAM, dan sisa gerak dibawa. Gerakan mouse dihaluskan dulu supaya aliran rata.
 * SEMUA fungsi harus dipanggil dari satu thread yang sama.
 */
class CamCore(
    private val out: (action: Int, id: Int, x: Float, y: Float) -> Unit,
    private val now: () -> Long,
    private val nanos: () -> Long,
    private val later: (ms: Long, f: () -> Unit) -> Unit,
) {
    // ---- pengaturan (diisi pemilik)
    @Volatile var camX = .72f; @Volatile var camY = .45f
    @Volatile var area = 1f
    @Volatile var overlap = true
    @Volatile var relMs = 0
    @Volatile var glideK = .6f
    @Volatile var sensX = 1f; @Volatile var sensY = 1f
    @Volatile var speed = 1f
    @Volatile var accel = 0f
    @Volatile var invertY = false
    @Volatile var sw = 2400; @Volatile var sh = 1080
    @Volatile var ads = 1f
    @Volatile var leftHeld = false

    var active = false; private set

    private val ALT = 90
    private val gap = 8L

    // ---- penghalus gerak
    private var ax = 0f; private var ay = 0f; private var bx = 0f; private var by = 0f
    private var gliding = false; private var glideAt = 0L
    private var lastAimMs = 0L; private var idleToken = 0

    // ---- jari
    private var on = false; private var waiting = false; private var moved = false
    private var x = 0f; private var y = 0f; private var sx = 0f; private var sy = 0f
    private var ox = 0f; private var oy = 0f
    private var readyAt = 0L; private var downAt = 0L; private var gen = 0
    private var id = 1

    private val hx get() = camX.coerceIn(.08f, .92f)
    private val hy get() = camY.coerceIn(.16f, .84f)
    private val ar get() = area.coerceIn(.2f, 1f)
    private val bl get() = hx - (hx - .04f) * ar
    private val br get() = hx + (.96f - hx) * ar
    private val bt get() = hy - (hy - .10f) * ar
    private val bb get() = hy + (.86f - hy) * ar

    // ================= kontrol dari luar =================
    fun setActive(a: Boolean) {
        if (a == active) return
        active = a
        if (a) press() else { stopGlide(); lift() }
    }

    /** Angkat lalu sentuh lagi di titik CAM (refresh instan). */
    fun refresh() {
        stopGlide(); lift()
        if (active) press()
    }

    fun releaseAll() { stopGlide(); lift(); out(2, ALT, 0f, 0f); active = false }

    /** Delta mouse mentah (satuan hitungan/piksel) sudah dirotasi sesuai arah layar. */
    fun feed(dx: Float, dy: Float) {
        if (!active) return
        lastAimMs = now()
        val tk = ++idleToken
        later(90) { if (tk == idleToken) idle() }
        val boost = 1f + (accel / 10f) * min(hypot(dx, dy) / 20f, 2f)
        if (glideK * 36f < 2f) { steer(dx * boost, dy * boost); return }
        ax += dx * boost; ay += dy * boost
        if (!gliding) { gliding = true; glideAt = nanos(); later(4) { tick() } }
    }

    // ================= penghalus =================
    private fun stopGlide() { gliding = false; ax = 0f; ay = 0f; bx = 0f; by = 0f }

    private fun tick() {
        if (!gliding) return
        if (!active) { stopGlide(); return }
        val n = nanos()
        val dt = ((n - glideAt) / 1_000_000f).coerceIn(.2f, 40f)
        glideAt = n
        val tau = max(glideK * 36f, 4f)
        val half = max(tau / 2f, .5f)
        val speedC = (abs(ax) + abs(ay)) / half
        val tt = (exp((-speedC / 3f).toDouble()).toFloat() * .6f + .4f) * half
        val k = 1f - exp((-dt / tt).toDouble()).toFloat()
        val mx = ax * k; val my = ay * k
        ax -= mx; ay -= my; bx += mx; by += my
        var oX = bx * k; var oY = by * k
        bx -= oX; by -= oY
        if (abs(ax) + abs(ay) + abs(bx) + abs(by) < .2f) {
            oX += ax + bx; oY += ay + by
            ax = 0f; ay = 0f; bx = 0f; by = 0f
            gliding = false
        }
        if (oX != 0f || oY != 0f) steer(oX, oY)
        if (gliding) later(4) { tick() }
    }

    private fun steer(dx: Float, dy: Float) {
        val k = speed * ads
        shift(dx * sensX * k / sw, dy * sensY * k * (if (invertY) -1f else 1f) / sh)
    }

    // ================= jari virtual =================
    private fun forget() { gen++; on = false; waiting = false; ox = 0f; oy = 0f }
    private fun lift() { if (on) out(2, id, 0f, 0f); forget() }

    private fun press() {
        gen++
        out(0, id, hx, hy)
        on = true; waiting = false; moved = false
        x = hx; y = hy; sx = hx; sy = hy
        downAt = now(); readyAt = downAt + gap
        val g = gen
        later(gap) { if (g == gen) { readyAt = 0L; flush() } }
    }

    private fun shift(mx: Float, my: Float) {
        if (waiting) { ox += mx; oy += my; return }
        if (!on) press()
        x += mx; y += my
        if (now() >= readyAt) flush()
    }

    private fun flush() {
        if (!on) return
        if (x == sx && y == sy) return
        if (x < bl || y < bt || x > br || y > bb) {
            if (moved) { renew(x - sx, y - sy); return }
            val qx = x.coerceIn(bl, max(bl, br)); val qy = y.coerceIn(bt, max(bt, bb))
            if (qx == sx && qy == sy) { x = qx; y = qy; return }
            val rx = x - qx; val ry = y - qy
            send(qx, qy)
            renew(rx, ry)
            return
        }
        send(x, y)
    }

    private fun send(nx: Float, ny: Float) { sx = nx; sy = ny; moved = true; out(1, id, nx, ny) }

    private fun renew(cx: Float, cy: Float) {
        val ccx = cx.coerceIn(-1.5f, 1.5f); val ccy = cy.coerceIn(-1.5f, 1.5f)
        if (overlap && on) {
            val old = id
            id = if (old == 1) ALT else 1
            press()
            out(2, old, 0f, 0f)
            carry(ccx, ccy)
            return
        }
        if (on) out(2, id, 0f, 0f)
        forget()
        waiting = true; ox = ccx; oy = ccy
        val g = gen
        later(gap) {
            if (g == gen) { val nx = ox; val ny = oy; ox = 0f; oy = 0f; press(); carry(nx, ny) }
        }
    }

    private fun carry(cx: Float, cy: Float) {
        x += cx; y += cy
        if (now() >= readyAt) flush()
    }

    /** Mouse diam: kembalikan jari ke titik CAM kalau bergeser atau terlalu lama menahan. */
    private fun idle() {
        if (!active || leftHeld || !on || !moved || waiting) return
        val far = abs(sx - hx) > .02f || abs(sy - hy) > .02f
        val stale = relMs > 0 && now() - downAt > relMs
        if (far || stale) renew(0f, 0f)
    }
}
