package com.saan.mousepro

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.*
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Perekam layar: video H.264 hardware (input lewat Surface, ringan untuk CPU) + audio AAC.
 * Audio internal memakai AudioPlaybackCapture (Android 10+), mikrofon opsional dicampur.
 */
class Recorder(private val ctx: Context) {
    @Volatile var running = false; private set
    var audioFailed = false; private set
    var lastError: String? = null; private set
    var startedAt = 0L; private set
    var outputName: String? = null; private set

    private var proj: MediaProjection? = null
    private var vd: VirtualDisplay? = null
    private var venc: MediaCodec? = null
    private var aenc: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var pfd: ParcelFileDescriptor? = null
    private var uri: android.net.Uri? = null
    private var file: File? = null
    private val lock = Object()
    private var vTrack = -1; private var aTrack = -1
    private var wantAudio = false
    private var muxStarted = false
    private var t0 = 0L
    private var lastV = -1L; private var lastA = -1L
    private var vThread: Thread? = null; private var aThread: Thread? = null
    @Volatile private var stopReq = false
    private var rec1: AudioRecord? = null; private var rec2: AudioRecord? = null

    /** w,h = ukuran layar asli (landscape). shortSide = 480/720/1080. */
    @SuppressLint("MissingPermission")
    fun start(mp: MediaProjection, sw: Int, sh: Int, dpi: Int, shortSide: Int, mbps: Int, fps: Int,
              internal: Boolean, mic: Boolean): String? {
        try {
            proj = mp
            val ratio = maxOf(sw, sh).toFloat() / minOf(sw, sh)
            val small = shortSide
            val big = ((small * ratio).toInt() / 16) * 16
            val smallA = (small / 16) * 16
            val landscape = sw >= sh
            val w = if (landscape) big else smallA
            val h = if (landscape) smallA else big
            val bitrate = if (mbps > 0) mbps * 1_000_000 else
                (w.toLong() * h * fps * 0.11).toLong().coerceIn(2_000_000L, 25_000_000L).toInt()

            openOutput()
            muxer = if (pfd != null) MediaMuxer(pfd!!.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    else MediaMuxer(file!!.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            // coba konfigurasi lengkap dulu; kalau encoder HP menolak, ulangi dengan konfigurasi paling sederhana
            var ve: MediaCodec? = null
            var surface: android.view.Surface? = null
            for (level in 0..1) {
                val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                    if (level == 0) {
                        setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 1_000_000L / fps)
                        if (Build.VERSION.SDK_INT >= 23) setInteger(MediaFormat.KEY_PRIORITY, 0)
                    }
                }
                try {
                    val e = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                    e.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    surface = e.createInputSurface(); ve = e; break
                } catch (t: Throwable) {
                    try { ve?.release() } catch (_: Throwable) {}
                    if (level == 1) throw t
                }
            }
            venc = ve!!

            wantAudio = (internal && Build.VERSION.SDK_INT >= 29) || mic
            if (wantAudio) {
                // kalau audio gagal disiapkan (izin/HP tidak mendukung), tetap rekam video saja
                try { setupAudio(mp, internal && Build.VERSION.SDK_INT >= 29, mic) } catch (t: Throwable) {
                    Crash.note(ctx, "rekam-audio", t)
                    try { rec1?.release() } catch (_: Throwable) {}; try { rec2?.release() } catch (_: Throwable) {}
                    try { aenc?.release() } catch (_: Throwable) {}
                    rec1 = null; rec2 = null; aenc = null; wantAudio = false; audioFailed = true
                }
            }

            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { if (running) stop() }
            }, android.os.Handler(android.os.Looper.getMainLooper()))
            vd = mp.createVirtualDisplay("SaanRec", w, h, dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface, null, android.os.Handler(android.os.Looper.getMainLooper()))
                ?: throw IllegalStateException("VirtualDisplay gagal dibuat")

            t0 = System.nanoTime() / 1000
            stopReq = false; running = true; startedAt = System.currentTimeMillis()
            ve.start()
            vThread = Thread({ videoLoop() }, "rec-video").apply { start() }
            if (wantAudio && aenc != null) {
                aenc!!.start()
                rec1?.startRecording(); rec2?.startRecording()
                aThread = Thread({ audioLoop() }, "rec-audio").apply { start() }
            }
            return null
        } catch (e: Throwable) {
            Crash.note(ctx, "rekam", e)
            cleanup()
            return e.message ?: e.javaClass.simpleName
        }
    }

    private fun openOutput() {
        val name = "SaanMP_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        outputName = name
        if (Build.VERSION.SDK_INT >= 29) {
            val cv = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/SaanMousePro")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv)
            pfd = ctx.contentResolver.openFileDescriptor(uri!!, "rw")
        } else {
            val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: ctx.filesDir
            dir.mkdirs(); file = File(dir, name)
        }
    }

    @SuppressLint("MissingPermission")
    private fun setupAudio(mp: MediaProjection, internal: Boolean, mic: Boolean) {
        val rate = 44100
        val af = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val buf = maxOf(minBuf * 4, 32768)
        if (internal && Build.VERSION.SDK_INT >= 29) {
            val cfg = AudioPlaybackCaptureConfiguration.Builder(mp)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
            rec1 = AudioRecord.Builder().setAudioFormat(af).setBufferSizeInBytes(buf)
                .setAudioPlaybackCaptureConfig(cfg).build()
        }
        if (mic) {
            val r = AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.MIC)
                .setAudioFormat(af).setBufferSizeInBytes(buf).build()
            if (rec1 == null) rec1 = r else rec2 = r
        }
        val afmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val ae = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        ae.configure(afmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        aenc = ae
    }

    private fun maybeStartMuxer() {
        if (muxStarted) return
        if (vTrack >= 0 && (!wantAudio || aenc == null || aTrack >= 0)) { muxer?.start(); muxStarted = true }
    }

    private fun write(track: Int, bb: java.nio.ByteBuffer, info: MediaCodec.BufferInfo, video: Boolean) {
        synchronized(lock) {
            if (!muxStarted) return
            var pts = info.presentationTimeUs
            val last = if (video) lastV else lastA
            if (pts <= last) pts = last + 1
            info.presentationTimeUs = pts
            if (video) lastV = pts else lastA = pts
            try { muxer?.writeSampleData(track, bb, info) } catch (_: Throwable) {}
        }
    }

    private fun videoLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
        val enc = venc ?: return
        val info = MediaCodec.BufferInfo()
        var eosSent = false
        while (true) {
            if (stopReq && !eosSent) { try { enc.signalEndOfInputStream() } catch (_: Throwable) {}; eosSent = true }
            val i = try { enc.dequeueOutputBuffer(info, 10_000) } catch (t: Throwable) { lastError = "encoder video berhenti: " + (t.message ?: ""); Crash.note(ctx, "rekam-video", t); if (running) stop(); break }
            when {
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> synchronized(lock) {
                    vTrack = muxer!!.addTrack(enc.outputFormat); maybeStartMuxer()
                }
                i >= 0 -> {
                    val bb = enc.getOutputBuffer(i)
                    if (bb != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        info.presentationTimeUs = (info.presentationTimeUs - t0).coerceAtLeast(0)
                        bb.position(info.offset); bb.limit(info.offset + info.size)
                        write(vTrack, bb, info, true)
                    }
                    enc.releaseOutputBuffer(i, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        }
    }

    private fun audioLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val enc = aenc ?: return
        val r1 = rec1; val r2 = rec2
        val chunk = 4096
        val b1 = ShortArray(chunk / 2); val b2 = ShortArray(chunk / 2)
        val info = MediaCodec.BufferInfo()
        var eosQueued = false
        var samplesOut = 0L
        while (true) {
            if (!eosQueued) {
                var n = r1?.read(b1, 0, b1.size) ?: 0
                if (r2 != null) {
                    val m = r2.read(b2, 0, b2.size)
                    if (n <= 0 && m > 0) { System.arraycopy(b2, 0, b1, 0, m); n = m }
                    else for (k in 0 until minOf(n, m)) b1[k] = (b1[k] + b2[k]).coerceIn(-32768, 32767).toShort()
                }
                val ii = if (stopReq || n > 0) enc.dequeueInputBuffer(10_000) else { try { Thread.sleep(4) } catch (_: Throwable) {}; -1 }
                if (ii >= 0) {
                    val ib = enc.getInputBuffer(ii)!!
                    ib.clear()
                    if (stopReq || n <= 0) {
                        enc.queueInputBuffer(ii, 0, 0, samplesOut * 1_000_000L / 88200 + 1, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosQueued = true
                    } else {
                        for (k in 0 until n) ib.putShort(b1[k])
                        // jam sesuai jumlah sampel (stereo 44,1 kHz) supaya audio tidak melenceng
                        val pts = samplesOut * 1_000_000L / 88200
                        enc.queueInputBuffer(ii, 0, n * 2, pts, 0)
                        samplesOut += n
                    }
                }
            }
            while (true) {
                val i = try { enc.dequeueOutputBuffer(info, 0) } catch (_: Throwable) { return }
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) synchronized(lock) {
                    aTrack = muxer!!.addTrack(enc.outputFormat); maybeStartMuxer()
                } else if (i >= 0) {
                    val bb = enc.getOutputBuffer(i)
                    if (bb != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        bb.position(info.offset); bb.limit(info.offset + info.size)
                        write(aTrack, bb, info, false)
                    }
                    enc.releaseOutputBuffer(i, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                } else break
            }
        }
    }

    /** Berhenti dan simpan file. Dipanggil dari thread mana pun. */
    fun stop() {
        if (!running) return
        running = false; stopReq = true
        Thread {
            try { vThread?.join(4000); aThread?.join(4000) } catch (_: Throwable) {}
            cleanup()
        }.start()
    }

    private fun cleanup() {
        try { vd?.release() } catch (_: Throwable) {}
        try { rec1?.stop() } catch (_: Throwable) {}
        try { rec2?.stop() } catch (_: Throwable) {}
        try { rec1?.release() } catch (_: Throwable) {}
        try { rec2?.release() } catch (_: Throwable) {}
        try { venc?.stop() } catch (_: Throwable) {}
        try { venc?.release() } catch (_: Throwable) {}
        try { aenc?.stop() } catch (_: Throwable) {}
        try { aenc?.release() } catch (_: Throwable) {}
        try { if (muxStarted) muxer?.stop() } catch (_: Throwable) {}
        try { muxer?.release() } catch (_: Throwable) {}
        try { pfd?.close() } catch (_: Throwable) {}
        try {
            val u = uri
            if (u != null && Build.VERSION.SDK_INT >= 29) {
                val cv = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                ctx.contentResolver.update(u, cv, null, null)
            }
        } catch (_: Throwable) {}
        try { proj?.stop() } catch (_: Throwable) {}
        vd = null; venc = null; aenc = null; muxer = null; rec1 = null; rec2 = null; proj = null
        running = false
        onFinished?.invoke(outputName)
    }

    var onFinished: ((String?) -> Unit)? = null
}
