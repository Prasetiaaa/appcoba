# InstaSaver Android (Bahasa Indonesia)

Aplikasi Android native (Kotlin + Jetpack Compose Material 3) untuk mengunduh Reels, Postingan, dan Video Instagram publik dengan antarmuka modern berbahasa Indonesia.

## Fitur Utama
- **Antarmuka Bahasa Indonesia**: Desain gelap modern yang ringan dan mudah digunakan.
- **Integrasi Tombol Bagikan (Share)**: Bagikan tautan langsung dari aplikasi Instagram ke InstaSaver.
- **Pilihan Kualitas**: MP4 Terbaik, MP4 720p, atau Audio Saja (MP3).
- **Otomatis Masuk Galeri**: Video disimpan ke folder `Movies/InstaSaver` (atau `Music/InstaSaver` untuk MP3) dan langsung dipindai ke Galeri.
- **Riwayat Unduhan & Progress Real-Time**: Pantau persentase unduhan dan daftar hasil unduhan.

## Cara Build APK di Android Studio
1. Ekstrak file `InstaSaverAndroid.zip`.
2. Buka **Android Studio** (versi Koala / Ladybug atau lebih baru) lalu pilih **Open** dan arahkan ke folder `InstaSaverAndroid`.
3. Tunggu proses **Gradle Sync** selesai (membutuhkan koneksi internet untuk mengunduh library Jetpack Compose dan `youtubedl-android`).
4. Hubungkan perangkat Android Anda (aktifkan *USB Debugging*) atau jalankan Emulator, lalu klik **Run (▶)**.
5. Untuk membuat file APK yang bisa diinstal di HP lain, pilih menu **Build → Build Bundle(s) / APK(s) → Build APK(s)**.

> **Catatan**: Gunakan aplikasi ini hanya untuk video publik yang Anda miliki izinnya, serta patuhi hak cipta kreator dan Ketentuan Layanan Instagram.
