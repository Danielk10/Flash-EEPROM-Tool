# Emulador de Flashrom (GD25Q80 / MX25L128 / W25Q128.V) — Flash SPI Tool v2.2.7

Entorno de simulación de hardware y silicio para desarrollo, pruebas unitarias y validación local de **Flash SPI Tool v2.2.7** sin necesidad de conectar programadores físicos o chips reales.

El emulador implementa un modelo de silicio en C++ configurable: por defecto simula el chip **GigaDevice GD25Q80** (1 Megabyte / 1024 KB) y, con la opción `--mx25l128`, el **Macronix MX25L128** (16 MB, JEDEC `C2 20 18`) del issue #101. Además emula una **EEPROM I2C 24Cxx** (24C01 a 24C1024; por defecto 24C1024 de 128 KB) para validar `ch341eeprom` sobre el mismo programador CH341A virtual. Incluye la emulación de protocolo para los cinco tipos de programadores compatibles con la aplicación.

---

## 🛠️ Programadores Virtuales Soportados

1. **CH341A (Modo USB Directo)**:
   - Simula un programador USB conectándose a través de un par de sockets UNIX.
   - Utiliza inyección de descriptor mediante la variable de entorno `ANDROID_USB_FD` y la librería `libusb` modificada (incluye transferencias de control y lecturas IN diferidas con `poll` para evitar deadlocks con `ch341eeprom`).
   - Procesa flujos `UIO_STREAM` (pines CS) y `SPI_STREAM` (datos MOSI/MISO) con encuadre LSB de 4 bytes para evitar desalineación.
   - En el mismo modo atiende el protocolo I2C de `ch341eeprom` sobre una EEPROM virtual independiente de la flash SPI. Desde la 24C32 usa dos bytes de dirección. La 24C1024 usa además A16 para seleccionar el banco de 64 KiB.

2. **Serprog (RP2040 / Arduino / STM32)**:
   - Crea un pseudo-terminal maestro/esclavo PTY virtual (`./serprog_pty`).
   - Implementa el protocolo binario `serprog` completo (SYNCNOP, Version, CmdMap, BufSize, BusType, SPI Operation).
   - Compatible con velocidades estándar y altas velocidades de comunicación (1.000.000 y 2.000.000 baudios) con respuesta de sincronización de beacon `0xAA 0x55`.

3. **Bus Pirate (v3 / v4)**:
   - Expone un PTY virtual en `./buspirate_pty`.
   - Simula la secuencia de inicialización de texto, entrada a modo binario `BBIO` y transición a modo SPI (`0x01`), respondiendo con la firma `Bus Pirate v3a...`.

4. **SPIDriver**:
   - Expone un PTY virtual en `./spidriver_pty`.
   - Simula el protocolo híbrido binario/ASCII a 460.800 baudios con comando de estado `?`, comprobación de eco `e <byte>`, Chip Select `s`/`u` y bloques de transferencia SPI de 1 a 64 bytes.

5. **FTDI FT232H (USB Directo / libftdi)**:
   - Simula las transferencias MPSSE del FT232H a través del socket UNIX y la variable `ANDROID_USB_FD`.
   - `flashrom` usa `libftdi1` sobre la `libusb` parcheada; el emulador descodifica las tramas MPSSE y las traduce a operaciones SPI.
   - Las respuestas MISO se empaquetan en tramas de 512 bytes (2 de estado + 510 de datos), el `packet_size` que `libftdi` obtiene del endpoint high-speed del FT232H. Un framing de 64 bytes corrompe las lecturas largas a partir del byte 63.

---

## 🚀 Compilación y Ejecución

### Compilar el binario:
```bash
make clean && make
```
Esto genera el ejecutable `emulador_flashrom`.

### Dependencias y wrapper autónomo

`local_root/lib` ya incluye:

- `libusb-1.0.so.0.6.0` con el parche de descriptores y `ANDROID_USB_FD`.
- `libftdi1.so.2` / `libftdi1.so.2.5.0` para la ruta FT232H.

`flashrom_local.sh` añade `local_root/lib` a `LD_LIBRARY_PATH`, así que **no hace falta exportar rutas manualmente**. Para comprobar la instalación:

```bash
./flashrom_local.sh -V
```

### Comandos de prueba rápida:

```bash
# Ver ayuda de opciones disponibles
./emulador_flashrom --help

# Modo CH341A autónomo con flashrom:
./emulador_flashrom --ch341a ./flashrom_local.sh -p ch341a_spi -r backup.bin

# Modo Serprog en segundo plano:
./emulador_flashrom --serprog &
./flashrom_local.sh -p serprog:dev=./serprog_pty:115200 -r backup.bin
kill %1

# Modo Bus Pirate en segundo plano:
./emulador_flashrom --buspirate &
./flashrom_local.sh -p buspirate_spi:dev=./buspirate_pty -r backup.bin
kill %1

# Modo SPIDriver en segundo plano:
./emulador_flashrom --spidriver &
./flashrom_local.sh -p spidriver:dev=./spidriver_pty -r backup.bin
kill %1

# Modo FTDI FT232H autónomo:
./emulador_flashrom --ftdi ./flashrom_local.sh -p ft2232_spi:type=232H -r backup.bin

# Modo FTDI con el Macronix MX25L128 de 16 MB (issue #101):
./emulador_flashrom --ftdi --mx25l128 ./flashrom_local.sh -p ft2232_spi:type=232H

# Suite completa de los cinco programadores (chip GD25Q80 por defecto):
./test_all_devices.sh

# Reproducción automatizada del issue #101 (intento sin -c, reintento con -c y escritura/VERIFIED):
./test_issue_101.sh

# Suite de operaciones multiarchivo/regiones (-l, múltiples -i, -r/-w/-v/-x):
./test_multifile_regions.sh

# Para EEPROM I2C, prepara primero ch341eeprom como se indica más abajo.
./test_ch341eeprom.sh
```

---

## Prueba del firmware Serprog

Ejecuta `make test-firmware` en esta carpeta. Se compila el [sketch del UNO](../serprog_arduino_uno_ch340g.ino) con g++ y un puerto serie y bus SPI simulados. Se prueban 42 interrupciones de una orden, las respuestas y las transferencias completas. Consulta la [guía de actualización y compilación para AVR](../GUIA_TECNICA_PARCHE_PTY_USB.md#firmware-serprog-3-para-arduino-uno-con-ch340g).

## Prueba de progreso de Serprog

La opción `--w25q128` simula un Winbond W25Q128.V de 16 MiB con JEDEC `EF 40 18` y registros de estado sin protección. Usa el binario local incluido o vuelve a compilarlo con `bash build_flashrom_local.sh`. La compilación usa la misma revisión y el mismo [parche](../tools/ndk/flashrom-serprog-progress.patch) que Android.

```bash
python3 test_serprog_progress.py
```

La prueba crea una imagen sintética, usa el PTY directamente y luego conecta flashrom a un puente TCP en `127.0.0.1`. Comprueba que las dos etapas avanzan hasta el 100 %, que `-n` omite la verificación y que `-v` y la lectura de los 16 MiB concuerdan. Por último cambia el último byte del archivo de comparación y exige que `-v` detecte el error en `0x00ffffff`.

Para una sola ruta usa `--transport pty` o `--transport tcp`. La opción `--flashrom /ruta/al/ejecutable` permite probar otro ejecutable o un lanzador de QEMU que reenvíe los argumentos. Los datos y los enlaces temporales se eliminan al terminar. El [informe técnico](../GUIA_TECNICA_PARCHE_PTY_USB.md#serprog-en-la-versión-226) explica el caso del 20 %.

## 🧪 Reproducción del issue #101 (MX25L128 de 16 MB)

El chip por defecto es el GD25Q80 (1 MB). La opción `--mx25l128` cambia el modelo de silicio a un **Macronix MX25L128 de 16 MB** que responde al comando RDID con `C2 20 18`. Al compartir ese JEDEC ID con otras variantes, `flashrom` encuentra cinco definiciones compatibles y aborta pidiendo `-c`:

```text
Found Macronix flash chip "MX25L12805D" (16384 kB, SPI) on ft2232_spi.
Found Macronix flash chip "MX25L12833F" (16384 kB, SPI) on ft2232_spi.
Found Macronix flash chip "MX25L12835F/MX25L12873F" (16384 kB, SPI) on ft2232_spi.
Found Macronix flash chip "MX25L12845E/MX25L12865E" (16384 kB, SPI) on ft2232_spi.
Found Macronix flash chip "MX25L12850F" (16384 kB, SPI) on ft2232_spi.
Multiple flash chip definitions match the detected chip(s): "MX25L12805D", "MX25L12833F", "MX25L12835F/MX25L12873F", "MX25L12845E/MX25L12865E", "MX25L12850F"
Please specify which chip definition to use with the -c <chipname> option.
```

El script `test_issue_101.sh` reproduce el mismo ciclo que la app:

1. **Primer intento sin `-c`:** lanza una lectura como lo haría la app; comprueba las cinco definiciones y el mensaje de ambigüedad, y que no se genera un volcado válido. En la app, este resultado dispara el diálogo de selección.
2. **Reintento con `-c`:** simula que el usuario elige `MX25L12835F/MX25L12873F`; la app reintenta el mismo comando insertando `-c` tras `-p` (`FlashromExecutor.withChipArgument`). Verifica 16.777.216 bytes idénticos a la memoria emulada.
3. **Escritura:** ejecuta `-w` sobre los 16 MB con el chip ya seleccionado y exige `VERIFIED.` y contenido idéntico.

---

## 💾 Emulación de EEPROM I2C 24Cxx (`ch341eeprom`)

El mismo servidor CH341A atiende ahora las transferencias I2C de **`ch341eeprom`** (VID/PID `1a86:5512`). La EEPROM virtual se crea con tamaño configurable y puede precargarse/guardarse en archivo:

- `--eeprom-size <24cxx|bytes>`: modelo o tamaño en bytes (`24c01`..`24c1024`, por defecto `24c1024` = 131072 bytes).
- `--eeprom-file <archivo>`: carga el contenido inicial de la EEPROM.
- `--eeprom-save <archivo>`: guarda la EEPROM al finalizar el emulador.
- `--flash <archivo>` / `--save <archivo>`: equivalentes para la flash SPI (recarga y guardado entre ejecuciones independientes).

### Preparar ch341eeprom para Linux

En Linux x86-64, abre Bash en `emulador_flashrom/`. Necesitas `cc`, `g++`, `make`, `curl`, `tar`, Python 3 y las herramientas de GNU coreutils. Este ejemplo compila la misma revisión de `ch341eeprom` que usa [el script de compilación NDK](../build_extra_abis.sh) y la enlaza con la `libusb` del emulador. El ejecutable se guarda en un directorio temporal.

```bash
work=$(mktemp -d)
rev=d32916e1c5622c378d8985ef9a46426ca6119f13
curl -fsSL "https://codeload.github.com/command-tab/ch341eeprom/tar.gz/$rev" \
    -o "$work/src.tar.gz" &&
tar -xzf "$work/src.tar.gz" -C "$work" --strip-components=1 \
    "ch341eeprom-$rev"/{ch341eeprom.c,ch341funcs.c,ch341eeprom.h} &&
cc -O2 -I"$PWD/local_root/include" "$work/ch341eeprom.c" "$work/ch341funcs.c" \
    -L"$PWD/local_root/lib" -Wl,-rpath,"$PWD/local_root/lib" -lusb-1.0 \
    -o "$work/ch341eeprom_local" &&
export CH341EEPROM_BIN="$work/ch341eeprom_local"
```

En la misma terminal, comprueba con `ldd "$CH341EEPROM_BIN"` que `libusb-1.0.so.0` apunta a `emulador_flashrom/local_root/lib`. La suite escribe y borra datos. Desconecta los programadores físicos antes de probar y usa la biblioteca del emulador.

```bash
./test_ch341eeprom.sh
```

La suite comprueba primero que `ch341eeprom` rechaza los identificadores USB simulados de CH347T, CH347F, FT232H y FT2232H. A continuación prueba los 11 modelos sobre el CH341A virtual. Reutiliza la memoria guardada tras la escritura para comprobar los datos leídos, la verificación positiva, el primer byte distinto y el borrado completo a `0xFF`. Para la 24C1024 comprueba las posiciones 65 535, 65 536 y 131 071. Así cubre el cambio de banco y el final de la memoria.

### Probar una 24C256 virtual

```bash
# Crear una imagen de prueba de 32 KiB en el directorio temporal.
head -c 32768 /dev/urandom > "$work/imagen.bin"
./emulador_flashrom --ch341a --eeprom-size 24c256 --eeprom-save "$work/out.bin" \
    "$CH341EEPROM_BIN" -s 24c256 -w "$work/imagen.bin"

# Lectura de la imagen previamente guardada:
./emulador_flashrom --ch341a --eeprom-size 24c256 --eeprom-file "$work/out.bin" \
    "$CH341EEPROM_BIN" -s 24c256 -r "$work/leido.bin"
cmp "$work/imagen.bin" "$work/leido.bin"
```

Si los archivos son idénticos, `cmp` termina sin mostrar diferencias. `ch341eeprom` puede devolver código 0 incluso ante errores, por lo que la suite también comprueba los mensajes y tamaños de los archivos.

> **Android**. La app empaqueta `ch341eeprom`, `ch347eeprom`, `ft232heeprom`, `memtool`, `minipro`, `avrdude` y `espflasher` para ARM32 y ARM64. Esta suite cubre la EEPROM del CH341A. Para verificar por separado las herramientas v2.0.0 en host, ejecuta desde este directorio:
> - `python3 test_eeprom24_cli.py` (12 perfiles 24C01..24C1024 + `24LC1025`, ACK/WP/canal C)
> - `python3 test_memtool.py` (SPI EEPROM `25LC`, Microwire `93Cxx` x8/x16, DataFlash `AT45DB` 256/264 B, SPI NAND `W25N01GV` con OOB/ECC/bad-block)
> - `python3 test_espflasher.py` (validación de mapa de segmentos 4 KiB/solapamientos/límites en ESP Serial Flasher 2.2.0)
> Consulta la [guía de los demás programadores](../GUIA_USO_EMULADOR.md#integración-i2c-en-android).

---

## 🔐 Validación de Volcados e Integridad (MD5 / SHA-256 & Hex Diff)

Los archivos `.bin` generados durante las pruebas con el emulador pueden auditarse de inmediato:
- **Verificación Criptográfica:** Mediante `md5sum backup.bin` y `sha256sum backup.bin` en terminal o con la opción **"🔒 Verificar Integridad MD5 / SHA-256"** de la app.
- **Comparador Hex Diff con Hashes MD5:** Comparación side-by-side de archivos en **"Comparar Archivos Hex (Diff)"**, mostrando sumas MD5, discrepancias byte a byte y mapa de calor visual por sectores de 4 KB.
- **Suite Pro:** Los volcados son compatibles con las herramientas de la suite Pro (Bóveda Antibrick, Editor Hexadecimal en Vivo con parcheo in-place, inyector MAC Intel GbE `0xBABA`, extractor Windows MSDM y registros SPI), disponibles con el Pase Libre de 15 minutos o compra permanente con **"Sin anuncios de por vida"**.

---

## 🔄 Flujo de Desarrollo

- **Repositorio (`Flash-EEPROM-Tool/emulador_flashrom/`)**: única fuente de verdad y único directorio de ejecución. Todas las modificaciones deben registrarse aquí.
- **No mantener una copia en `~/emulador_flashrom/`**: la copia antigua del home se eliminó para evitar binarios y librerías desincronizados.
- **No mezclar librerías**: la `libusb` de este emulador es específica para flashrom (FTDI/CH341A). La `libusb` de `~/native_test_root` pertenece a minipro y su parche es distinto; copiarla aquí rompe la ruta FTDI y viceversa.
- Para documentación exhaustiva sobre arquitectura, parcheo de `libusb` y simulación JEDEC, consulta [`GUIA_USO_EMULADOR.md`](../GUIA_USO_EMULADOR.md).

## Validación de los ejecutables Android de producción

Desde la raíz del repositorio, con QEMU user-mode (`qemu-arm`, `qemu-aarch64`), Bash, gzip y unzip, ejecuta el mismo conjunto de pruebas sobre los binarios de la app o sobre el archivo firmado.

```bash
bash emulador_flashrom/test_android_engines.sh "$ANDROID_ROOTFS"
bash emulador_flashrom/test_android_engines.sh "$ANDROID_ROOTFS" /tmp/flashrom/outputs/apk/release/app-release.apk
bash emulador_flashrom/test_android_engines.sh "$ANDROID_ROOTFS" /tmp/flashrom/outputs/bundle/release/app-release.aab
```

`ANDROID_ROOTFS` es la carpeta que contiene `system/bin/linker`, `system/bin/linker64`, `system/lib` y `system/lib64` extraídos de las imágenes oficiales ARM de Android API 24. Los ejecutables usan la libusb y libftdi incluidas en la app. Los archivos de trabajo y los enlaces se crean en una carpeta temporal.

El script compara binarios y catálogos del paquete con los del repositorio. Comprueba flashrom dummy con lectura, borrado, escritura y verificación, la ayuda de los tres motores I²C, los catálogos de MiniPro sin entrada interactiva, EEPROM con AVRDUDE dryrun, Microwire, SPI EEPROM y DataFlash simuladas y mapas ESP válidos y solapados. También comprueba el rechazo de imágenes 24LC1025 demasiado cortas. Las pruebas físicas de alimentación, cableado, permisos USB y temporización se realizan por separado.
