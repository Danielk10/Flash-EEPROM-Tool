# Flash SPI Tool v1.9.30 (versionCode 116) — Nuevo ID de AdMob y Wortise aprobado

Fecha / Date: 5 de diciembre de 2026 / December 5, 2026

> **Publicado / Published:** compilado y firmado con el SDK de Android. Publicado en la pista de producción de Google Play Store.

---

## 🇪🇸 Español

### 📌 Resumen

Se actualiza la aplicación de **Google Mobile Ads** al nuevo ID aprobado y se confirma la app key de **Wortise** en modo producción. No hay cambios funcionales en la herramienta: la actualización es de configuración publicitaria y mantenimiento.

### 🛠️ Cambios

- **Google Mobile Ads:** nuevo `APPLICATION_ID` de la cuenta aprobada en `AndroidManifest.xml`.
- **Wortise:** app key de producción confirmada para la mediación de AdMob.
- **Producción:** sin bloques de prueba; se mantienen los bloques reales de banner, intersticial, nativo y video recompensado.
- **Privacidad:** se conserva el flujo UMP antes de solicitar anuncios.

### ✅ Validación

- `:app:assembleRelease` y `:app:bundleRelease` correctos con `compileSdk 37`, `buildTools 37.0.0`, `NDK 30.0.14904198`, `targetSdk 37` y `minSdk 24`.
- APK y AAB firmados para producción.
- `versionCode 116` y `versionName 1.9.30`; ABIs `arm64-v8a` y `armeabi-v7a`.
- AAB publicado en Google Play, track `production`, estado `completed` (100 %).

---

## 🇺🇸 English

### 📌 Overview

The **Google Mobile Ads** application ID is updated to the newly approved account, and the **Wortise** app key is confirmed in production mode. There are no functional changes to the tool: this release is advertising configuration and maintenance.

### 🛠️ Changes

- **Google Mobile Ads:** new `APPLICATION_ID` from the approved account in `AndroidManifest.xml`.
- **Wortise:** production app key confirmed for AdMob mediation.
- **Production:** no test units; the real banner, interstitial, native, and rewarded ad units remain in place.
- **Privacy:** the UMP flow remains in place before any ad request.

### ✅ Validation

- `:app:assembleRelease` and `:app:bundleRelease` succeed with `compileSdk 37`, `buildTools 37.0.0`, `NDK 30.0.14904198`, `targetSdk 37`, and `minSdk 24`.
- APK and AAB signed for production.
- `versionCode 116` and `versionName 1.9.30`; `arm64-v8a` and `armeabi-v7a` ABIs.
- AAB published to Google Play, `production` track, `completed` status (100%).
