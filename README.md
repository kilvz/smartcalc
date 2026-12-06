# SmartCalc 2.4 (native Android) — Sichat di balik kalkulator

Aplikasi Android native: tampil sebagai kalkulator fungsional, dan berubah
menjadi aplikasi chat (gaya WhatsApp) saat PIN yang benar dimasukkan.

## Info build

- Package: `com.smarcalc.not`
- Label: SmartCalc
- Versi: 2.4 (versionCode 6)
- minSdk 24 (Android 7.0), targetSdk 34
- APK: `SmartCalc-2.4-arm64.apk` / `SmartCalc-2.4-arm32.apk`, release signed
- Unduh: https://samrtcalc.alwaysdata.net/

## Cara pakai

1. Pertama kali: buka aplikasi (kalkulator biasa), ketik 4 angka apa pun lalu **=**
   untuk membuka pendaftaran akun (nomor HP + password + PIN).
2. Setelah akun dibuat, kalkulator memakai **PIN pilihan Anda**: ketik PIN + **=**
   untuk membuka chat.
3. Instal ulang: masukkan nomor & PIN yang sama untuk login kembali. Jika PIN
   berbeda, server menawarkan reset chat (data server untuk nomor itu dihapus).
3. Di dalam chat:
   - `📹` = panggilan video
   - `😊` = panel emoji / stiker
   - `+ Impor` = impor stiker (buka folder WhatsApp Stickers atau file WebP/PNG)
   - `+` = tambah kontak
   - ⚙ = Pengaturan (tema, TTL pesan, batas lihat, PIN)
4. Back dari daftar chat kembali ke kalkulator.

PIN default: **1234** (ganti di Pengaturan).

## Fitur v2

- **Stiker & emoji**: panel emoji 7 kolom, stiker WebP animasi, impor
  banyak file sekaligus. Stiker dikirim sebagai base64 lewat server
  (maks 700 KB) sehingga diterima lawan chat.
- **Video call WebRTC**: 1280×720 @30fps, bitrate adaptif sampai 2,5 Mbps,
  degradasi MAINTAIN_RESOLUTION, dukungan H264/VP8 hardware, kontrol mute,
  ganti kamera, dan tombol akhiri.
- **Tema**: Hijau (WhatsApp), Gelap, Biru, Ungu, Senja.
- **Hapus pesan otomatis**: 30 detik, 1, 3, 5, 10, 30 menit, 1 jam, 24 jam,
  atau custom (detik). Dihapus di perangkat pengirim & penerima; server juga
  menjadwalkan penghapusan dan menyiarkan `message-deleted`.
- **Sekali lihat**: tanpa batas, 1×, 2×, atau custom. Pesan disamarkan
  ("🔒 Ketuk untuk lihat") dan dihapus setelah batas tercapai; server
  men-decrement lewat event `message-viewed`.
- **Auto-update**: tombol "Periksa Update" di Pengaturan + cek otomatis tiap 6 jam; unduh APK sesuai ABI, verifikasi MD5, lalu buka installer Android.
- **Server di-hide**: kolom URL server dihapus dari Pengaturan; server
  dikunci ke backend kilvrelay.

## Screenshot prevention

Build release memasang `FLAG_SECURE` di semua layar:

- screenshot & screen recording diblokir (`adb screencap` = 0 byte / hitam),
- preview Recent Apps disembunyikan.

## Backend

- Node.js + Socket.io: `~/sichat/server.js` di `ssh-samrtcalc.alwaysdata.net`,
  publik di `https://samrtcalc.alwaysdata.net` (health: `/api/health`).
  Site alwaysdata tipe Node.js, command `node server.js`, working dir
  `/home/samrtcalc/sichat`.
- Endpoint baru v2: TTL per pesan, `message-viewed`, `message-deleted`,
  payload stiker (`type=sticker`, `data=base64`), `clientId` untuk
  rekonsiliasi ID pesan.
- APK + landing page dilayani Express dari `~/www`; web client di `/sichat/`.

## Build ulang

```bash
cd SmartCalc
ANDROID_HOME=/opt/android-sdk gradle :app:assembleRelease
# hasil: app/build/outputs/apk/release/app-release.apk
```

Keystore: `smartcalc-release.jks` (alias `smartcalc`).
