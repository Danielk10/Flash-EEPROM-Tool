# Flash SPI Tool v1.9.29 (versionCode 115) — Wortise y Pase Pro renovable

Fecha / Date: 4 de diciembre de 2026 / December 4, 2026

> **Publicado / Published:** compilado y firmado con el SDK de Android. Publicado en la pista de producción de Google Play Store.

---

## 🇪🇸 Español

### 📌 Resumen

La publicidad pasa a **Wortise** como mediación de AdMob y queda configurada en **modo producción**, sin bloques de prueba. El Pase Pro de 15 minutos ahora puede renovarse con un video bonificado aunque ya haya un pase activo, y el menú muestra un contador en vivo. El banner adaptativo recupera el ancho completo y 50 dp.

### 🛠️ Cambios

- **Wortise:** integración del SDK de mediación para banner, intersticial, nativo y video recompensado.
- **Producción:** bloques reales de Wortise en todas las compilaciones; se eliminan el modo de prueba y los identificadores `test-*`.
- **Pase Pro:** el video bonificado se desbloquea con un pase activo y el contador se actualiza en vivo.
- **Banner:** ancho completo y 50 dp, con recarga controlada.
- **Privacidad:** se mantiene el flujo UMP antes de solicitar anuncios.

### ✅ Validación

- `:app:assembleRelease` y `:app:bundleRelease` correctos con `compileSdk 37`, `buildTools 37.0.0`, `NDK 30.0.14904198`, `targetSdk 37` y `minSdk 24`.
- APK y AAB firmados para producción.
- `versionCode 115` y `versionName 1.9.29`; ABIs `arm64-v8a` y `armeabi-v7a`.
- Instalación verificada por ADB en TECNO BF7 (Android 12).
- AAB publicado en Google Play, track `production`, estado `completed` (100 %).

---

## 🇺🇸 English

### 📌 Overview

Advertising moves to **Wortise** as the AdMob mediation layer and is configured in **production mode**, without test ad units. The 15-minute Pro Pass can now be renewed with a rewarded video even while a pass is active, and the menu shows a live countdown. The adaptive banner regains full width and 50 dp.

### 🛠️ Changes

- **Wortise:** integration of the mediation SDK for banner, interstitial, native, and rewarded ads.
- **Production:** real Wortise ad units in every build; test mode and `test-*` identifiers are removed.
- **Pro Pass:** rewarded video is available with an active pass, and the countdown updates live.
- **Banner:** full width and 50 dp, with controlled reloading.
- **Privacy:** the UMP flow remains in place before any ad request.

### ✅ Validation

- `:app:assembleRelease` and `:app:bundleRelease` succeed with `compileSdk 37`, `buildTools 37.0.0`, `NDK 30.0.14904198`, `targetSdk 37`, and `minSdk 24`.
- APK and AAB signed for production.
- `versionCode 115` and `versionName 1.9.29`; `arm64-v8a` and `armeabi-v7a` ABIs.
- Installation verified over ADB on TECNO BF7 (Android 12).
- AAB published to Google Play, `production` track, `completed` status (100%).
