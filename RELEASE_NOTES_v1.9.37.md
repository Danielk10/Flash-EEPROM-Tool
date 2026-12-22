# Flash SPI Tool v1.9.37 (versionCode 123) — corrección del visor hexadecimal con tema MaterialComponents

Fecha / Date: 22 de diciembre de 2026 / December 22, 2026

> **Publicado / Published:** compilado y firmado con el SDK de Android. Publicado en Google Play y GitHub Releases.

---

## 🇪🇸 Español

### 📌 Resumen

Esta versión corrige el cierre inesperado del **visor hexadecimal** (`HexViewerActivity`) al abrirse con un tema basado en `AppCompat`. La actividad utiliza `MaterialButton` y `MaterialAlertDialogBuilder`, que requieren un tema de **MaterialComponents**; el inflado del layout lanzaba `IllegalArgumentException` y cerraba la pantalla. Ahora el visor usa un tema propio basado en `Theme.MaterialComponents.DayNight.DarkActionBar` con los colores y la barra de estado de la aplicación.

### 🛠️ Cambios

- **Corrección del visor hexadecimal:**
  - `AndroidManifest.xml` asigna a `HexViewerActivity` el nuevo tema `Theme.FlashSPITool.HexViewer` en lugar de `Theme.AppCompat.Light.DarkActionBar`.
  - `themes.xml` define `Theme.FlashSPITool.HexViewer`, heredando de `Theme.MaterialComponents.DayNight.DarkActionBar` y conservando la paleta, la barra de estado, el fondo oscuro y los colores de texto de la aplicación.
  - Se evita el `IllegalArgumentException` al inflar `MaterialButton` y al construir diálogos con `MaterialAlertDialogBuilder`.
- **Versión:** `versionCode 123`, `versionName 1.9.37`.

### ✅ Validación

- Compilación y firma de `assembleRelease` y `bundleRelease` con el SDK de Android.
- Pruebas unitarias (`testDebugUnitTest`) y `lintDebug` sin errores.
- Verificación de firma del AAB/APK y comprobación de `versionCode 123` antes de publicar.

---

## 🇺🇸 English

### 📌 Overview

This release fixes the unexpected crash of the **hex viewer** (`HexViewerActivity`) when opened with an `AppCompat`-based theme. The activity uses `MaterialButton` and `MaterialAlertDialogBuilder`, which require a **MaterialComponents** theme; layout inflation threw `IllegalArgumentException` and closed the screen. The viewer now uses a dedicated theme based on `Theme.MaterialComponents.DayNight.DarkActionBar` with the application's colors and status bar.

### 🛠️ Changes

- **Hex viewer fix:**
  - `AndroidManifest.xml` assigns the new `Theme.FlashSPITool.HexViewer` theme to `HexViewerActivity` instead of `Theme.AppCompat.Light.DarkActionBar`.
  - `themes.xml` defines `Theme.FlashSPITool.HexViewer`, inheriting from `Theme.MaterialComponents.DayNight.DarkActionBar` and preserving the app's palette, status bar, dark background, and text colors.
  - Prevents `IllegalArgumentException` when inflating `MaterialButton` and building dialogs with `MaterialAlertDialogBuilder`.
- **Version:** `versionCode 123`, `versionName 1.9.37`.

### ✅ Validation

- `assembleRelease` and `bundleRelease` builds compiled and signed with the Android SDK.
- Unit tests (`testDebugUnitTest`) and `lintDebug` completed without errors.
- AAB/APK signature verified and `versionCode 123` confirmed before publishing.
