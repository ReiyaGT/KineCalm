# KineCalm

Penanda gerak (titik tersebar di layar) untuk mengurangi motion sickness, mirip KineStop / Vehicle Motion Cues iOS.
Tanpa permission INTERNET, jadi tidak ada data yang bisa keluar dari HP.

## Cara kerja

- **Mesin utama: Tampil di atas aplikasi lain** (`OverlayService`, foreground service + `SYSTEM_ALERT_WINDOW`).
- **Cadangan: Aksesibilitas** (`MotionCueService`). Dormant kecuali dibutuhkan:
  - Mode *Otomatis* (default): Appear on top dulu; Aksesibilitas hanya mengambil alih jika izin belum diberikan atau overlay gagal dipasang.
  - Mode *Hanya Appear on top* / *Hanya Aksesibilitas* untuk memaksa salah satunya (misal kalau overlay terasa bermasalah di HP kamu).
- **Pola**: kisi titik miring ~4.4° seperti KineStop, bergeser **tanpa batas** (di-wrap), jadi kalau HP terus berputar titik terus mengalir.
  - Rotasi (gyro): yaw dan pitch menggerakkan titik berlawanan arah.
  - Percepatan: integrator bocor, percepatan yang berkelanjutan menghasilkan aliran berkelanjutan.
- **Kejut**: komponen frekuensi tinggi percepatan (high-pass ~0.3 s). Gerakan mulus tidak melewati filter ini; hentakan membuat titik membesar (hingga 4x) lalu mengecil ~0.7 s setelah kejut hilang.

Konstanta untuk dituning: `CueController.kt` (gain, tau, ambang) dan `CueOverlayView.kt` (jarak titik, kemiringan, skala maksimum).

## 1. Buat keystore (sekali saja)

```
keytool -genkeypair -v -keystore kinecalm.jks -alias kinecalm -keyalg RSA -keysize 2048 -validity 10000
```

Pakai password yang SAMA untuk keystore dan key (default PKCS12 memang mengharuskan itu).
Simpan `kinecalm.jks` dan password di tempat aman. Jangan di-commit (sudah ada di `.gitignore`).
Kalau keystore hilang, update tidak bisa dipasang di atas versi lama.

Ubah ke base64 dan salin ke clipboard (jalan di cmd Windows):

```
powershell -command "[Convert]::ToBase64String([IO.File]::ReadAllBytes('kinecalm.jks'))" | clip
```

## 2. Isi GitHub Secrets

Repo -> Settings -> Secrets and variables -> Actions -> New repository secret:

| Nama | Isi |
|---|---|
| `KEYSTORE_BASE64` | hasil base64 di atas |
| `KEYSTORE_PASSWORD` | password keystore |
| `KEY_ALIAS` | `kinecalm` |
| `KEY_PASSWORD` | password key (sama dengan keystore) |

## 3. Push dan rilis lewat tag

```
git init
git add .
git commit -m "Initial commit"
git branch -M main
git remote add origin https://github.com/USERNAME/kinecalm.git
git push -u origin main

git tag v0.1.0
git push origin v0.1.0
```

Actions akan build, menandatangani, dan melampirkan `KineCalm-0.1.0.apk` ke GitHub Release.

- `versionName` = tag tanpa `v` (mis. `0.1.0`, atau `0.2.0-beta.1` untuk pre-release).
- `versionCode` = `major*10000 + minor*100 + patch` (jaga minor dan patch di bawah 100).

## 4. Pemakaian di HP

1. Pasang APK dari halaman Release.
2. Buka aplikasi, tekan **Izinkan Tampil di atas aplikasi lain** dan aktifkan untuk KineCalm.
3. Izinkan notifikasi (Android 13+) supaya tombol Hentikan di notifikasi terlihat.
4. Tekan **Mulai** sebelum perjalanan. Hentikan lewat tombol di aplikasi atau notifikasi.
5. (Opsional) Cadangan: Android 13+: Info aplikasi -> menu titik tiga -> *Allow restricted settings*, lalu Pengaturan -> Aksesibilitas -> KineCalm -> aktifkan.
6. Matikan optimasi baterai untuk KineCalm (lihat dontkillmyapp.com).

## Build lokal (opsional)

Butuh JDK 17, Android SDK 34, dan Gradle 8.9:

```
gradle assembleRelease -PappVersionName=0.1.0 -PappVersionCode=100
```
