# VidCart Autopilot (Android APK)

Aplikasi Android native (Kotlin + Accessibility Service) untuk mengendalikan layar HP Android secara bertahap membantu upload Shopee Video (caption + keranjang favorit) dengan panel kontrol melayang dan jeda otomatis saat muncul CAPTCHA/verifikasi.

## Cara Mendapatkan File `.apk` Gratis via GitHub Actions (Tanpa Install Android Studio)

1. Buat repository baru di **GitHub** (boleh *Private* atau *Public*).
2. Upload seluruh isi folder proyek ini ke repository tersebut (pastikan folder `.github/workflows/build-apk.yml` ikut ter-upload).
3. Buka tab **Actions** di repository GitHub kamu → pilih workflow **Build Android APK** → tunggu ±2 menit sampai centang hijau.
4. Klik hasil run tersebut → scroll ke bagian **Artifacts** → download **`VidCart-Autopilot-APK`** (di dalamnya ada `app-debug.apk`).
5. Kirim `app-debug.apk` ke HP Android kamu lalu install.

## Cara Pakai di HP Android

1. Buka **VidCart Autopilot** di HP.
2. Tap **Aksesibilitas** → aktifkan **VidCart Autopilot (Pengendali Layar)**.
3. Tap **Panel Melayang** → izinkan *Display over other apps* (agar tombol Pause/Lewati/Stop muncul di atas Shopee).
4. Tap **+ Tambah** untuk menambahkan antrean video (judul, kata kunci produk di Favorit Shopee, caption & hashtag).
5. Tap **Mulai di HP** — aplikasi akan membuka Shopee dan menjalankan langkah demi langkah.
6. Jika Shopee mengganti nama tombol saat update aplikasi, tap **Label UI** di kanan atas untuk menyesuaikan teks tombol tanpa perlu compile ulang APK.
