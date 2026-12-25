# Flash SPI Tool v2.1.1 · Android · 129

25 de diciembre de 2026 / December 25, 2026

## Español

- **OpenSSL 3.5.10 LTS y soporte completo RPMC en `flashrom`:** compilado de forma nativa con NDK r30 en las **cinco arquitecturas** (`armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64` y `riscv64`) con `-Dprogrammer=all` y `-Drpmc=enabled`, manteniendo alineación estricta de **16 KiB** sin bibliotecas legadas de 4 KiB.
- **Restauración de `ftdi_eeprom` en las cinco ABI:** compilado limpiamente con `libconfuse 3.3` estático y enlazado contra `libftdi1_2.so` y `libusb_1_0.so` parcheada (`ANDROID_USB_FD`), disponible desde la terminal integrada con soporte USB OTG directo.
- **Limpieza integral de código, traducciones y enlaces:** eliminados strings huérfanos, concatenaciones de texto hardcodeado (`SetTextI18n`), importaciones sin uso, errores de traducción/ortografía y referencias obsoletas de Termux, manteniendo paridad exacta de 23 bibliotecas nativas por ABI a 16 KiB.

**Distribución:** Google Play recibe el AAB limpio de **4 ABI** (`arm64-v8a`, `armeabi-v7a`, `x86` y `x86_64`, ya que Play limita actualmente `riscv64` a WearOS). Este lanzamiento de GitHub distribuye el APK y AAB firmados con las **cinco arquitecturas**, incluida `riscv64` completa (motores + OpenSSL RPMC + `ftdi_eeprom` + DataStore + Crashlytics NDK).

## English

- **OpenSSL 3.5.10 LTS and full RPMC support in `flashrom`:** natively cross-compiled with NDK r30 across **all five architectures** (`armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`, and `riscv64`) with `-Dprogrammer=all` and `-Drpmc=enabled`, maintaining strict **16 KiB** page alignment and zero legacy 4 KiB libraries.
- **`ftdi_eeprom` restored across all five ABIs:** cleanly built with static `libconfuse 3.3` linked against `libftdi1_2.so` and patched `libusb_1_0.so` (`ANDROID_USB_FD`), directly usable from the built-in terminal over Android USB OTG.
- **Full code, string, translation, and symlink cleanup:** removed orphan string resources, hardcoded UI string concatenations (`SetTextI18n`), unused imports, translation/typo issues, and obsolete Termux leftovers, enforcing exact 23-library 16 KiB parity across every ABI.

**Distribution:** Google Play delivers the clean **4-ABI** AAB (`arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`, as Google Play currently limits `riscv64` to WearOS). This GitHub release ships signed **5-ABI** APK and AAB packages including full `riscv64` support (engines + OpenSSL RPMC + `ftdi_eeprom` + DataStore + Crashlytics NDK).
