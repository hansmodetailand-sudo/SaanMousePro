package com.saan.mousepro

/** Terjemahan ringan Indonesia → Inggris. Teks yang tidak ada di kamus tetap Indonesia. */
object Lang {
    @Volatile var en = false

    private val d: Map<String, String> = mapOf(
        "GAME AKTIF" to "ACTIVE GAME", "SIAP DIMAINKAN" to "READY TO PLAY", "›  MULAI" to "›  START",
        "Mulai Game" to "Games", "Akun Saya" to "My Account", "Pengaturan" to "Settings",
        "Tambah Game" to "Add Game", "Keyboard & mouse mapper" to "Keyboard & mouse mapper",
        "PILIH GAME" to "CHOOSE GAME", "Cari aplikasi…" to "Search apps…", "Hapus game?" to "Remove game?",
        "Game tidak ditemukan" to "Game not found", "Tersambung" to "Connected", "Tidak tersambung" to "Not connected",
        "Izinkan Overlay" to "Allow Overlay", "Izinkan Overlay dulu" to "Allow Overlay first",
        "Izinkan Shizuku" to "Allow Shizuku", "Jalankan aplikasi Shizuku dulu" to "Start the Shizuku app first",
        "Shizuku tidak tersedia" to "Shizuku unavailable", "Hentikan layanan Saan" to "Stop Saan service",
        "IZIN & STATUS" to "PERMISSIONS & STATUS", "Salin log" to "Copy log", "Hapus log" to "Clear log",
        "Log disalin" to "Log copied", "Log kesalahan: tidak ada" to "Error log: none",
        "berjalan ✓" to "running ✓", "belum berjalan" to "not running", "terhubung ✓" to "connected ✓",
        "tidak tersedia" to "unavailable", "menghubungkan…" to "connecting…", "aktif ✓" to "active ✓",
        "belum aktif" to "inactive", "belum diizinkan" to "not allowed",
        "Suara keyboard" to "Keyboard sound", "Volume suara" to "Sound volume",
        "SUARA & TAMPILAN" to "SOUND & DISPLAY", "INFO" to "INFO", "WAKTU BERMAIN" to "PLAY TIME",
        "BAHASA" to "LANGUAGE", "Bahasa" to "Language", "Developer" to "Developer",
        "Saluran WhatsApp" to "WhatsApp Channel", "TikTok" to "TikTok",
        "Sesi ini" to "This session", "Layanan Saan: " to "Saan service: ", "berhenti" to "stopped",
        "LOG KESALAHAN TERAKHIR:\n" to "LAST ERROR LOG:\n", "Saluran WhatsApp Saan" to "Saan WhatsApp Channel",
        "Tampil di tengah layar game" to "Shown at the center of the game screen",
        "Tampilkan angka FPS di pojok layar" to "Show the FPS number in a screen corner",
        "Angka berganti 180–220, bukan FPS sebenarnya" to "Number changes 180–220, not the real FPS",
        "Tips: bawaan tombol ` (di bawah Esc) = buka/tutup menu Saan, Alt kiri = mode kursor. Semua tombol ini bisa diganti di Keymap → CAM." to "Tip: by default the ` key (below Esc) opens/closes the Saan menu and Left Alt = cursor mode. You can change them in Keymap → CAM.",
        "Kalau gerakan mouse terbalik atau miring di Android kamu, pilih sudut yang pas." to "If mouse movement is inverted or tilted on your Android, pick the right angle.",
        "Hitam = bawaan. Warna di bawah hanya berlaku untuk bentuk panah warna, bulat, titik, dan silang." to "Black = default. The colors below only apply to the colored arrow, circle, dot and cross.", "Total" to "Total",
        "Overlay keyboard, sensitivitas, FPS, dan lainnya diatur langsung di dalam game: ketuk bola S." to
            "Keyboard overlay, sensitivity, FPS and more are set inside the game: tap the S ball.",
        // menu radial
        "KEYMAP" to "KEYMAP", "SENSI" to "SENSI", "RESOLUSI" to "RESOLUTION", "MOUSE" to "MOUSE",
        "KONFIG" to "CONFIG", "BIDIK" to "AIM", "OVERLAY" to "OVERLAY", "TAMPILAN" to "THEME", "FPS" to "FPS",
        "KELUAR APLIKASI" to "EXIT APP", "MATIKAN APLIKASI" to "KILL APP", "TEKAN LAGI: MATIKAN" to "TAP AGAIN: KILL",
        "SIAGA" to "STANDBY",
        // panel
        "SENSITIVITAS" to "SENSITIVITY", "Akselerasi" to "Acceleration", "Batal" to "Cancel", "Simpan" to "Save",
        "Sensitivitas disimpan" to "Sensitivity saved",
        "Akselerasi: makin tinggi, kamera makin jauh bergerak saat mouse digeser cepat. 0 = mati." to
            "Acceleration: higher = the camera moves farther when the mouse is swiped fast. 0 = off.",
        "Atur langsung di dalam game. Perubahan langsung terasa." to "Set live inside the game. Changes apply instantly.",
        "OVERLAY KEYBOARD" to "KEYBOARD OVERLAY", "Mati" to "Off", "Full" to "Full",
        "UKURAN & POSISI" to "SIZE & POSITION", "Ukuran" to "Size", "Posisi kiri ↔ kanan" to "Position left ↔ right",
        "Posisi atas ↕ bawah" to "Position top ↕ bottom", "Transparansi" to "Transparency", "WARNA" to "COLOR",
        "LEBAR × TINGGI (LANDSCAPE)" to "WIDTH × HEIGHT (LANDSCAPE)", "Lebar" to "Width", "Tinggi" to "Height",
        "Terapkan" to "Apply", "Uji coba" to "Test", "Reset ke bawaan HP" to "Reset to phone default",
        "Pertahankan" to "Keep", "Kembalikan" to "Revert",
        "Resolusi diterapkan" to "Resolution applied", "Resolusi dikembalikan" to "Resolution reverted",
        "Resolusi dipertahankan" to "Resolution kept", "Resolusi dikembalikan ke bawaan" to "Resolution reset to default",
        "Perlu Shizuku aktif. Setelah selesai, ketuk ruang kosong di kiri untuk menutup panel." to
            "Shizuku must be active. When done, tap the empty space on the left to close the panel.",
        "Kecepatan telunjuk mouse" to "Mouse pointer speed", "UKURAN POINTER" to "POINTER SIZE",
        "Besar pointer" to "Pointer size", "BENTUK MOUSE" to "MOUSE SHAPE", "Panah" to "Arrow", "Bulat" to "Circle",
        "Titik" to "Dot", "Silang" to "Cross", "Gambar" to "Image", "Impor gambar PNG sendiri…" to "Import your own PNG…",
        "WARNA POINTER" to "POINTER COLOR", "HZ MOUSE (POLLING RATE)" to "MOUSE HZ (POLLING RATE)",
        "ARAH MOUSE" to "MOUSE DIRECTION", "Normal" to "Normal",
        "Hz makin tinggi = gerakan makin halus. 125 Hz terasa lebih patah-patah, 1000 Hz paling halus." to
            "Higher Hz = smoother motion. 125 Hz feels choppier, 1000 Hz is smoothest.",
        "Alt kiri = mode kursor (pointer bebas untuk menekan menu game)." to
            "Left Alt = cursor mode (free pointer to tap game menus). ` key = open/close the Saan menu.",
        "BAWAAN" to "BUILT-IN", "Hitam" to "Black", "Ungu" to "Purple", "Merah" to "Red",
        "Kuning" to "Yellow", "Hijau" to "Green", "Putih" to "White", "Biru" to "Blue", "Oranye" to "Orange", "Pink" to "Pink",
        "KONFIGURASI KEYMAPPING" to "KEYMAPPING CONFIGS", "Salin konfigurasi" to "Copy config", "Import" to "Import",
        "+ Slot baru" to "+ New slot", "Ubah nama" to "Rename", "Hapus slot ini" to "Delete this slot",
        "NAMA KONFIGURASI AKTIF" to "ACTIVE CONFIG NAME", "SLOT" to "SLOTS", "BAGIKAN" to "SHARE",
        "Konfigurasi diimpor & dipakai" to "Config imported & applied",
        "Kode konfigurasi disalin. Tempel ke teman." to "Config code copied. Paste it to a friend.",
        "Clipboard tidak berisi kode konfigurasi Saan yang valid" to "Clipboard has no valid Saan config code",
        "Slot penuh (maks 12)" to "Slots full (max 12)", "Minimal 5 slot" to "At least 5 slots",
        "Ketuk salah satu untuk memakai. Perubahan di editor tersimpan ke konfigurasi yang aktif." to
            "Tap one to use it. Editor changes are saved to the active config.",
        "BIDIK / CROSSHAIR" to "CROSSHAIR", "Bidik virtual" to "Virtual crosshair", "BENTUK" to "SHAPE",
        "Lingkaran" to "Circle", "Ukuran" to "Size", "PRATINJAU" to "PREVIEW",
        "Geser atas ↑ ↓ bawah" to "Move up ↑ ↓ down", "Geser kiri ← → kanan" to "Move left ← → right",
        "Samakan posisi bidik dengan crosshair di game, lalu tutup panel." to
            "Match the position with the in-game crosshair, then close the panel.",
        "WARNA TEMA" to "THEME COLOR", "Pilih warna. Garis tepi tombol, menu, dan panel ikut berubah." to
            "Pick a color. Button outlines, menus and panels follow it.",
        "Warna ini juga dipakai di layar utama aplikasi." to "This color is also used on the app's main screen.",
        "FPS PC" to "PC FPS", "FPS palsu (tampilan saja)" to "Fake FPS (display only)",
        "ATUR FPS PALSU" to "FAKE FPS RANGE", "FPS tertinggi" to "Highest FPS", "FPS terendah" to "Lowest FPS",
        "POSISI" to "POSITION", "Kiri bawah" to "Bottom left", "Kanan bawah" to "Bottom right",
        "Kiri atas" to "Top left", "Kanan atas" to "Top right",
        "jadi HP dengan layar 60 Hz akan menampilkan sekitar 60." to "so a phone with a 60 Hz display shows about 60.",
        // editor
        "TOMBOL" to "KEY", "SUARA" to "SOUND", "REKAM" to "RECORD", "SUARA KEYBOARD" to "KEYBOARD SOUND", "REKAM LAYAR" to "SCREEN RECORD", "PILIH SUARA" to "CHOOSE SOUND", "RESOLUSI REKAMAN" to "RECORDING RESOLUTION", "BITRATE (Mbps)" to "BITRATE (Mbps)", "FRAME RATE" to "FRAME RATE", "AUDIO" to "AUDIO", "Audio internal" to "Internal audio", "Internal + mikrofon" to "Internal + microphone", "MULAI REKAM" to "START RECORDING", "BERHENTI REKAM" to "STOP RECORDING", "Connection" to "Connection", "KONEKSI SHIZUKU" to "SHIZUKU CONNECTION", "WIRELESS DEBUGGING" to "WIRELESS DEBUGGING", "IZIN ROOT" to "ROOT PERMISSION", "IZIN & LAYANAN" to "PERMISSIONS & SERVICE", "Buka Shizuku" to "Open Shizuku", "Opsi pengembang" to "Developer options", "Cek izin root" to "Check root", "tersedia ✓" to "available ✓", "ditolak" to "denied", "belum dicek" to "not checked", "memeriksa…" to "checking…", "Urungkan" to "Undo", "SIMPAN" to "SAVE", "TAMBAH TOMBOL" to "ADD KEY", "ALAT" to "TOOLS", "KAMERA" to "CAMERA", "Mode hapus tombol" to "Delete mode", "REFRESH MOUSE" to "REFRESH MOUSE", "TOMBOL PINTAS" to "SHORTCUTS", "REFRESH MOUSE" to "REFRESH MOUSE", "Geser kiri ↔ kanan" to "Move left ↔ right", "SENSITIVITAS" to "SENSITIVITY", "Tekan tombol sekarang…" to "Press a key now…", "Ubah tombol keyboard" to "Change keyboard key", "JENIS" to "TYPE", "Klik" to "Click",
        "Tahan" to "Hold", "Repetitif" to "Repeat", "Double klik" to "Double click", "Makro" to "Macro",
        "Jeda ulang" to "Repeat delay", "Hapus tombol ini" to "Delete this key", "Hapus" to "Delete",
        "Tutup" to "Close", "KAMERA / LIHAT" to "CAMERA / LOOK", "JOYSTICK WASD" to "WASD JOYSTICK",
        "Jangkauan kamera" to "Camera range", "Radius joystick" to "Joystick radius",
        "Menunggu tombol…" to "Waiting for key…", "Tekan tombol keyboard / pilih tombol mouse…" to
            "Press a keyboard key or click a mouse button…",
        "Tekan tombol keyboard sekarang…\n(atau pilih tombol mouse di bawah)" to
            "Press a key now…\n(or click a mouse button)",
        "Seret = pindah  •  Ketuk = atur  •  ＋ = tambah  •  ✕ = hapus  •  ✓ = selesai" to
            "Drag = move  •  Tap = edit  •  ＋ = add  •  ✕ = delete  •  ✓ = done",
        "Mode hapus: ketuk tombol yang ingin dihapus. Tekan ✕ lagi untuk keluar" to
            "Delete mode: tap a key to delete. Press ✕ again to exit",
        "Tidak ada yang bisa dibatalkan" to "Nothing to undo", "WASD dan kamera tidak bisa dihapus" to "WASD and camera can't be deleted",
        "KOMPONEN" to "COMPONENTS", "MAKRO" to "MACRO", "Rekam langkah baru" to "Record new steps",
        "Sensi X" to "Sens X", "Sensi Y" to "Sens Y", "Pengali saat scope" to "Scope multiplier",
        "Radius analog WASD" to "WASD analog radius", "Balik sumbu Y" to "Invert Y axis",
        "Menu gagal dibuka: " to "Menu failed to open: ", "Gagal membuka menu: " to "Failed to open menu: ",
        "Tidak bisa membuka pemilih gambar" to "Can't open the image picker", "Gagal: " to "Failed: "
    )

    fun t(s: String): String = if (en) (d[s] ?: s) else s
}

/** Terjemahkan sesuai bahasa yang dipilih. */
fun tr(s: String): String = Lang.t(s)
