# Flash SPI Tool v2.2.7 · Android · 137

29 de diciembre de 2026 / December 29, 2026

## Español

- La app solicita la notificación de flashrom en cuanto se crea el servicio, incluso si la operación termina enseguida. Así se reduce el riesgo de que Android cierre la app al iniciarlo.
- Si inicias otra operación mientras Android cierra el servicio anterior, la nueva solicitud se conserva. Los avisos de progreso tardíos ya no bloquean el siguiente intento.

El APK y el AAB de GitHub incluyen ARM e Intel de 32 y 64 bits y RISC-V de 64 bits experimental (API 37 o superior con el NDK r30 estable). Google Play recibe las cuatro arquitecturas ARM e Intel. El firmware Serprog 3 adjunto sigue siendo el de la versión 2.2.6.

## English

- Flashrom now requests its notification as soon as the service is created, even when an operation finishes immediately. This reduces the risk of Android closing the app during startup.
- Starting another operation while Android shuts down the previous service preserves the new request. Late progress updates no longer block a retry.

The GitHub APK and AAB include 32-bit and 64-bit ARM and Intel, plus experimental 64-bit RISC-V (API 37 or later with the stable r30 NDK). Google Play receives the four ARM and Intel architectures. The attached Serprog 3 firmware is unchanged from version 2.2.6.
