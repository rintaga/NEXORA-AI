# SA Unreal Layer - Part 1 (build system + smoke test)

Plugin AML untuk GTA San Andreas Android v2.00, armeabi-v7a, C++17.
Part 1 hanya memverifikasi toolchain, pemuatan oleh AML, versi game, dan resolusi simbol. Belum ada hook.

## Penempatan

Letakkan folder `SAUnrealLayer/` di dalam `jni/` hasil ekstrak jni.zip, sejajar dengan `mod/` dan `aml-psdk/`:

    jni/
    ├── mod/            (amlmod.h, iaml.h, logger.cpp, config.cpp, isautils.h)
    ├── aml-psdk/
    └── SAUnrealLayer/
        ├── Android.mk
        ├── Application.mk
        ├── build.sh
        ├── include/game/GameVersion.h
        └── src/main.cpp

Android.mk mendeteksi lokasinya sendiri dan memakai `mod/logger.cpp` dan `mod/config.cpp` dari `jni/mod`. Tidak ada header yang disalin.
Dua cara build, keduanya valid:

- **build.sh (Termux):** memakai `SAUnrealLayer/Android.mk` langsung. `jni/Android.mk` lama tidak disentuh.
- **Aplikasi yang selalu membangun `jni/Android.mk` (mis. AML Compiler):** cadangkan `jni/Android.mk` lama, lalu salin `SAUnrealLayer/Android.mk` menjadi `jni/Android.mk`. Folder `SAUnrealLayer/` (src, include) tetap harus ada di dalam `jni/`. `Application.mk` boleh dibiarkan: flag penting (`-std=c++17`) sudah ada di Android.mk.

Jika struktur salah, build berhenti dengan pesan `SAUnrealLayer: ... tidak ditemukan` yang menyebut file mana yang kurang.

## Build (Termux)

    cd jni/SAUnrealLayer
    NDK_BUILD=/path/ke/ndk/ndk-build sh build.sh

Hasil: `build/libs/armeabi-v7a/libSAUnrealLayer.so`. Salin ke folder `mods/` game.
Bersihkan dengan `sh build.sh clean`.

Jika muncul peringatan `jobserver mkfifo ... No such file`, jalankan sekali `mkdir -p $PREFIX/tmp` di Termux. Itu hanya peringatan, build tetap lanjut.

## Dependency runtime

- libAML.so (sudah ada di APK).
- SAUtils (net.rusjj.gtasa.utils, v1.6): wajib untuk menu Display di Part 7. Tanpa SAUtils plugin tetap dimuat, hanya tanpa menu.
  Source-nya ada di `jni/mod/` (main.cpp, sautils.cpp, Android.mk).

## Membaca hasil smoke test

Setelah game dibuka sekali, buka file:

    /sdcard/Android/data/com.rockstargames.gtasa/files/SAUnrealLayer_report.txt

Baris `RESULT: OK (Part 1)` berarti plugin termuat, versi 2.00 terverifikasi, dan simbol ter-resolve.
Log yang sama keluar di logcat dengan tag `SAUnrealLayer`.
