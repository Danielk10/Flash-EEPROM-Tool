# Arquitecturas de Flash SPI Tool

La app reúne las cuatro [ABI de Android](https://developer.android.com/ndk/guides/abis) en un único proyecto y un único AAB. Gradle compila el puente JNI y empaqueta los ejecutables de `app/src/main/jniLibs/<abi>`. El instalador selecciona la arquitectura. La interfaz y la terminal usan los mismos archivos en `nativeLibraryDir`.

| ABI | Destino de Clang | API mínima de esta compilación | Entrega |
| --- | --- | --- | --- |
| armeabi-v7a | armv7a-linux-androideabi24 | 24 | APK y AAB |
| arm64-v8a | aarch64-linux-android24 | 24 | APK y AAB |
| x86 | i686-linux-android24 | 24 | APK y AAB |
| x86_64 | x86_64-linux-android24 | 24 | APK y AAB |
| riscv64 | riscv64-linux-android36 | 36 | Directorio experimental con JNI y motores |

## Generar la aplicación

En Linux x86_64 con JDK 21, los binarios de las cuatro ABI de distribución ya están en el repositorio. Para generar la variante release se necesita la clave de firma configurada en Gradle.

```bash
bash setup-sdk.sh
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-/tmp/android-sdk}"
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/30.0.14904198"
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease :app:bundleRelease
python3 tools/ndk/check_elf.py /tmp/flashrom/outputs/apk/debug/app-debug.apk
python3 tools/ndk/check_elf.py /tmp/flashrom/outputs/apk/release/app-release.apk
python3 tools/ndk/check_elf.py /tmp/flashrom/outputs/bundle/release/app-release.aab
```

## Recompilar los motores

Se necesitan Bash, Git, curl, tar, Python 3.9 o posterior, Meson, Ninja, Make, pkg-config, patch, binutils, patchelf, Flex, Bison y M4. Usa los valores de entorno de la sección anterior. La primera compilación descarga las fuentes y comprueba sus sumas. MiniPro usa la revisión `3e2f491` de su repositorio Git. Si ya está en disco, `MINIPRO_SRC` puede apuntar a esa copia. El script extrae la revisión con `git archive` y conserva el árbol original.

```bash
export NATIVE_BUILD_DIR="${NATIVE_BUILD_DIR:-/tmp/flash-ndk-$UID}"
bash build_extra_abis.sh x86 x86_64
bash build_extra_abis.sh riscv64
python3 tools/ndk/check_elf.py "$NATIVE_BUILD_DIR/experimental/riscv64"
```

- [build_extra_abis.sh](build_extra_abis.sh) separa cabeceras, pkg-config y bibliotecas por ABI. Usa las mismas correcciones de libusb y Flashrom que los scripts de Termux. Compila libftdi, libjaylink y libpci antes de enlazar los motores.
- [tools/ndk/abi.sh](tools/ndk/abi.sh) define el destino, la clase ELF y la plataforma. Las fuentes no proceden de los emuladores de escritorio. Los ejecutables USB enlazan la biblioteca parcheada para `ANDROID_USB_FD`. ESP utiliza el puente serie.
- [build_all_engines_android.sh](build_all_engines_android.sh) actualiza los motores ARM de EEPROM, memtool, AVRDUDE y ESP a partir de sus dependencias ya instaladas. Conserva los binarios ARM de Flashrom y MiniPro. Después genera Intel y comprueba que los ocho ejecutables estén presentes en cada ABI.
- Las nuevas compilaciones usan la zlib de Android. Los complementos de Termux para Python y C++, la utilidad adicional `ftdi_eeprom` y las órdenes RPMC de Flashrom con OpenSSL quedan fuera de la compilación cruzada. El motor I²C `ft232heeprom` sí está incluido.

## Validar con Android y QEMU

Prepara dos directorios con las bibliotecas Bionic de imágenes oficiales Android. Cada raíz necesita `system/bin/linker`, `system/lib`, `system/bin/linker64` y `system/lib64` de la arquitectura correspondiente. Si la imagen de 64 bits carece de la parte de 32 bits, extráela de la imagen de 32 bits de la misma familia. Instala qemu-user y unzip. Cambia las rutas de las raíces según tu equipo.

```bash
for artifact in /tmp/flashrom/outputs/apk/{debug/app-debug,release/app-release}.apk /tmp/flashrom/outputs/bundle/release/app-release.aab; do
    ANDROID_ABIS="armeabi-v7a arm64-v8a" bash emulador_flashrom/test_android_engines.sh /ruta/android-arm "$artifact"
    ANDROID_ABIS="x86 x86_64" bash emulador_flashrom/test_android_engines.sh /ruta/android-intel "$artifact"
done
```

La prueba compara los binarios y los catálogos del paquete, ejecuta Flashrom dummy, MiniPro, AVRDUDE dryrun, memtool sim, los tres programas 24xx y el validador de ESP. El análisis ELF revisa arquitectura, cargador, dependencias y [alineación de 16 KiB](https://developer.android.com/guide/practices/page-sizes). Para validar la conexión física, comprueba además en Android el permiso OTG, desconexión, reanudación y dos lecturas coincidentes con un chip de prueba. Comprueba los anuncios en debug y los accesos de compra y pase en una pista de prueba.

## RISC-V de 64 bits

El [proyecto RISC-V de Android](https://github.com/google/android-riscv64/blob/main/README.md) describe como provisional la ABI del NDK. La revisión instalada exige API 36 en `meta/abis.json`. Por eso el script genera también `libcurso.so` con CMake y deja todos los ELF en `$NATIVE_BUILD_DIR/experimental/riscv64`, fuera de los APK y el AAB. El mínimo global se mantiene en 24.

Con una raíz Android RISC-V compatible y qemu-riscv64, se puede ejecutar la misma prueba sin APK.

```bash
JNI_OUTPUT="$NATIVE_BUILD_DIR/experimental" ANDROID_ABIS=riscv64 bash emulador_flashrom/test_android_engines.sh /ruta/android-riscv64
```

Antes de distribuir esta ABI hay que confirmar el contrato definitivo del NDK, disponibilidad de dependencias nativas de terceros, soporte de AGP y bundletool, aceptación en Play y ejecución en un dispositivo compatible. Solo entonces se podrá añadir a los filtros de Gradle y al conjunto de ABI de producción de la prueba ELF.
