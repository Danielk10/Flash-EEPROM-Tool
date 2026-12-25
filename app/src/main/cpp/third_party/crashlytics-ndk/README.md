# Firebase Crashlytics NDK (riscv64)

Binarios `riscv64` compilados desde las fuentes oficiales de [firebase-android-sdk](https://github.com/firebase/firebase-android-sdk/tree/main/firebase-crashlytics-ndk) (`firebase-crashlytics-ndk` 21.1.1, licencia Apache 2.0) y sus submódulos fijados:

- `crashpad`: `21a20ef8adf3949de8dd65758a16f83aab344b3c` (Apache 2.0)
- `mini_chromium`: `7477036e238e54f220bed206f71036db8064dd34` (BSD 3-Clause)
- `linux-syscall-support`: `ed31caa60f20a4f6569883b2d752ef7522de51e0` (BSD 3-Clause)

El AAR oficial de `com.google.firebase:firebase-crashlytics-ndk:21.1.1` incluye `armeabi-v7a`, `arm64-v8a`, `x86` y `x86_64`, pero omite `riscv64`. El script [build_crashlytics_riscv64.sh](../../../../../../tools/ndk/build_crashlytics_riscv64.sh) aplica únicamente el mapeo `CURRENT_ABI "riscv64"` / `kUse64Bit = true` en `abi.h` y compila los cuatro binarios con NDK r30 (`android-36`, páginas de 16 KiB). El texto de la licencia Apache 2.0 se distribuye en [`assets/espflasher/LICENSE`](../../../assets/espflasher/LICENSE).
