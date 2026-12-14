# Flash SPI Tool v1.9.33 (versionCode 119) — retorno a Google AdMob directo

Fecha / Date: 14 de diciembre de 2026 / December 14, 2026

> **Publicado / Published:** compilado y firmado con el SDK de Android. Publicado en la pista de producción de Google Play Store y en GitHub Releases.

---

## 🇪🇸 Español

### 📌 Resumen

Esta versión retira la mediación de Wortise y vuelve a **Google AdMob directo** con las unidades de producción originales de la cuenta `pub-5141499161332805`. Se conservan las mismas ubicaciones de banner, tarjeta nativa, intersticial y video bonificado, y no cambia la lógica del Pase Pro de 15 minutos ni el consentimiento UMP.

### 🛠️ Cambios

- **AdMob directo:** se elimina `com.wortise:android-sdk`, sus repositorios Maven y la inicialización de `WortiseSdk`; se declara `com.google.android.gms:play-services-ads 25.5.0`, la versión estable más reciente.
- **Configuración recuperada:** App ID `ca-app-pub-5141499161332805~8263601193` en el manifiesto y bloques de producción centralizados en `AdMobAdUnits.java`:
  - Banner: `ca-app-pub-5141499161332805/1518371626`
  - Intersticial: `ca-app-pub-5141499161332805/8275351662`
  - Recompensado: `ca-app-pub-5141499161332805/9025351389`
  - Nativo: `ca-app-pub-5141499161332805/6748236478`
- **Anuncio nativo:** vuelve a `AdLoader` + `NativeAdView` de AdMob con la misma tarjeta y posición dentro de la pantalla principal.
- **Banner de ancho completo:** se conserva el ajuste introducido con Wortise usando `AdSize.getInlineAdaptiveBannerAdSize(ancho, 50)` de AdMob, para que el banner mantenga 50 dp de alto y ocupe todo el ancho también en pantallas grandes.
- **Lógica intacta:** se mantienen el cooldown de 3 minutos, la precarga del intersticial, la caducidad de 60 minutos, el video bonificado aun con Pase Pro activo, la supresión total de anuncios con Pro y el flujo UMP de consentimiento.
- **Versión:** `versionCode 119`, `versionName 1.9.33`.

### ✅ Validación

- `:app:compileReleaseJavaWithJavac`, `:app:test`, `:app:assembleRelease` y `:app:bundleRelease` correctos con `compileSdk 37`, `buildTools 37.0.0`, `NDK 30.0.14904198`, `targetSdk 37` y `minSdk 24`.
- Sin referencias a Wortise en el código ni en las dependencias.
- APK y AAB firmados en `/tmp/flashrom/outputs/`.

---

## 🇺🇸 English

### 📌 Overview

This release removes Wortise mediation and returns to **direct Google AdMob** using the original production units from account `pub-5141499161332805`. Banner, native card, interstitial, and rewarded video placements stay the same, and neither the 15-minute Pro Pass logic nor UMP consent handling changes.

### 🛠️ Changes

- **Direct AdMob:** removed `com.wortise:android-sdk`, its Maven repositories, and the `WortiseSdk` initialization; added `com.google.android.gms:play-services-ads 25.5.0`, the latest stable release.
- **Restored configuration:** App ID `ca-app-pub-5141499161332805~8263601193` in the manifest and production units centralized in `AdMobAdUnits.java`:
  - Banner: `ca-app-pub-5141499161332805/1518371626`
  - Interstitial: `ca-app-pub-5141499161332805/8275351662`
  - Rewarded: `ca-app-pub-5141499161332805/9025351389`
  - Native: `ca-app-pub-5141499161332805/6748236478`
- **Native ad:** back to AdMob's `AdLoader` + `NativeAdView` with the same card and position on the main screen.
- **Full-width banner:** the adjustment introduced with Wortise is preserved using AdMob's `AdSize.getInlineAdaptiveBannerAdSize(width, 50)`, keeping the banner at 50 dp tall and full width on large screens as well.
- **Unchanged logic:** 3-minute interstitial cooldown, interstitial preloading, 60-minute ad TTL, rewarded video available even with an active Pro Pass, full ad suppression while Pro is active, and the UMP consent flow.
- **Version:** `versionCode 119`, `versionName 1.9.33`.

### ✅ Validation

- `:app:compileReleaseJavaWithJavac`, `:app:test`, `:app:assembleRelease`, and `:app:bundleRelease` succeed with `compileSdk 37`, `buildTools 37.0.0`, `NDK 30.0.14904198`, `targetSdk 37`, and `minSdk 24`.
- No Wortise references remain in code or dependencies.
- Signed APK and AAB under `/tmp/flashrom/outputs/`.
