# Flash SPI Tool v1.9.36 (versionCode 122) — soporte de EEPROM I2C 24Cxx (ch341eeprom) y motor ARM64 actualizado

Fecha / Date: 21 de diciembre de 2026 / December 21, 2026

> **Publicado / Published:** compilado y firmado con el SDK de Android. Publicado en Google Play y GitHub Releases.

---

## 🇪🇸 Español

### 📌 Resumen

Esta versión incorpora **soporte nativo para memorias EEPROM I2C serie 24Cxx** (`24C01`–`24C1024`) mediante la herramienta **`ch341eeprom`** sobre el mismo programador CH341A en arquitectura **`arm64-v8a`**, actualiza las librerías nativas de 64 bits (**OpenSSL 4 / `libcrypto.so.4`**, `flashrom` y `pyftdi1`), integra el flujo en la terminal y en el servicio en primer plano, amplía el emulador local con validación automatizada para los 11 modelos 24Cxx y actualiza la documentación y localización en los **5 idiomas**.

### 🛠️ Cambios

- **Soporte de EEPROM I2C serie 24Cxx (`ch341eeprom`, solo `arm64-v8a`):**
  - Empaquetado del binario nativo `ch341eeprom` como `libch341eeprom.so` para `arm64-v8a` (con encabezado `ch341eeprom.h` instalado en `app/src/main/cpp/include` y `fake_root*`); `armeabi-v7a` (32 bits) aún no está soportado y la app informa claramente cuando no está disponible.
  - Ejecución directa desde la terminal interactiva (`ch341eeprom -s <modelo> -r|-w|-V|-e <archivo>`, además de los alias `ch341eeprom_bin` y `libch341eeprom.so`) para los 11 modelos: `24c01`, `24c02`, `24c04`, `24c08`, `24c16`, `24c32`, `24c64`, `24c128`, `24c256`, `24c512` y `24c1024`.
  - Nuevo método `FlashromExecutor.executeCh341Eeprom(...)` sin PTY y con inyección del descriptor USB del CH341A vía JNI.
  - Integración en `MainActivity` con comprobaciones de disponibilidad por ABI, conexión USB, concurrencia y notificación descriptiva en `FlashromOperationService` (lectura, escritura, verificación y borrado).
  - Detección segura de archivos de salida tras lectura: como `ch341eeprom` devuelve código `0` incluso ante errores, solo se marcan como ROM activa los archivos realmente generados.
  - Enlace dinámico opcional en `AssetHelper` para `libch341eeprom.so` y `libcrypto.so.4` sin romper instalaciones de 32 bits.
  - Eliminación de `RPATH`/`RUNPATH` embebido en `build_ch341eeprom_custom.sh` mediante `patchelf` y verificación automática en compilación.
- **Actualización del motor nativo ARM64 y dependencias:**
  - Actualización de `libflashrom_bin.so`, `libpyftdi1.so`, `libcrypto_3.so` y adición de `libcrypto_4.so` (OpenSSL 4) en `arm64-v8a`, alineando `fake_root_64_bit` y `libs_64`.
  - Limpieza de encabezados duplicados antiguos `app/src/main/cpp/include/pciutils/`.
  - Actualización de `REPORTE_ANALISIS_DEPENDENCIAS.md` reflejando los 26 archivos ELF verificados en `arm64-v8a` y 24 en `armeabi-v7a`.
- **Interfaz, ayuda y localización (5 idiomas):**
  - Actualización de `str_about_html`, notas de pinout CH341A, ayuda de la terminal (`help`), sugerencia de entrada y mensajes de error/uso para `ch341eeprom` en `values`, `values-es`, `values-zh`, `values-zh-rCN` y `values-zh-rTW`.
  - Paridad verificada: **456 claves**, 0 duplicados en los 5 archivos `strings.xml`.
- **Emulador local y pruebas:**
  - Extensión de `emulador_flashrom` con emulación de **EEPROM I2C 24Cxx** independiente de la flash SPI (opciones `--eeprom-size`, `--eeprom-file`, `--eeprom-save`, además de `--flash` y `--save`).
  - Mejora del parche local de `libusb` (`emulador_flashrom/patch_libusb_local.py`) para transferencias de control y lecturas IN diferidas con `poll`, evitando deadlocks con `ch341eeprom`.
  - Nuevo script `emulador_flashrom/test_ch341eeprom.sh` que valida escritura, verificación (OK y fallo), lectura y borrado en los 11 chips 24Cxx.
  - Actualización de `README.md`, `GUIA_USO_EMULADOR.md`, `emulador_flashrom/README.md` y guías técnicas vigentes.
- **Versión:** `versionCode 122`, `versionName 1.9.36`.

### ✅ Validación

- **184 pruebas unitarias** superadas con 0 fallos y 0 errores (`testDebugUnitTest`), incluyendo las nuevas pruebas de reconocimiento de comandos `ch341eeprom` y ayuda localizada en `TerminalExecutorTest`.
- `lintDebug` sin errores.
- Suite de emulación local:
  - `test_all_devices.sh`: **5/5** dispositivos (Serprog, Bus Pirate, SPIDriver, CH341A y FTDI FT232H).
  - `test_multifile_regions.sh`: **4/4** operaciones por regiones (lectura, escritura, verificación y extracción).
  - `test_ch341eeprom.sh`: **11/11** modelos EEPROM 24Cxx (`24c01`–`24c1024`) validados en escritura, verificación OK/fallo, lectura y borrado.
- Compilaciones `assembleRelease` y `bundleRelease` completadas y verificadas.

---

## 🇺🇸 English

### 📌 Overview

This release adds **native support for 24Cxx series I2C EEPROMs** (`24C01`–`24C1024`) via the bundled **`ch341eeprom`** tool over the same CH341A USB programmer on **`arm64-v8a`**, updates the 64-bit native libraries (**OpenSSL 4 / `libcrypto.so.4`**, `flashrom`, and `pyftdi1`), integrates execution into the interactive terminal and foreground service, extends the local emulator with automated validation for all 11 24Cxx chips, and updates documentation and localization across all **5 languages**.

### 🛠️ Changes

- **24Cxx I2C EEPROM support (`ch341eeprom`, `arm64-v8a` only):**
  - Bundled native `ch341eeprom` binary as `libch341eeprom.so` for `arm64-v8a` (with `ch341eeprom.h` installed under `app/src/main/cpp/include` and `fake_root*`); `armeabi-v7a` (32-bit) is not supported yet and reports availability clearly.
  - Direct execution from the interactive terminal (`ch341eeprom -s <model> -r|-w|-V|-e <file>`, plus `ch341eeprom_bin` and `libch341eeprom.so` aliases) for all 11 models: `24c01`, `24c02`, `24c04`, `24c08`, `24c16`, `24c32`, `24c64`, `24c128`, `24c256`, `24c512`, and `24c1024`.
  - New `FlashromExecutor.executeCh341Eeprom(...)` helper without PTY, reusing the JNI-injected CH341A USB file descriptor.
  - Wired into `MainActivity` with ABI availability, USB connection, and concurrency checks, plus descriptive `FlashromOperationService` notifications for read, write, verify, and erase.
  - Safe active-ROM detection after reads: because `ch341eeprom` returns exit code `0` even on failure, only files that were actually created are marked active.
  - Optional runtime soname/binary linking in `AssetHelper` for `libch341eeprom.so` and `libcrypto.so.4` so 32-bit installs keep working cleanly.
  - Stripped embedded `RPATH`/`RUNPATH` in `build_ch341eeprom_custom.sh` via `patchelf` with an automated build check.
- **ARM64 native engine and dependency updates:**
  - Updated `libflashrom_bin.so`, `libpyftdi1.so`, `libcrypto_3.so`, and added `libcrypto_4.so` (OpenSSL 4) for `arm64-v8a`, keeping `fake_root_64_bit` and `libs_64` aligned.
  - Removed obsolete duplicate headers under `app/src/main/cpp/include/pciutils/`.
  - Updated `REPORTE_ANALISIS_DEPENDENCIAS.md` to reflect 26 verified ELF files in `arm64-v8a` and 24 in `armeabi-v7a`.
- **UI, help, and localization (5 languages):**
  - Updated `str_about_html`, CH341A pinout notes, terminal `help`, input hint, and `ch341eeprom` error/usage strings across `values`, `values-es`, `values-zh`, `values-zh-rCN`, and `values-zh-rTW`.
  - Verified parity: **456 keys**, 0 duplicates across all 5 `strings.xml` files.
- **Local emulator and tests:**
  - Extended `emulador_flashrom` with **24Cxx I2C EEPROM** emulation independent from SPI flash (`--eeprom-size`, `--eeprom-file`, `--eeprom-save`, plus `--flash` and `--save`).
  - Updated the local `libusb` patch (`emulador_flashrom/patch_libusb_local.py`) for control transfers and deferred `poll`-based IN reads to avoid deadlocks with `ch341eeprom`.
  - Added `emulador_flashrom/test_ch341eeprom.sh` validating write, verify (pass and mismatch detection), read, and erase across all 11 24Cxx models.
  - Updated `README.md`, `GUIA_USO_EMULADOR.md`, `emulador_flashrom/README.md`, and active technical docs.
- **Version:** `versionCode 122`, `versionName 1.9.36`.

### ✅ Validation

- **184 unit tests** passed with 0 failures and 0 errors (`testDebugUnitTest`), including new tests for `ch341eeprom` command matching and localized help in `TerminalExecutorTest`.
- `lintDebug` completed with no errors.
- Local emulator suites:
  - `test_all_devices.sh`: **5/5** devices (Serprog, Bus Pirate, SPIDriver, CH341A, and FTDI FT232H).
  - `test_multifile_regions.sh`: **4/4** region operations (read, write, verify, and extract).
  - `test_ch341eeprom.sh`: **11/11** 24Cxx EEPROM models (`24c01`–`24c1024`) validated for write, verify pass/fail, read, and erase.
- `assembleRelease` and `bundleRelease` builds completed and verified.
