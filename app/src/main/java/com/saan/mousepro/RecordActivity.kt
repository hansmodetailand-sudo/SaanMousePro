package com.saan.mousepro

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle

/** Activity transparan: minta izin mikrofon (kalau perlu) lalu izin rekam layar. */
class RecordActivity : Activity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        if (s != null) return
        // audio internal (AudioPlaybackCapture) juga WAJIB izin RECORD_AUDIO, jadi selalu diminta di Android 10+
        val needMic = Build.VERSION.SDK_INT >= 29 || intent.getBooleanExtra("audio", false)
        if (needMic && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 31)
        else askProjection()
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (rc == 31) {
            if (r.isNotEmpty() && r[0] == PackageManager.PERMISSION_GRANTED) askProjection()
            else askProjection()   // izin audio ditolak: tetap rekam video tanpa audio
        }
    }

    private fun askProjection() {
        try {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(mpm.createScreenCaptureIntent(), 32)
        } catch (e: Throwable) {
            Bus.recResult?.invoke(RESULT_CANCELED, null, e.message ?: "gagal"); finish()
        }
    }

    override fun onActivityResult(rc: Int, res: Int, data: Intent?) {
        super.onActivityResult(rc, res, data)
        if (rc == 32) { Bus.recResult?.invoke(res, data, null); finish() }
    }
}
