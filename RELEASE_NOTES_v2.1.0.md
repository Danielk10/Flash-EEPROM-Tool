# Flash SPI Tool v2.1.0 · Android · 128

25 de diciembre de 2026 / December 25, 2026

## Español

- **Soporte multiarquitectura 100 % alineado a 16 KiB:** los ocho motores nativos (`flashrom`, `minipro`, `avrdude`, `espflasher`, `memtool`, `ch341eeprom`, `ch347eeprom` y `ft232heeprom`) se compilan de forma uniforme con NDK r30 para **ARM32 (`armeabi-v7a`), ARM64 (`arm64-v8a`), `x86`, `x86_64` y `riscv64`** (todas las bibliotecas nativas alineadas a páginas de 16 KiB, sin binarios legados de 4 KiB).
- **Verificación de lectura y escritura en Flashrom:** casillas independientes y visibles para verificar la lectura y la escritura, con estado persistente entre sesiones.
- **Catálogo real de chips para todos los motores:** búsqueda en el catálogo nativo (`flashrom -L`, `avrdude.conf`, catálogos XML de MiniPro y perfiles EEPROM), selección de variantes autodetectadas y opción **«Usar modelo escrito»** para entrada manual en cualquier motor (obligatoria y validada en EEPROM I²C).
- **Aislamiento de motores, terminal y programador `dummy`:** los atajos de terminal (`read`, `write`, `verify`, `probe`, `erase`) usan el motor activo; el selector de función muestra «SPI / I²C / Microwire»; `dummy` opera sobre una copia independiente del archivo cargado y las pruebas rápidas generan sus propios datos sin alterar el archivo activo; Flashrom impide reutilizar descriptores USB incompatibles.
- **Protección de escritura, anuncios y funciones Pro:** consulta de estado de protección (`--wp-status`), política Pro unificada para regiones/rangos `--wp-*` y escrituras en terminal, y mejora en la visibilidad y consentimiento de anuncios.

**Distribución:** Google Play recibe el AAB con **ARM32, ARM64, `x86` y `x86_64`** (Play restringe `riscv64` actualmente a apps WearOS). Este lanzamiento de GitHub incluye el APK y el AAB firmados con las **cinco arquitecturas**, incluida `riscv64` con soporte nativo de AndroidX DataStore y Firebase Crashlytics NDK. Compatible desde Android 7.0 (API 24); `riscv64` apunta a API 36.

## English

- **Multi-architecture support with 100% 16 KiB page alignment:** all eight native engines (`flashrom`, `minipro`, `avrdude`, `espflasher`, `memtool`, `ch341eeprom`, `ch347eeprom`, and `ft232heeprom`) are built uniformly with NDK r30 for **ARM32 (`armeabi-v7a`), ARM64 (`arm64-v8a`), `x86`, `x86_64`, and `riscv64`** (every native library aligned to 16 KiB pages, with all legacy 4 KiB binaries removed).
- **Independent read and write verification in Flashrom:** dedicated, visible checkboxes to verify reads and writes, persisted across sessions.
- **Real chip catalog across all engines:** searchable native catalogs (`flashrom -L`, `avrdude.conf`, MiniPro XML catalogs, and EEPROM profiles), auto-detected variant selection, and **“Use typed model”** manual entry for every engine (enforced and validated for I²C EEPROMs).
- **Engine, terminal, and `dummy` isolation:** terminal shortcuts (`read`, `write`, `verify`, `probe`, `erase`) follow the active engine; function picker updated to “SPI / I²C / Microwire”; `dummy` works on an independent copy of the loaded file while quick tests generate their own pattern without altering user files; Flashrom rejects incompatible USB handles.
- **Write protection, ads, and Pro controls:** write protection status inspection (`--wp-status`), unified Pro policy for `--wp-*` regions/ranges and terminal writes, and improved ad visibility and consent handling.

**Distribution:** Google Play delivers the AAB with **ARM32, ARM64, `x86`, and `x86_64`** (Google Play currently limits `riscv64` to WearOS apps). This GitHub release ships signed APK and AAB packages with **all five architectures**, including `riscv64` with native AndroidX DataStore and Firebase Crashlytics NDK libraries. Supports Android 7.0+ (API 24); `riscv64` targets API 36.
