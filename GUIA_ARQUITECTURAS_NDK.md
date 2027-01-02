# Guía de Compilación Multiarquitectura (GitHub 5 ABI y Google Play 4 ABI)

La app compila de forma uniforme los ocho motores nativos con **Android NDK r30** y alineación estricta de páginas de **16 KiB (`0x4000`)** para las cinco [ABI de Android](https://developer.android.com/ndk/guides/abis), sin dependencias ni scripts de Termux y sin bibliotecas de 4 KiB. Gradle compila el puente JNI (`libcurso.so`) y empaqueta los ejecutables de `app/src/main/jniLibs/<abi>`. La interfaz y la terminal usan exactamente los mismos archivos en `nativeLibraryDir`.

| ABI | Destino de Clang | API mínima | Distribución |
| --- | --- | --- | --- |
| `armeabi-v7a` | `armv7a-linux-androideabi24` | 24 | Google Play (AAB 4 ABI) y GitHub (APK/AAB 5 ABI) |
| `arm64-v8a` | `aarch64-linux-android24` | 24 | Google Play (AAB 4 ABI) y GitHub (APK/AAB 5 ABI) |
| `x86` | `i686-linux-android24` | 24 | Google Play (AAB 4 ABI) y GitHub (APK/AAB 5 ABI) |
| `x86_64` | `x86_64-linux-android24` | 24 | Google Play (AAB 4 ABI) y GitHub (APK/AAB 5 ABI) |
| `riscv64` | `riscv64-linux-android37` | 37 | GitHub (APK/AAB 5 ABI); Google Play limita actualmente `riscv64` a apps WearOS |

Desde la versión 2.2.7, el NDK r30 estable compila el puente JNI y el contador de DataStore para RISC-V a partir de la API 37. Los motores precompilados de esta arquitectura conservan su destino original de API 36.

## 1. Compilar los paquetes de la aplicación

En Linux x86_64 con JDK 21, los binarios de las cinco ABI ya están en el repositorio con paridad exacta (**27 bibliotecas por ABI**, todas alineadas a 16 KiB, incluidos OpenSSL 3.5.10 RPMC en `flashrom`, `ftdi_eeprom`, **CPython 3.14.11**, `libpyftdi1.so` y `libftdipp1_3.so`). Para firmar las variantes release se usa la configuración local de Gradle.

```bash
bash setup-sdk.sh
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-/tmp/android-sdk}"
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/30.0.16248370"
```

### A) Distribución completa de 5 ABI para GitHub (ARM32, ARM64, x86, x86_64 y RISC-V 64)

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug :app:lintVitalRelease
./gradlew :app:assembleDebug :app:assembleRelease :app:bundleRelease
python3 tools/ndk/check_elf.py /tmp/flashrom/outputs/apk/debug/app-debug.apk
python3 tools/ndk/check_elf.py /tmp/flashrom/outputs/apk/release/app-release.apk
python3 tools/ndk/check_elf.py /tmp/flashrom/outputs/bundle/release/app-release.aab
```

### B) Distribución de 4 ABI para Google Play (ARM32, ARM64, x86 y x86_64)

Mientras Google Play restrinja `riscv64` a WearOS (`403: riscv64 architecture is only supported for application targeting WearOS`), usa `-PincludeRiscv=false` para generar el AAB de producción de Google Play:

```bash
./gradlew -PincludeRiscv=false :app:bundleRelease
python3 tools/ndk/check_elf.py --without-riscv /tmp/flashrom/outputs/bundle/release/app-release.aab
```

## Recompilar solo flashrom

La versión 2.2.6 incorpora el [parche de progreso y Serprog](tools/ndk/flashrom-serprog-progress.patch) en el ejecutable y la biblioteca de cada ABI. Con el SDK y el NDK ya instalados, este comando conserva el resto de los motores y sus bibliotecas en `jniLibs`.

```bash
bash build_extra_abis.sh --flashrom-only armeabi-v7a arm64-v8a x86 x86_64 riscv64
```

El script verifica las descargas, aplica el parche a la revisión `430e63871e330b4e1be9f381c15d9e8c1f50c1ca` y comprueba la arquitectura, alineación ELF y rutas de enlazado. Guarda los dos paquetes de GitHub antes de generar el AAB de Play porque Gradle reutiliza la ruta del AAB.

## Recompilar los motores y dependencias nativas

Se necesitan Bash, Git, curl, tar, Perl, Python 3.9 o posterior, SWIG 4.2+, Meson, Ninja, Make, pkg-config, patch, binutils, patchelf, Flex, Bison y M4. La primera compilación descarga las fuentes y comprueba sus sumas SHA-256. MiniPro usa la revisión `3e2f491` de su repositorio Git.

```bash
export NATIVE_BUILD_DIR="${NATIVE_BUILD_DIR:-/tmp/flash-ndk-$UID}"
bash build_all_engines_android.sh
# O por paso individual:
bash build_extra_abis.sh armeabi-v7a arm64-v8a x86 x86_64 riscv64
bash tools/ndk/build_ftdi_eeprom.sh armeabi-v7a arm64-v8a x86 x86_64 riscv64
bash tools/ndk/build_python_ftdi.sh armeabi-v7a arm64-v8a x86 x86_64 riscv64
bash tools/ndk/build_crashlytics_riscv64.sh
```

- [build_extra_abis.sh](build_extra_abis.sh) compila de forma aislada y reproducible las cinco ABI (`libusb_1_0.so` parcheada para `ANDROID_USB_FD`, `libftdi1_2.so`, `libjaylink.so`, `libpci_3.so`, OpenSSL 3.5.10 `libcrypto.a` para `flashrom -Drpmc=enabled`, `libflashrom_1.so`, utilidades PCI y los ocho motores), enlazando contra la `libz.so` del sistema Android y exigiendo alineación `0x4000` (16 KiB) y cero `RPATH`/`RUNPATH`.
- [tools/ndk/build_ftdi_eeprom.sh](tools/ndk/build_ftdi_eeprom.sh) compila `libftdi_eeprom.so` (con `libconfuse 3.3` enlazada estáticamente) para las cinco ABI con alineación de 16 KiB.
- [tools/ndk/build_python_ftdi.sh](tools/ndk/build_python_ftdi.sh) compila `libftdipp1_3.so` (C++), **CPython 3.14.11** (`libpython3_14.so` con módulos C estándar + `libffi 3.5.2` + OpenSSL 3.5.10 estáticos, `libpython3_bin.so`, `assets/python/python314.zip`) y el enlace SWIG `pyftdi1` (`libpyftdi1.so` + `assets/python/site-packages/ftdi1.py`) en las cinco ABI con alineación de 16 KiB.
- [tools/ndk/abi.sh](tools/ndk/abi.sh) define el destino Clang, la clase ELF, la máquina y la plataforma por ABI.
- [tools/ndk/check_elf.py](tools/ndk/check_elf.py) comprueba todas las bibliotecas `.so` de cada ABI (arquitectura, intérprete, dependencias, alineación estricta `>= 16384` sin excepciones y paridad exacta de nombres de archivo entre todas las ABI del paquete).
- Para `riscv64`, CMake compila `libdatastore_shared_counter.so` desde [app/src/main/cpp/third_party/datastore](app/src/main/cpp/third_party/datastore/README.md) (AndroidX DataStore, Apache 2.0) y [tools/ndk/build_crashlytics_riscv64.sh](tools/ndk/build_crashlytics_riscv64.sh) compila las cuatro bibliotecas de [Firebase Crashlytics NDK 21.1.1](app/src/main/cpp/third_party/crashlytics-ndk/README.md) (`libcrashlytics.so`, `libcrashlytics-common.so`, `libcrashlytics-handler.so`, `libcrashlytics-trampoline.so`).

## Validar con Android y QEMU

Prepara dos directorios con las bibliotecas Bionic de imágenes oficiales Android (`system/bin/linker`, `system/lib`, `system/bin/linker64`, `system/lib64`). Instala `qemu-user` y `unzip`.

```bash
for artifact in /tmp/flashrom/outputs/apk/{debug/app-debug,release/app-release}.apk /tmp/flashrom/outputs/bundle/release/app-release.aab; do
    ANDROID_ABIS="armeabi-v7a arm64-v8a" bash emulador_flashrom/test_android_engines.sh /ruta/android-arm "$artifact"
    ANDROID_ABIS="x86 x86_64" bash emulador_flashrom/test_android_engines.sh /ruta/android-intel "$artifact"
done
```

La prueba compara los binarios y catálogos empaquetados y ejecuta `flashrom` dummy, `minipro`, `avrdude` dryrun, `memtool` sim, los tres motores 24xx y el validador de `espflasher`. Con una raíz Android RISC-V compatible y `qemu-riscv64` puede ejecutarse la misma suite con `ANDROID_ABIS=riscv64`.

## Estado de RISC-V 64 en Google Play

El AAB de cinco ABI supera la inspección completa de bibliotecas nativas (27/27 bibliotecas por ABI, 100 % a 16 KiB) y la comprobación de paridad de Google Play; la API de Google Play actualmente devuelve `403: riscv64 architecture is only supported for application targeting WearOS`. Por ello se mantiene la propiedad Gradle `-PincludeRiscv=false` para el AAB de Google Play y `-PincludeRiscv=true` (valor por defecto) para la distribución de 5 ABI en GitHub.
