# Plan de trabajo de la interfaz y los motores

Base de comparación de la interfaz: `v1.9.39-stable`. Punto de partida del código: `47dc2f3`.

| Área | Trabajo previsto | Estado |
| --- | --- | --- |
| Interfaz y anuncios | Comparar los controles de la rama estable, hacer accesible la verificación de lectura y escritura, revisar el anuncio nativo y el intersticial al regresar del visor. Revisar consentimiento y acceso Pro. Archivos en `res/layout`, `ads` y `MainActivity`. | Terminado |
| Selección | Mostrar la función y el motor aplicables a cada dispositivo («SPI / I²C / Microwire»). Ofrecer catálogos reales (`flashrom -L`, `avrdude.conf`, MiniPro XML, EEPROM), búsqueda, selección manual («Usar modelo escrito») y variantes autodetectadas. Archivos en `core/catalog` y `ui/workbench`. | Terminado |
| Ejecución | Aislar la selección, los permisos Pro, la terminal y las operaciones por motor. El programador `dummy` usa una copia independiente del archivo cargado. Las pruebas rápidas usan datos propios y el mismo ejecutable, sin cambiar el programador activo. Archivos en `core`, `terminal` y `MainActivity`. | Terminado |
| Arquitecturas | Instalar el SDK. Recompilar limpiamente ARM32 y ARM64 junto a x86, x86_64 y RISC-V 64 con NDK r30, 100 % alineación 16 KiB y paridad exacta (incluidos DataStore y Crashlytics NDK para `riscv64`). Documentar en [la guía del NDK](GUIA_ARQUITECTURAS_NDK.md). | Terminado |
| Validación y entrega | Pruebas unitarias (debug y release), Android Lint, ELF/16 KiB/paridad estricta, QEMU en las cuatro ABI emuladas, publicación de 4 ABI en Google Play (28 idiomas) y lanzamiento de 5 ABI en GitHub. | Terminado |
| Python 3.14, `pyftdi1`/`libftdipp1` y editor terminal | Compilar CPython 3.14.11 (`libffi 3.5.2` + OpenSSL 3.5.10 estáticos), SWIG `pyftdi1` y `libftdipp1` en las cinco ABI (16 KiB); integrar `python3` con `ANDROID_USB_FD`, editor compacto de scripts estilo C-PIC, importación desde el teléfono y mini `nano` en la terminal. | Terminado |

## Estabilidad de estado y selectores en la versión 2.2.8

- [x] Desactivar el guardado de estado de instancia (`saveEnabled=false`) en `etScriptEditor`, `etCommand`, `etProgrammerParam`, numeración de líneas y salidas grandes de texto, evitando el `TransactionTooLargeException` con scripts extensos (issue #115).
- [x] Centralizar los lanzamientos de intents implícitos en `SafeIntentLauncher`, con respaldo `ACTION_GET_CONTENT` y aviso localizado, en MainActivity, HexViewerActivity, Sha256Activity y HexDiffActivity (issue #114).
- [x] Añadir `SafeIntentLauncherTest` y validar `testDebugUnitTest` y `testReleaseUnitTest`: **243 pruebas en cada variante**, sin fallos ni omisiones; `lintDebug` y `lintVitalRelease` en verde.
- [x] Validar el emulador local: `test_all_devices.sh` (cinco dispositivos), `make test-firmware` y `test_serprog_progress.py`.
- [x] Verificar con `tools/ndk/check_elf.py` las 5 ABI del APK/AAB de GitHub y las 4 ABI del AAB de Google Play (10 motores, JNI y 27 bibliotecas de 16 KiB por ABI).
- [x] Publicar en Google Play producción la versión `2.2.8` / `138` (AAB de 4 ABI, 28 idiomas de notas) y distribuir en GitHub el APK y el AAB firmados de 5 ABI.

## Servicio de flashrom en la versión 2.2.7

- [x] Solicitar la notificación de `FlashromOperationService` al crear el servicio (`onCreate()`), incluso si la operación termina enseguida.
- [x] Conservar una nueva solicitud de operación cuando Android todavía está cerrando la instancia anterior del servicio.
- [x] Ignorar avisos de progreso tardíos y evitar que un fallo de lanzamiento deje una solicitud fantasma.
- [x] Cubrir el ciclo de vida con `FlashromOperationServiceTest` (arranque rápido, solicitudes duplicadas, reinicio durante el cierre y fallo de lanzamiento).
- [x] Validar `testDebugUnitTest` y `testReleaseUnitTest`: **239 pruebas en cada variante**, sin fallos.
- Antes de publicar la release se verifica el empaquetado de las 5 ABI de GitHub y las 4 ABI de Google Play (ELF de 16 KiB, ZIP/AAB, firma y versión `2.2.7` / `137`).

## Serprog y progreso de flashrom en la versión 2.2.6

- [x] Contar los bloques de borrado y las páginas pendientes tras el borrado al escribir la flash completa.
- [x] Usar lectura no bloqueante en el socket TCP y mantener la purga del PTY.
- [x] Identificar el transporte nativo o el modo de compatibilidad Java en el registro.
- [x] Reproducir la grabación del W25Q128.V por ambos transportes en el [emulador](emulador_flashrom/README.md) y documentar [el diagnóstico y la verificación](GUIA_TECNICA_PARCHE_PTY_USB.md#serprog-en-la-versión-226).

## Espacio de trabajo en la versión 2.2.3

- [x] Separar la limpieza manual de la lectura y la importación. Mantener los nombres y el comportamiento de las pruebas rápidas y de la ROM activa.
- [x] Compartir las reglas de acceso entre el selector, la limpieza y la terminal. Excluir la raíz, los directorios internos, las copias de recuperación y los enlaces simbólicos.
- [x] Añadir confirmación con recuento y vista previa, papelera individual, navegación por carpetas y actualización de la ROM activa.
- [x] Mantener `ls -a`, añadir `ls -l`, ordenar carpetas antes que archivos y admitir `rm --` para nombres que comienzan con guion.
- [x] Probar scripts en subcarpetas, archivos de simulación, borrado selectivo y cambios entre la revisión y el borrado.

### Comprobaciones de la versión 2.2.3

- Las dos variantes ejecutaron 237 pruebas cada una, sin fallos ni omisiones. Las pruebas nuevas están en `WorkspaceFilesTest` y `TerminalExecutorTest`.
- En un directorio temporal se recrearon los seis archivos de una sesión con `dummy`, patrones y una lectura numerada. La limpieza borró los seis binarios, conservó la carpeta y dejó intacto `script.py` de 773 bytes.
- En QEMU se ejecutaron los motores de ARMv7, ARM64, x86 y x86_64 con bibliotecas de Android. La comprobación ELF cubre también RISC-V de 64 bits. Queda pendiente su ejecución en un dispositivo RISC-V.
- El paquete de GitHub incluye las cinco ABI. Para Google Play se genera el paquete con `-PincludeRiscv=false`.

## Corrección urgente en la versión 2.2.4

- [x] Corregir el selector de archivos del espacio de trabajo: la fila completa responde al toque para entrar en carpetas y seleccionar la ROM de grabación; la papelera individual conserva su acción de eliminación con confirmación.
- [x] Evitar que el botón de eliminar capture el foco de la fila y añadir realimentación visual al pulsar.
- [x] Añadir `item_workspace_file` con `descendantFocusability="blocksDescendants"` y manejador de clic en la propia fila.

### Comprobaciones de la versión 2.2.4

- Pruebas unitarias `testDebugUnitTest` y `testReleaseUnitTest` y Lint (`lintDebug` y `lintVitalRelease`) en verde.
- `tools/ndk/check_elf.py` validó 27 bibliotecas por ABI con alineación de 16 KiB en el APK/AAB de 5 ABI y en el AAB de 4 ABI para Google Play.
- Google Play producción publicó la versión 134 (4 ABI) con notas en 28 idiomas; GitHub distribuye APK y AAB de 5 ABI de la versión 2.2.4.

## Contraste de los diálogos en la versión 2.2.5

- [x] Usar el turquesa de la app para las acciones de confirmación, cancelación y las opciones adicionales en las pantallas principal y secundarias.
- [x] Compartir el tema entre los modos de día y de noche del sistema y conservar los estados de los botones de Material.
- [x] Agradecer a Mohsen su aviso en «Acerca de / Licencias» y en el README.

`DialogContrastTest` abre un diálogo de Material en los tres temas de la app. Comprueba que cada acción activa tenga una relación de contraste de al menos 4,5:1 con el fondo y que su color cambie al desactivarla. Para repetir la prueba en un dispositivo o emulador conectado, ejecuta

```bash
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.diamon.curso.DialogContrastTest
```

## Comprobaciones registradas en la versión 2.2.2

- **Pruebas unitarias:** `testDebugUnitTest` y `testReleaseUnitTest` en verde, incluyendo `WorkbenchTest` y `TerminalExecutorTest` (`python3`, `nano`/`edit` y `ScriptSyntaxPlanner`).
- **Android Lint:** `:app:lintDebug` (0 errores, 0 `UnusedResources`) y `:app:lintVitalRelease` en verde.
- **ELF, 16 KiB y paridad:** `tools/ndk/check_elf.py` validó 27 bibliotecas por ABI (incluidos OpenSSL 3.5.10 RPMC en `flashrom`, `ftdi_eeprom`, `libftdipp1_3.so`, `libpython3_14.so`, `libpython3_bin.so` y `libpyftdi1.so`) con alineación estricta de 16 KiB (`0x4000`), cero excepciones de 4 KiB, cero `RPATH`/`RUNPATH` y paridad exacta en las cinco ABI (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`, `riscv64`).
- **QEMU Android:** los motores y utilidades extraídos de `app-debug.apk`, `app-release.apk`, `app-release.aab` (5 ABI) y `play4.aab` (4 ABI) pasaron `emulador_flashrom/test_android_engines.sh` (incluidas pruebas `flashrom --help` RPMC, `ftdi_eeprom --help`, `python3 --version`, `import ftdi1` + `ctypes` + `ssl` y carga dinámica de `libftdipp1.so.3`) en `armeabi-v7a`, `arm64-v8a`, `x86` y `x86_64`.
- **Google Play y GitHub:** el AAB limpio de 4 ABI (`play4.aab`, `v2.2.2` / `132`) validó y se publicó en producción con 28 idiomas, y el lanzamiento de GitHub `v2.2.2` distribuye el APK y AAB firmados de 5 ABI (con `riscv64`).
- **Pendiente en hardware físico:** validación OTG con programadores físicos reales, pruebas de anuncios en dispositivo real y ejecución de `riscv64` en dispositivo o raíz Android RISC-V real.
