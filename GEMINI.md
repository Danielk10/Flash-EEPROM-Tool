# Instrucciones de Compilación y SDK

Este documento describe cómo instalar el SDK de Android y compilar el proyecto **Flash-SPI-Tool**.

> **Versión vigente:** `v2.2.8` (`versionCode 138`). La nota de lanzamiento activa es
> [`RELEASE_NOTES_v2.2.8.md`](./RELEASE_NOTES_v2.2.8.md); no deben quedar notas de
> versiones anteriores en el repositorio.

## 1. Instalación del SDK

El SDK de Android necesario para compilar este proyecto se instala automáticamente ejecutando el script proporcionado:

```bash
bash setup-sdk.sh
```

- **Ubicación del SDK:** Todas las descargas y herramientas del SDK (incluyendo NDK y CMake) se instalan temporalmente en el directorio `/tmp/android-sdk`.
- **Componentes del Toolchain requeridos:**
  - `platforms;android-37.0` y `platforms;android-24` (`compileSdk 37`, `targetSdk 37`, `minSdk 24`).
  - `build-tools;37.0.0`.
  - `cmake;4.1.2`.
  - `ndk;30.0.16248370` (NDK r30 estable).
  - Gradle `9.9.1` con Android Gradle Plugin (AGP) `9.5.1` y JDK 21. El código fuente de la aplicación usa Java 11.

> **Nota:** si ya dispones de un SDK/NDK compatible en otra ruta, no es necesario ejecutar `setup-sdk.sh`; basta con apuntar `sdk.dir` en `local.properties` a esa instalación.

## 2. Compilación

Una vez que el script `setup-sdk.sh` termine y el SDK esté listo, el proyecto se puede compilar ejecutando Gradle:

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug :app:lintVitalRelease
./gradlew :app:assembleDebug :app:assembleRelease :app:bundleRelease
```

## 3. Ubicación de los paquetes

Los paquetes quedan fuera del árbol de trabajo. La variante de producción usa la configuración de firma local.

```
/tmp/flashrom/outputs/apk/debug/app-debug.apk
/tmp/flashrom/outputs/apk/release/app-release.apk
/tmp/flashrom/outputs/bundle/release/app-release.aab
```

Para comprobar los motores nativos extraídos de los paquetes firmados, sigue la [guía de pruebas ARM con QEMU](emulador_flashrom/README.md#validación-de-los-ejecutables-android-de-producción).

## 4. Notas de Versión y Publicación en Google Play (28 idiomas obligatorio)

Siempre que se prepare un lanzamiento o se suba una actualización a **Google Play**, es obligatorio generar las notas de versión para **los 28 idiomas de ficha de la app**, no solo español e inglés. Usa viñetas concisas (`• Elemento` o `- Elemento`) y respeta el límite de **500 caracteres por idioma** (se recomienda no superar 480).

### Idiomas obligatorios de las notas de versión en Google Play

`es-419` (idioma predeterminado de la ficha), `ar`, `cs-CZ`, `da-DK`, `de-DE`, `es-ES`, `fi-FI`, `fr-FR`, `hi-IN`, `hu-HU`, `id`, `it-IT`, `iw-IL`, `ja-JP`, `ko-KR`, `nl-NL`, `no-NO`, `pl-PL`, `pt-BR`, `ro`, `ru-RU`, `sk`, `sv-SE`, `th`, `tr-TR`, `uk`, `vi`, `zh-CN`.

- No dejar ningún idioma vacío en Play Console; las notas deben ser traducciones reales del mismo conjunto de cambios.
- El archivo `RELEASE_NOTES_vX.Y.Z.md` del repositorio se mantiene bilingüe (Español / Inglés) para GitHub y documentación; las notas de Play Console se generan para los 28 idiomas.
- Se pueden cargar mediante la API de Play Console (`~/play_manager/play_api.py` o script auxiliar con la cuenta de servicio): primero validar en modo simulación (`dry-run`) y comprobar longitudes/idiomas; al guardar, verificar que el release siga en estado `draft` y que no se haya enviado a revisión ni cambiado el estado a `completed`/`inProgress` sin aprobación del dueño.
- Al publicar una versión con nuevos permisos o servicios en primer plano, actualizar también **Contenido de la app → Permisos sensibles y APIs → Servicios en primer plano** con la justificación y el video correspondiente, además de revisar Seguridad de datos y la declaración de anuncios.

### Ciclo de vida de las notas de versión

- **Solo se conserva la nota de la última versión.** El repositorio debe contener un único archivo `RELEASE_NOTES_vX.Y.Z.md`, correspondiente a la versión que se está publicando. Para la versión actual es `RELEASE_NOTES_v2.2.8.md`.
- **Eliminar las notas obsoletas.** Al preparar un nuevo lanzamiento, borra las notas de versiones anteriores (`RELEASE_NOTES_v*.md`) en lugar de acumularlas.
- **No crear históricos de notas.** El historial completo ya queda en Git, en las releases de GitHub y en Google Play; no hace falta mantener copias antiguas en el árbol de trabajo.
- **Verificar enlaces antes de borrar.** Comprueba que `README.md` y la documentación no enlacen a la nota que vas a eliminar; actualiza esos enlaces a la nota vigente.
- **No exponer datos de firma.** Las notas públicas (GitHub, Google Play, README) no deben incluir el nombre del keystore, su ruta, alias, contraseñas ni ningún detalle del certificado de firma.

## 5. Emulador Local y Pruebas

El emulador vive únicamente en `emulador_flashrom/`. No mantener copias de ejecución en `~/emulador_flashrom` ni duplicar `local_root`.

```bash
cd emulador_flashrom
./test_all_devices.sh
make test-firmware
python3 test_serprog_progress.py
```

- `flashrom_local.sh` es autónomo: carga la `libusb` parcheada y `libftdi1` desde `local_root/lib`; no requiere `LD_LIBRARY_PATH` externo.
- La suite debe terminar con cinco `✅ [ÉXITO]`: Serprog, Bus Pirate, SPIDriver, CH341A y FTDI FT232H.
- No mezclar la `libusb` de flashrom con la de minipro (`~/native_test_root`): cada herramienta usa su propio parche.

## 6. Cambios de la versión 2.2.8

- El editor de scripts, la línea de comandos, la numeración de líneas y las salidas de texto grandes (`tvLog`, resúmenes hexadecimal, SHA-256 y diferencias, WebView) dejan de guardarse en el estado de instancia (`saveEnabled=false`), evitando el `TransactionTooLargeException` del issue #115 al guardar scripts extensos.
- `SafeIntentLauncher` centraliza el lanzamiento de intents implícitos con respaldo `ACTION_GET_CONTENT` y aviso localizado; se aplica a exportación, importación, scripts, directorios, visor hexadecimal, SHA-256, comparador y compartición del registro (issue #114).
- Pruebas: `testDebugUnitTest` y `testReleaseUnitTest` con **243 pruebas cada una** (sin fallos ni omisiones), incluidas las de `SafeIntentLauncherTest`, y `lintDebug`/`lintVitalRelease` en verde; los motores ARM/x86 se verifican con `emulador_flashrom/test_android_engines.sh` sobre los binarios extraídos del APK/AAB firmado.
- El resumen del lanzamiento está en [RELEASE_NOTES_v2.2.8.md](./RELEASE_NOTES_v2.2.8.md).

