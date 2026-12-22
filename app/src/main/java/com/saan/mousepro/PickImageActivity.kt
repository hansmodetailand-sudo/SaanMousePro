package com.saan.mousepro

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream

/** Activity transparan untuk memilih gambar PNG sebagai bentuk pointer mouse. */
class PickImageActivity : Activity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        if (s != null) return
        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            startActivityForResult(Intent.createChooser(i, "Pilih gambar pointer"), 7)
        } catch (e: Exception) {
            finish(); Bus.pickDone?.invoke()
        }
    }

    override fun onActivityResult(rc: Int, res: Int, data: Intent?) {
        super.onActivityResult(rc, res, data)
        val uri = data?.data
        if (rc == 7 && res == RESULT_OK && uri != null) {
            try {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
                var ss = 1
                while (o.outWidth / ss > 512 || o.outHeight / ss > 512) ss *= 2
                val o2 = BitmapFactory.Options().apply { inSampleSize = ss }
                val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
                if (bmp == null) {
                    Toast.makeText(this, "Gambar tidak bisa dibaca", Toast.LENGTH_SHORT).show()
                } else {
                    val m = maxOf(bmp.width, bmp.height)
                    val sc = if (m > 160) 160f / m else 1f
                    val out = Bitmap.createScaledBitmap(bmp, maxOf(1, (bmp.width * sc).toInt()), maxOf(1, (bmp.height * sc).toInt()), true)
                    FileOutputStream(File(filesDir, "pointer.png")).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    val p = Store.get(this)
                    p.pointerStyle = 4; p.pointerVer++
                    Store.save(this)
                }
            } catch (e: Throwable) {
                Toast.makeText(this, "Gagal impor gambar", Toast.LENGTH_SHORT).show()
            }
        }
        finish()
        Bus.pickDone?.invoke()
    }
}
