# Takoyaki AA — Android APK (Mode Offline + Manual Sync)

Aplikasi Android native (Kotlin + Jetpack Compose + SQLite) untuk pencatatan pesanan **Takoyaki AA** yang bisa berjalan **100% offline tanpa internet**, dan memiliki tombol **🔄 Sync** manual untuk sinkronisasi dengan server web `https://aaway.online/takoyaki-aa`.

## Fitur Utama
- **Mode Offline Penuh (SQLite Lokal)**:
  - Catat order, atur saos (Mayonase, Saos Tomat, Saos Pedas, Katsuobushi), hitung total otomatis, tandai **✓ Selesai**, **💵 Cash**, **🏦 Transfer**, lihat **Order Selesai** (lengkap dengan waktu pesan, waktu selesai, dan durasi proses dalam menit), **Dapur & Rekap**, serta **Kelola Menu** tanpa koneksi internet.
- **Tombol Manual Sync (`🔄 Sync`)**:
  - Mengirim order baru/edit/hapus yang dibuat saat offline ke server web.
  - Mengambil pembaruan menu & order dari server web.
  - Jika data lokal dan web sudah sama persis, menampilkan status: **`✅ Data sudah up-to-date (sudah terbaru)`**.
  - Jika tidak ada internet, menampilkan pesan yang jelas tanpa mengganggu data lokal.

## Build APK Otomatis (GitHub Actions)
Setiap push ke branch `main` otomatis menjalankan `.github/workflows/build-apk.yml` untuk membangun `Takoyaki-AA.apk` dan mengunggahnya ke **GitHub Releases** (`latest`).
