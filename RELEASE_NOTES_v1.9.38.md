# Flash SPI Tool v1.9.38 (versionCode 124) — estabilidad del visor hexadecimal, temas MaterialComponents y servicio en primer plano

Fecha / Date: 22 de diciembre de 2026 / December 22, 2026

> **Publicado / Published:** compilado y firmado con el SDK de Android. Publicado en Google Play y GitHub Releases.

---

## 🇪🇸 Español

### 📌 Resumen

Esta versión consolida la corrección del cierre del **visor hexadecimal** (`HexViewerActivity`), unifica el tema oscuro **MaterialComponents** en todas las pantallas secundarias para evitar errores de inflado (`IllegalArgumentException`) y corrige la condición de carrera en el **servicio en primer plano** (`FlashromOperationService`) que causaba `ForegroundServiceDidNotStartInTimeException` en operaciones rápidas o abortadas.

### 🛠️ Cambios

- **Visor hexadecimal (`HexViewerActivity`):**
  - Mantiene el tema `Theme.FlashSPITool.HexViewer` (ahora derivado de `Theme.FlashSPITool.ActionBar`, basado en `Theme.MaterialComponents.DayNight.DarkActionBar`).
  - Maneja de forma segura volcados vacíos o de tamaño 0 en `MappedFileSource` y `loadDataFromIntent()` (evitando fallos de `FileChannel.map` y accesos fuera de rango).
  - Valida límites de offset y longitud en `MappedFileSource.read()` y `ByteArraySource.read()`.
  - Sanitiza el nombre temporal de caché al abrir archivos externos mediante URI.
- **Temas MaterialComponents en actividades secundarias (Issues #103, #104, #109):**
  - Nuevo tema compartido `Theme.FlashSPITool.ActionBar` en `themes.xml`.
  - Asignado en `AndroidManifest.xml` a `HexDiffActivity`, `Sha256Activity`, `PolicyActivity` y `HexViewerActivity` (vía `Theme.FlashSPITool.HexViewer`), eliminando el uso restante de `Theme.AppCompat.Light.DarkActionBar` junto a estilos `Widget.FlashSPITool.Button` (heredados de `Widget.MaterialComponents`).
- **Servicio en primer plano (`FlashromOperationService`, Issues #105, #106, #107, #108, #110, #111):**
  - Nueva máquina de estados `LifecycleState` para evitar llamadas duplicadas a `startForegroundService()` y no invocar `stopService()` mientras un arranque anterior sigue en cola.
  - `onStartCommand()` llama siempre a `startForeground()` antes de detenerse si la operación ya finalizó, cumpliendo el contrato de Android 8–16.
  - Se elimina el arranque redundante del servicio en `MainActivity.onProcessStarted()`.
  - Se agregan pruebas unitarias en `FlashromOperationServiceTest`.
- **Versión:** `versionCode 124`, `versionName 1.9.38`.

### ✅ Validación

- Compilación y firma de `assembleRelease` y `bundleRelease` con el SDK de Android.
- Pruebas unitarias (`testDebugUnitTest`), incluyendo `FlashromOperationServiceTest`.
- Verificación de `versionCode 124` y publicación en Google Play y GitHub Releases.

---

## 🇺🇸 English

### 📌 Overview

This release consolidates the **hex viewer** (`HexViewerActivity`) crash fix, unifies the dark **MaterialComponents** theme across all secondary screens to prevent inflation crashes (`IllegalArgumentException`), and fixes the **foreground service** (`FlashromOperationService`) race condition that caused `ForegroundServiceDidNotStartInTimeException` on fast or aborted operations.

### 🛠️ Changes

- **Hex viewer (`HexViewerActivity`):**
  - Keeps `Theme.FlashSPITool.HexViewer` (now derived from `Theme.FlashSPITool.ActionBar`, based on `Theme.MaterialComponents.DayNight.DarkActionBar`).
  - Safely handles empty (0-byte) dumps in `MappedFileSource` and `loadDataFromIntent()` (avoiding `FileChannel.map` and out-of-bounds issues).
  - Validates offset and length bounds in `MappedFileSource.read()` and `ByteArraySource.read()`.
  - Sanitizes cache filenames when opening external files via URI.
- **MaterialComponents themes on secondary activities (Issues #103, #104, #109):**
  - Added shared `Theme.FlashSPITool.ActionBar` in `themes.xml`.
  - Applied in `AndroidManifest.xml` to `HexDiffActivity`, `Sha256Activity`, `PolicyActivity`, and `HexViewerActivity` (via `Theme.FlashSPITool.HexViewer`), removing remaining `Theme.AppCompat.Light.DarkActionBar` usages paired with `Widget.FlashSPITool.Button` (`Widget.MaterialComponents`).
- **Foreground service (`FlashromOperationService`, Issues #105, #106, #107, #108, #110, #111):**
  - Added `LifecycleState` state machine to avoid duplicate `startForegroundService()` calls and avoid calling `stopService()` while a previous start is still queued.
  - `onStartCommand()` now always calls `startForeground()` before stopping when an operation has already finished, satisfying Android 8–16 foreground service requirements.
  - Removed the redundant service start call inside `MainActivity.onProcessStarted()`.
  - Added unit tests in `FlashromOperationServiceTest`.
- **Version:** `versionCode 124`, `versionName 1.9.38`.

### ✅ Validation

- `assembleRelease` and `bundleRelease` compiled and signed with the Android SDK.
- Unit tests (`testDebugUnitTest`), including `FlashromOperationServiceTest`.
- Verified `versionCode 124` before publishing to Google Play and GitHub Releases.
