# Flash SPI Tool v2.2.2 · Android · 132

25 de diciembre de 2026 / December 25, 2026

## Español

- **Pruebas rápidas de Flashrom independientes del programador seleccionado:** funcionan con cualquier programador activo (incluido `dummy`), sin hardware USB conectado y sin ROM cargada; usan su propia emulación y datos de prueba (`dummy-*.bin` y `pattern-*.bin`).
- **Binarios de prueba visibles en el espacio de trabajo:** las pruebas rápidas y las operaciones con `dummy` guardan sus archivos en la carpeta normal de trabajo, por lo que aparecen en el selector de binarios y la lectura rápida queda activa como una lectura normal.
- **Modo `dummy` seleccionado seguro:** exige una ROM real cargada con tamaño en KiB enteros, trabaja sobre una copia independiente sin modificar el archivo original y sus copias/salidas también se listan como binarios normales.
- **Pruebas unitarias:** se añadió cobertura para la separación de archivos y su visibilidad en el listado del espacio de trabajo.

## English

- **Flashrom quick tests independent of the selected programmer:** they work with any active programmer (including `dummy`), with no USB hardware connected and no ROM loaded, using their own emulation and test data (`dummy-*.bin` and `pattern-*.bin`).
- **Test binaries visible in the workspace:** quick tests and `dummy` operations store their files in the regular workspace directory, so they appear in the binary picker and quick reads become active like normal reads.
- **Selected `dummy` mode stays safe:** it requires a loaded real ROM with a whole-KiB size, operates on an isolated copy without modifying the source file, and its generated copy/outputs are also listed as normal binaries.
- **Unit tests:** added coverage for file separation and workspace-list visibility.

**Distribution:** Google Play receives the clean **4-ABI** AAB (`arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`, as Google Play currently limits `riscv64` to WearOS). This GitHub release ships signed **5-ABI** APK and AAB packages including `riscv64`.
