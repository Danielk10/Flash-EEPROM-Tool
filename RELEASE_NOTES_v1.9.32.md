# Flash SPI Tool v1.9.32 (versionCode 118) — flashrom 2.0 en ARM64, bus local y Pase Pro sin segundero

Fecha / Date: 13 de diciembre de 2026 / December 13, 2026

> **Publicado / Published:** compilado y firmado con el SDK de Android. Publicado en la pista de producción de Google Play Store y en GitHub Releases.

---

## 🇪🇸 Español

### 📌 Resumen

Esta versión actualiza el motor nativo de 64 bits (`arm64-v8a`) a **flashrom 2.0.0-devel** con 34 programadores (añadiendo 8 backends PCI e I2C/DDC y soporte de bus local en la app), limpia las rutas `RUNPATH` de los binarios ARM64 y los assets sin uso en runtime, y retira el segundero del contador del Pase Pro manteniendo el pase de 15 minutos sin cambios.

### 🛠️ Cambios

- **Motor nativo ARM64 (`arm64-v8a`):** actualizado a `flashrom 2.0.0-devel` (34 programadores), `libusb 1.0.30` (parche `ANDROID_USB_FD` verificado), `libftdi 1.6rc1`, `libpci 3.15.0`, `libjaylink 0.5.0` y `libz 1.4` con alineación a 16 KB. La ABI de 32 bits (`armeabi-v7a`) se mantiene intacta.
- **Limpieza de `RUNPATH` y assets:** eliminadas todas las entradas `RUNPATH` de Termux en `jniLibs/arm64-v8a/` y retirados de `assets` los archivos sin uso en ejecución (`man`, `bash-completion`, ejemplos de `libftdi` y `.la`).
- **Programadores de bus local:** `UsbController` y `MainActivity` permiten probar, leer, escribir, borrar y ejecutar comandos `-p` con backends PCI/I2C-DDC/MTD/paralelo sin exigir un dispositivo USB conectado.
- **Pase Pro:** eliminado el segundero del contador en el menú superior; ahora muestra horas/minutos (`14m`, `< 1m`, `1h 15m`) y mantiene intacto el desbloqueo de 15 minutos con video bonificado.
- **Versión:** `versionCode 118`, `versionName 1.9.32`.

### ✅ Validación

- `:app:test`, `:app:assembleRelease` y `:app:bundleRelease` correctos con `compileSdk 37`, `buildTools 37.0.0`, `NDK 30.0.14904198`, `targetSdk 37` y `minSdk 24`.
- Verificados 0 `RUNPATH`/`RPATH` y alineación `0x4000` (16 KB) en `arm64-v8a`, además del análisis de dependencias en 32 y 64 bits.
- Emulador flashrom validado (SERPROG, Bus Pirate, SPIDriver, CH341A, FT232H y MX25L128 de 16 MB).

---

## 🇺🇸 English

### 📌 Overview

This release upgrades the 64-bit (`arm64-v8a`) native engine to **flashrom 2.0.0-devel** with 34 programmers (adding 8 PCI and I2C/DDC backends plus local-bus support in the app), strips `RUNPATH` entries from ARM64 binaries and unused runtime assets, and removes the seconds counter from the Pro Pass display while keeping the 15-minute pass behavior unchanged.

### 🛠️ Changes

- **ARM64 native engine (`arm64-v8a`):** updated to `flashrom 2.0.0-devel` (34 programmers), `libusb 1.0.30` (verified `ANDROID_USB_FD` patch), `libftdi 1.6rc1`, `libpci 3.15.0`, `libjaylink 0.5.0`, and `libz 1.4` with 16 KB page alignment. The 32-bit ABI (`armeabi-v7a`) remains untouched.
- **`RUNPATH` & asset cleanup:** removed all Termux `RUNPATH` entries from `jniLibs/arm64-v8a/` and pruned unused runtime files from `assets` (`man`, `bash-completion`, `libftdi` examples, and `.la`).
- **Local-bus programmers:** `UsbController` and `MainActivity` allow probing, reading, writing, erasing, and running manual `-p` commands for PCI/I2C-DDC/MTD/parallel backends without requiring a USB device.
- **Pro Pass:** removed the seconds readout from the toolbar timer; it now displays hours/minutes (`14m`, `< 1m`, `1h 15m`) while keeping the 15-minute rewarded-video pass unchanged.
- **Version:** `versionCode 118`, `versionName 1.9.32`.

### ✅ Validation

- `:app:test`, `:app:assembleRelease`, and `:app:bundleRelease` succeed with `compileSdk 37`, `buildTools 37.0.0`, `NDK 30.0.14904198`, `targetSdk 37`, and `minSdk 24`.
- Verified 0 `RUNPATH`/`RPATH` entries and `0x4000` (16 KB) alignment in `arm64-v8a`, plus 32/64-bit dependency checks.
- flashrom emulator validated (SERPROG, Bus Pirate, SPIDriver, CH341A, FT232H, and 16 MB MX25L128).
