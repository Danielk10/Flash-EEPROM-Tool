# Plan de trabajo de la interfaz y los motores (v2.1.0)

Base de comparación de la interfaz: `v1.9.39-stable`. Punto de partida del código: `47dc2f3`.

| Área | Trabajo previsto | Estado |
| --- | --- | --- |
| Interfaz y anuncios | Comparar los controles de la rama estable, hacer accesible la verificación de lectura y escritura, revisar el anuncio nativo y el intersticial al regresar del visor. Revisar consentimiento y acceso Pro. Archivos en `res/layout`, `ads` y `MainActivity`. | Terminado |
| Selección | Mostrar la función y el motor aplicables a cada dispositivo («SPI / I²C / Microwire»). Ofrecer catálogos reales (`flashrom -L`, `avrdude.conf`, MiniPro XML, EEPROM), búsqueda, selección manual («Usar modelo escrito») y variantes autodetectadas. Archivos en `core/catalog` y `ui/workbench`. | Terminado |
| Ejecución | Aislar la selección, los permisos Pro, la terminal y las operaciones por motor. El programador `dummy` usa una copia independiente del archivo cargado. Las pruebas rápidas usan datos propios y el mismo ejecutable, sin cambiar el programador activo. Archivos en `core`, `terminal` y `MainActivity`. | Terminado |
| Arquitecturas | Instalar el SDK. Recompilar limpiamente ARM32 y ARM64 junto a x86, x86_64 y RISC-V 64 con NDK r30, 100 % alineación 16 KiB y paridad exacta (incluidos DataStore y Crashlytics NDK para `riscv64`). Documentar en [la guía del NDK](GUIA_ARQUITECTURAS_NDK.md). | Terminado |
| Validación y entrega | Pruebas unitarias (debug y release), Android Lint, ELF/16 KiB/paridad estricta, QEMU en las cuatro ABI emuladas, publicación de 4 ABI en Google Play (28 idiomas) y lanzamiento de 5 ABI en GitHub. | Terminado |

## Comprobaciones registradas

- **Pruebas unitarias:** `testDebugUnitTest` (228/228) y `testReleaseUnitTest` (228/228) en verde, incluyendo `WorkbenchTest`.
- **Android Lint:** `:app:lintDebug` (0 errores) y `:app:lintVitalRelease` en verde.
- **ELF, 16 KiB y paridad:** `tools/ndk/check_elf.py` validó 22 bibliotecas por ABI con alineación estricta de 16 KiB (`0x4000`), cero excepciones de 4 KiB, cero `RPATH`/`RUNPATH` y paridad exacta en las cinco ABI (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`, `riscv64`).
- **QEMU Android:** los ocho motores extraídos de `app-debug.apk`, `app-release.apk`, `app-release.aab` (5 ABI) y `play4.aab` (4 ABI) pasaron `emulador_flashrom/test_android_engines.sh` en `armeabi-v7a`, `arm64-v8a`, `x86` y `x86_64`.
- **Google Play y GitHub:** validado que el AAB de 5 ABI cumple la paridad de bibliotecas pero Google Play limita `riscv64` a WearOS (`403`); el AAB limpio de 4 ABI (`play4.aab`) validó y se publicó en producción con 28 idiomas, y el lanzamiento de GitHub `v2.1.0` distribuye el APK y AAB firmados de 5 ABI (con `riscv64`).
- **Pendiente en hardware físico:** validación OTG con programadores físicos reales, pruebas de anuncios en dispositivo real y ejecución de `riscv64` en dispositivo o raíz Android RISC-V real.
