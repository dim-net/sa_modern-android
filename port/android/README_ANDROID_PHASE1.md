# sa_modern Android — Fase 1 (Build Native)

## Cara Memakai Paket Ini
1. Ekstrak seluruh isi zip ini ke root repositori `sa_modern/` (sehingga `port/android/` dan `port_linux_android_phase1.patch` berada di root repo).
2. Terapkan patch minimal ber-guard `__ANDROID__` ke `port/linux/`:
   ```bash
   git apply port_linux_android_phase1.patch
   ```
   *(Kalau tidak memakai git, gunakan `patch -p1 < port_linux_android_phase1.patch`.)*
3. Unduh dependensi native & salin Java `SDLActivity`:
   ```bash
   bash port/android/setup_deps.sh
   ```
4. Build APK debug (`arm64-v8a`, `minSdk 28`):
   ```bash
   cd port/android
   ./gradlew assembleDebug
   ```
   *(Jika `gradlew` belum ada, jalankan `gradle wrapper --gradle-version 8.7` atau buka folder `port/android` sekali di Android Studio.)*

## Catatan
- Seluruh 121 ikon HUD dari `touch.zip` sudah ikut dibundel di `port/android/app/src/main/assets/touch/` (siap dipakai Fase 3).
- Tidak ada file data game di dalam paket ini.
- Setelah build selesai atau bila muncul error, kirimkan log error/logcat agar kita perbaiki atau lanjut ke Fase 2.
