<div align="center">

# Flash SPI Tool v2.2.8

### Herramienta profesional multimotor para memorias Flash SPI, EEPROM (I²C/SPI/Microwire), DataFlash, SPI NAND, AVR, Espressif y MiniPro vía USB OTG en Android

[![Release](https://img.shields.io/badge/Release-v2.2.8%20(Build%20138)-007ACC?logo=github&logoColor=white)](https://github.com/Danielk10/Flash-EEPROM-Tool/releases/tag/v2.2.8)
[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024%20a%20API%2037)-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![minSdk](https://img.shields.io/badge/minSdk-24%20(Nougat)-brightgreen?logo=android)](https://developer.android.com/)
[![Architecture](https://img.shields.io/badge/Architecture-Pro%20Suite%20%7C%20Zero--OOM-FF6F00?logo=materialdesignicons&logoColor=white)](https://github.com/Danielk10/Flash-EEPROM-Tool/releases/tag/v1.9.39)
[![ABI](https://img.shields.io/badge/ABI-ARM32%20%7C%20ARM64%20%7C%20x86%20%7C%20x86__64%20%7C%20RISC--V%2064-0091EA?logo=android&logoColor=white)](https://developer.android.com/ndk/guides/abis)
[![NDK](https://img.shields.io/badge/NDK-r30--estable-4CAF50?logo=android&logoColor=white)](https://developer.android.com/ndk)
[![AGP](https://img.shields.io/badge/AGP-9.5.1-blue?logo=android)](https://developer.android.com/studio/releases/gradle-plugin)
[![Gradle](https://img.shields.io/badge/Gradle-9.9.1-02303A?logo=gradle&logoColor=white)](https://gradle.org/)
[![CMake](https://img.shields.io/badge/CMake-4.1.2-orange?logo=cmake&logoColor=white)](https://cmake.org/)
[![Play Billing](https://img.shields.io/badge/Play%20Billing-8.3.0-4285F4?logo=googleplay&logoColor=white)](https://developer.android.com/google/play/billing)
[![AdMob](https://img.shields.io/badge/AdMob-25.5.0-EA4335?logo=googleadmob&logoColor=white)](https://admob.google.com/)
[![Firebase](https://img.shields.io/badge/Firebase%20BoM-35.3.0-FFCA28?logo=firebase&logoColor=black)](https://firebase.google.com/)
[![Flashrom](https://img.shields.io/badge/flashrom-integrado%20(Custom%20Engine)-orange)](https://github.com/flashrom/flashrom)
[![Build](https://img.shields.io/badge/Build-Passing-success?logo=githubactions&logoColor=white)](#)
[![Licencia](https://img.shields.io/badge/Licencia-GPLv3-blue.svg)](./LICENSE.txt)
[![Buy Me A Coffee](https://img.shields.io/badge/Buy%20Me%20a%20Coffee-ffdd00?style=flat-square&logo=buy-me-a-coffee&logoColor=black)](https://buymeacoffee.com/danielpdiai)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-F16061?style=flat-square&logo=ko-fi&logoColor=white)](https://ko-fi.com/danieleliasdiamonvazquez)

<br/>

[![Get it on Google Play](https://upload.wikimedia.org/wikipedia/commons/7/78/Google_Play_Store_badge_EN.svg)](https://play.google.com/store/apps/details?id=com.diamon.curso)

---

</div>

## 📌 Descripción del Proyecto

**Flash SPI Tool** es la solución profesional para Android de lectura, escritura, borrado y verificación de memorias **Flash SPI, LPC/FWH y EEPROM** a través de **USB OTG sin requerir permisos de superusuario (root)**.

Elige la función y la familia antes de seleccionar el chip. Para una Flash SPI NOR usa flashrom con un programador compatible. Para una EEPROM 24C usa el motor I²C del adaptador o el catálogo propio de MiniPro en un XGecu. El botón de ayuda muestra el esquema de conexión y la terminal admite los comandos nativos de cada herramienta.

> **Información de la Versión Actual:**
> - **Descarga oficial:** [Google Play Store](https://play.google.com/store/apps/details?id=com.diamon.curso)
> - **Versión de la App:** `v2.2.8`
> - **Código de Versión (`versionCode`):** `138`
> - **Novedades** · [La versión 2.2.8](./RELEASE_NOTES_v2.2.8.md) corrige el guardado de estado con scripts extensos y evita fallos al abrir o exportar archivos en dispositivos sin gestor SAF.
> - **Arduino UNO con CH340G** · El [firmware Serprog 3](./serprog_arduino_uno_ch340g.ino) recibe la orden completa antes de activar el chip. Descarga el [HEX](./serprog_arduino_uno_ch340g.hex) o exporta los archivos desde Ajustes. Para aplicar esta protección debes [actualizar el Arduino](./GUIA_TECNICA_PARCHE_PTY_USB.md#firmware-serprog-3-para-arduino-uno-con-ch340g) por separado.
> - La app admite instalación desde Android 7.0 (API 24) y apunta a Android 17 (API 37). Consulta los [requisitos de cada herramienta](#-requisitos-del-sistema).
> - **Arquitecturas** · Google Play incluye `armeabi-v7a`, `arm64-v8a`, `x86` y `x86_64`. El [APK y el AAB de GitHub](https://github.com/Danielk10/Flash-EEPROM-Tool/releases/tag/v2.2.8) añaden `riscv64` experimental desde la API 37 ([guía del NDK](GUIA_ARQUITECTURAS_NDK.md)). Las 27 bibliotecas nativas por ABI usan alineación ELF estricta de páginas de 16 KiB, paridad exacta entre ABI y cero `RPATH`/`RUNPATH`.
> - **Seguridad:** Operación 100% en espacio de usuario mediante Android USB Host API; no requiere root.

---

## Plan de trabajo y arquitecturas

El [plan de trabajo de la interfaz y los motores](./PLAN_MULTIMOTOR.md) y la [guía de compilación multiarquitectura](./GUIA_ARQUITECTURAS_NDK.md) documentan la interfaz unificada, la matriz de soporte (**Validado** vs **Experimental**) y el flujo reproducible con NDK r30 para las 5 ABI (GitHub) y 4 ABI (Google Play). La rama estable anterior se conserva intacta en [`v1.9.39-stable`](https://github.com/Danielk10/Flash-EEPROM-Tool/tree/v1.9.39-stable).

## 🔌 Programadores Compatibles y Conexión de Hardware

Flash SPI Tool implementa una arquitectura de comunicación triple de alta fidelidad que admite los programadores de silicio más populares del mercado sin necesidad de controladores propietarios en el sistema operativo del teléfono: USB directo, puente serie PTY/TCP y acceso a bus local (PCI, I2C/DDC, MTD/SPI y puerto paralelo).

| Programador | Modo de Conexión | Identificador USB (VID:PID) | Descripción Técnica y Características |
|---|---|---|---|
| **CH341A / CH347T / CH347F** | USB Directo (`ANDROID_USB_FD`) | `1a86:5512` (CH341A SPI)<br>`1a86:55db` (CH347T Modo 3)<br>`1a86:55de` (CH347F SPI) | Programadores SPI/I2C de alta velocidad. CH347T/F aceptan frecuencia SPI seleccionable en la app (`spispeed=15M/30M/60M`). El descriptor USB se pasa directamente a `libusb` parcheada sin intermediación de drivers de kernel. |
| **Serprog (Arduino, ESP32, RP2040, STM32, Adaptadores UART)** | Pseudo-Terminal PTY / Socket TCP Loopback (`127.0.0.1`) | `2341:0043`/`0001` (Arduino Uno)<br>`2341:0042`/`0010` (Arduino Mega)<br>`2341:8036` (Arduino Leonardo)<br>`2341:8037` (Arduino Micro)<br>`2341:003e` (Arduino Due)<br>`1b4f:9205`/`9206` (SparkFun Pro Micro)<br>`303a:1001` (ESP32-S3/C3/C6 CDC)<br>`303a:0002` (ESP32-S2 CDC)<br>`2e8a:0005`/`000a`/`0009` (RPi Pico & Debug Probe; `2e8a:0003` es RP2040 BOOTSEL → asistente `pico-serprog`)<br>`1a86:7523`/`e523` (CH340)<br>`1a86:55d4` (CH9102F)<br>`1a86:55d3` (CH343)<br>`1a86:55d2` (CH342)<br>`10c4:ea60`/`ea61`/`ea70`/`ea71` (CP2102/04/05/08)<br>`067b:2303`/`23a3`..`23f3` (PL2303)<br>`0403:6015` (FTDI FT230X/FT231X)<br>`0483:5740` (STM32 VCP)<br>`16c0:0483` (Teensyduino)<br>`03eb:2044` (Atmel LUFA) | Protocolo serie estándar configurado de forma transparente a **115.200 baudios** (o configurable). Handshake solicitado `HELLO` con fallback `NOP/ACK`, compatible con el firmware `frser-arduino`, `pico-serprog`, firmwares ESP32 y bridges serie dedicados. El forwarding es transparente: no corrompe secuencias binarias `0xAA 0x55` ni `0x11`/`0x13`. |
| **Bus Pirate (v3 / v3.6 / v4)** | PTY Serial Bridge | `0403:6001` (FTDI FT232R) | Dispositivo multiprotocolo. Conmutación automática a modo binario `BBIO` y control granular de líneas SPI mediante pseudo-terminal maestro/esclavo `/dev/pts/N`. |
| **SPIDriver** | PTY Serial Bridge | `0403:6001` / `0403:6015` (FTDI FT232R / FT230X) | Herramienta de desarrollo SPI a 460.800 baudios con protocolo nativo binario/ASCII, validación de eco `e` y control de Chip Select. |
| **FTDI High-Speed SPI (`ft2232_spi`)** | USB Directo (`ANDROID_USB_FD`) | `0403:6010` (FT2232H)<br>`0403:6011` (FT4232H)<br>`0403:6014` (FT232H)<br>`0403:6041` (FT4233H)<br>`0403:8a98`/`8a99` (TIAO TUMPA/Lite)<br>`0403:bbe2` (KT-LINK)<br>`0403:cff8` (Amontec JTAGkey)<br>`15ba:0003`/`0004`/`002a`/`002b` (Olimex)<br>`1457:5118` (OpenMoko)<br>`096c:1449` (PicoTAP)<br>`18d1:5001`..`5003` (Google Servo) | Soporte completo de hardware MPSSE FTDI de alta velocidad. Resolución inteligente de tipo (`type=232H`, `type=2232H`, `type=busblaster`, `type=flyswatter`) para evitar fallos de inicialización. |
| **Altera USB-Blaster & Clones** | USB Directo (`ANDROID_USB_FD`) | `09fb:6001` (Altera original)<br>`0403:6001` (Clones FTDI FT245/FT232) | Dispositivos JTAG/SPI compatibles con Altera. Detección automática por descriptor de producto para evitar conflictos con adaptadores serie en el mismo VID:PID. |
| **DirtyJTAG (v1 & v2)** | USB Directo (`ANDROID_USB_FD`) | `1209:c0ca` (DirtyJTAG 1)<br>`1209:c0cb` (DirtyJTAG 2) | Firmware abierto para depuración y flasheo SPI sobre microcontroladores STM32 y RP2040. |
| **ST-LINK V3 con SPI Bridge** | USB Directo (`ANDROID_USB_FD`) | `0483:374f` (STLINK-V3S)<br>`0483:3753` (V3 dual VCP)<br>`0483:3754` (V3 no MSD) | Programador de silicio oficial de STMicroelectronics con bridge SPI activo. Excluye variantes V2 o V3E sin bridge. |
| **SEGGER J-Link & OpenSDA** | USB Directo (`ANDROID_USB_FD`) | `1366:*` (SEGGER J-Link)<br>`1fc9:000c` (J-Link OpenSDA) | Compatible con todos los modelos SEGGER mediante `libjaylink` y pasaje directo de descriptor. |
| **Otros Programadores USB Directos** | USB Directo (`ANDROID_USB_FD`) | `0483:dada` (Dediprog SF100/200/600)<br>`04d8:0033` (PICkit 2)<br>`1443:0007` (Digilent SPI)<br>`0955:cf11` (NVIDIA SMA SPI)<br>`10c4:ea60` (Developerbox)<br>`18d1:*` (Google Raiden Debug) | Operación nativa directa en espacio de usuario mediante `dup()` sin flag `FD_CLOEXEC` y `libusb` modificada. |
| **MiniPro / XGecu (v2.0.0)** | USB Directo (`ANDROID_USB_FD`) | `04d8:e11c`/`00de`/`00df` (TL866A/CS)<br>`a466:0a53` (TL866II+, T48, T56 vía `-k`)<br>`a466:1a86` (T76)<br>`04d8:00e0` (Bootloader TL866II+) | Motor MiniPro 0.7.4 integrado con catálogos offline `infoic.xml` y `logicic.xml` verificados por SHA-256. T56/T76 requieren `algorithm.xml` externo para operaciones de chip. |
| **Programadores AVR (AVRDUDE 8.3)** | USB Directo (`ANDROID_USB_FD`) / Serie | `16c0:05dc` (USBasp)<br>`1781:0c9f` (USBtinyISP)<br>`03eb:2104` (AVRISP mkII)<br>Arduino ISP / STK500 | Lectura, escritura y verificación separadas de Flash y EEPROM interna (`-D`) en ATmega/ATtiny con `avrdude.conf` emparejado; fusibles bloqueados en modo estándar. |
| **Placas Espressif (ESP Serial Flasher 2.2.0)** | USB-UART / CDC | `303a:1001`/`0002` (ESP32-S2/S3/C3/C6)<br>Puentes CH340/CP210x/FTDI | Identificación de chip/flash y escritura de segmentos alineados a 4 KiB con validación de solapamientos y límites; sin modificación de eFuses. |

### Gestionar los archivos de trabajo

Toca el nombre de la ROM activa o abre **Archivos del espacio de trabajo**. Entra en una carpeta, selecciona una ROM o toca la papelera de un archivo y confirma su nombre. Si borras la ROM activa, la ruta queda marcada como ausente hasta que elijas o generes otra. Los originales externos que importaste desde el teléfono se conservan.

**Borrar archivos** recorre las carpetas visibles de la app. Incluye las imágenes de `dummy`, los patrones, las lecturas numeradas y formatos como `.bin`, `.rom`, `.img`, `.hex` y `.eep`. También comprueba los primeros 4 KiB de archivos sin extensión o `.dat` para detectar bytes de memoria. Revisa el total y los primeros nombres antes de confirmar. Se conservan los scripts Python, textos, carpetas, archivos ocultos, bibliotecas internas y las copias de recuperación de `vault`. La eliminación es permanente. Exporta antes las lecturas que quieras conservar.

| Comando | Resultado |
| --- | --- |
| `ls` | Primero las carpetas con `[DIR]` y barra final. Los archivos muestran `[BIN]`, `[PY]` o `[FILE]`, nombre y tamaño. |
| `ls -al` | Añade permisos, fecha y los archivos ocultos del usuario. |
| `rm "mi copia.bin"` | Elimina el archivo indicado sin mostrar un diálogo. |
| `rm -- -lectura.bin` | Permite nombres que empiezan por guion. |

La protección de los scripts frente a la limpieza general permite borrarlos individualmente mediante la papelera o `rm`. Usa `rm -r` con cuidado. Borra una carpeta y todo su contenido, incluidos los scripts.

### Cómo programar una EEPROM I2C de la serie 24C y 24LC1025

Desde **v2.0.0**, las EEPROM I2C **24C01 a 24C1024** y **Microchip 24LC1025** están disponibles tanto desde la **pantalla principal unificada** (Función *Memoria externa* → Familia *EEPROM I2C*) como desde la terminal integrada en `arm64-v8a` y `armeabi-v7a`.

Los 12 perfiles disponibles son **24C01, 24C02, 24C04, 24C08, 24C16, 24C32, 24C64, 24C128, 24C256, 24C512, 24C1024** (`0x50`/`0x51`) y **24LC1025** (`0x50`/`0x54`, requiere Pin 3 `A2 → VCC`). Selecciona el modelo en el selector o con `-s` en la terminal. Puedes consultar la lista en la terminal con `ch341eeprom -h` o `ch347eeprom -h`.

Para probar una **24C256 de 32 768 bytes**, usa el zócalo marcado `24Cxx` y concede el permiso USB en Android. Primero guarda una copia con un nombre nuevo y compruébala contra el chip.

```bash
ch341eeprom -s 24c256 -r respaldo.bin
ch341eeprom -s 24c256 -V respaldo.bin
```

Para programar el chip, conserva el respaldo y coloca la imagen nueva `imagen.bin` en el directorio actual de la terminal. Comprueba que mida exactamente 32 768 bytes. **La escritura reemplaza el contenido del chip** y la herramienta puede rellenar o recortar imágenes de tamaño incorrecto.

```bash
ch341eeprom -s 24c256 -w imagen.bin
ch341eeprom -s 24c256 -V imagen.bin
```

Busca `Verified [32768] bytes` en la salida de `-V`. Si ves `failed at offset`, la posición indicada es la primera diferencia. El código de salida puede ser cero incluso ante un fallo. La opción `-e` borra toda la EEPROM, la rellena con `0xFF` y se usa sin archivo.

### Qué programadores y motores incluye v2.2.8

| Programador / Motor | Comando en terminal (o selector UI) | Estado en v2.2.8 |
|---|---|---|
| **CH341A** (`1a86:5512`) — I²C 24C | `ch341eeprom -s 24c256 -r copia341.bin` | **Validado** ([ch341eeprom](https://github.com/command-tab/ch341eeprom), ARM32/ARM64). |
| **CH347T / CH347F** (`1a86:55db`, `1a86:55de`) — I²C 24C + `24LC1025` | `ch347eeprom -s 24lc1025 --addr 0x50 -r copia347.bin` | **Experimental** (Modo T interfaz 2 / Modo F interfaz 4, verificado en CLI simulada). |
| **FT232H / FT2232H / FT4232H** (`0403:6014`, `6010`, `6011`) — I²C AN_113 | `ft232heeprom -s 24c256 --channel A -r copiaft.bin` | **Experimental** (MPSSE AN_113 canales A/B; C/D rechazados; `AD1+AD2` puenteados). |
| **`memtool`** (`25LC`/`95xxx`, `93Cxx` x8/x16, `AT45DB` 256/264 B, `W25N01GV` SPI NAND) | `memtool --list` / `memtool --family microwire --transport ch341a --chip 93c46_x16 -r dump.bin` | **Experimental** (compilado ARM32/ARM64 y validado con `test_memtool.py`; `93Cxx` excluido en CH347; escritura NAND bloqueada). |
| **MiniPro 0.7.4** (`TL866A/CS`, `TL866II+`, `T48`, `T56`, `T76`) | `minipro -k` / `minipro -p AT24C02C -r dump.bin` | **Experimental** (verificado en `emulador_minipro`; catálogos `infoic.xml` y `logicic.xml` con SHA-256; T56/T76 requieren `algorithm.xml` externo). |
| **AVRDUDE 8.3** (`USBasp`, `USBtinyISP`, `AVRISP mkII`, Arduino ISP) | `avrdude -c usbasp -p m328p -U flash:r:avr.bin:r` | **Experimental** (compilado ARM32/ARM64 + `avrdude.conf` 8.3; separa Flash/EEPROM con `-D` y bloquea fusibles en modo estándar). |
| **ESP Serial Flasher 2.2.0** (`ESP8266`, `ESP32`, `C3`, `S3`) | `espflasher --validate-map 0x1000:boot.bin` | **Experimental** (compilado ARM32/ARM64, valida alineación 4 KiB/solapamientos/capacidad, sin escritura de eFuses). |
| **Arduino I²C (CRC-8) y Bus Pirate I²C1** | Sketch [`i2c_eeprom_arduino.ino`](./app/src/main/assets/i2c_eeprom_arduino.ino) / protocolo binario `BBIO1→I2C1→SPI1` | **Simulado**. La interfaz permite sondeo y lectura. La escritura por estos dos protocolos queda fuera de la interfaz. |
| **Python 3.14.11 + `pyftdi1` / `libftdipp1` + Editor / `nano`** | `python3 script.py` / `nano script.py` / botón editor de la terminal | **Integrado (5 ABI, 16 KiB)** con `import ftdi1`, `ANDROID_USB_FD`, `ctypes`, `ssl`, editor con resaltado de sintaxis e importación desde el teléfono. |

> **Nota sobre soporte experimental:** Los motores nuevos compilados en v2.0.0 cuentan con paridad ARM32/ARM64, alineación ELF de 16 KiB y pruebas locales con emuladores/simuladores. Hasta completarse pruebas con placas físicas variadas, permanecen etiquetados como **Experimentales** en la interfaz.

### Compartir un programador entre motores

La [tabla de capacidades](app/src/main/java/com/diamon/curso/core/CapabilityRegistry.java) define las combinaciones por adaptador. [ProgrammerRouter](app/src/main/java/com/diamon/curso/core/backend/ProgrammerRouter.java) también comprueba la familia y las operaciones admitidas por el modelo de memoria. Cambiar de familia limpia el chip seleccionado.

* CH341A puede alternar entre flashrom para SPI NOR, ch341eeprom para 24C y memtool para las familias compatibles. Para 24LC1025 usa CH347 o FTDI H con el motor I²C adecuado, o busca la referencia exacta en MiniPro.
* TL866II+, T48 y T56 comparten el identificador USB `a466:0a53`. La app usa `minipro -k` después del permiso USB. MiniPro gestiona tanto SPI como I²C de acuerdo con su propio catálogo. En T56 y T76 solo se habilitan el sondeo del programador y las consultas de catálogo cuando falta `algorithm.xml`.
* Los programas de acceso USB directo reciben un duplicado del descriptor de Android mediante `ANDROID_USB_FD` y usan la libusb parcheada de la app. FTDI MPSSE también utiliza libftdi. En operaciones serie se abre un puerto independiente y se crea el puente PTY. Los comandos locales, simulados y de ayuda se ejecutan sin el descriptor físico.
* En AVR elige Flash o EEPROM en el selector de familia. El modo EEPROM añade `-D` al escribir. Los archivos Intel HEX mantienen su extensión al preparar la copia de escritura. En ESP se verifica durante la escritura si está marcada la opción de verificación.

### Ejemplos de terminal sin dispositivo

Escribe `help` para ver los [ejemplos completos](app/src/main/res/raw-es/terminal_help.txt). Ejecuta una línea cada vez, en orden y con nombres libres para los archivos de salida. La última línea usa el archivo creado por memtool para comprobar un mapa de segmentos, sin grabar un ESP.

```sh
flashrom -p dummy:emulate=W25Q128FV -r test.bin
ch341eeprom -h
ch347eeprom -h
ft232heeprom -h
ftdi_eeprom --help
python3 --version
python3 -c "import ftdi1; print(ftdi1.get_library_version().version_str)"
nano script.py
minipro -q T48 -L AT24C02C
avrdude -c dryrun -p m328p -U eeprom:r:avr.bin:r
memtool --family microwire --transport sim:93.sim --chip 93c46_x16 -r dump.bin
espflasher --validate-map 0x1000:dump.bin
```

La terminal conserva los parámetros nativos, las comillas y las rutas del espacio de trabajo. La app proporciona los catálogos XML de MiniPro y `avrdude.conf`. Con AVR serie y ESP asigna el puerto PTY real y respeta la velocidad indicada. Se mantienen los controles sobre firmware del programador, protecciones, fusibles y archivos internos. La interfaz de comandos nativos admite operaciones sin interacción por teclado. Los comandos de shell tienen su propio intérprete.

### Recompilar los motores nativos en Android

La rama `main` incluye los ocho motores compilados de forma uniforme con NDK r30 para las cinco arquitecturas (`armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64` y `riscv64`), con alineación estricta de páginas de 16 KiB y paridad exacta de bibliotecas. La [guía del NDK](GUIA_ARQUITECTURAS_NDK.md) explica cómo regenerar motores y generar el AAB de 4 ABI para Google Play (`-PincludeRiscv=false`) o el APK/AAB de 5 ABI para GitHub. Si solo vas a generar la aplicación, ejecuta `./gradlew :app:assembleDebug :app:assembleRelease :app:bundleRelease` con el SDK instalado por `setup-sdk.sh`.

Para regenerar los motores de las cinco ABI desde Linux x86-64, instala `curl`, `tar`, `coreutils`, `binutils`, `patch`, `patchelf`, `flex`, `bison`, `m4`, `meson`, `cmake`, `ninja`, `pkg-config` y `python3`:

```bash
export ANDROID_NDK_HOME=/tmp/android-sdk/ndk/30.0.16248370
# Recompilar los 8 motores en las 5 ABI (ARM32, ARM64, x86, x86_64, riscv64) con alineación 16 KiB:
bash build_all_engines_android.sh
```

Cada script comprueba el SHA-256 de sus fuentes, aplica el parche `ANDROID_USB_FD` en `libusb_1_0.so`, compila OpenSSL 3.5.10 (`-Drpmc=enabled` en `flashrom`), `ftdi_eeprom` (`libconfuse 3.3`), **Python 3.14.11** (`libffi 3.5.2` + OpenSSL 3.5.10), `pyftdi1` (SWIG) y `libftdipp1`, enlaza contra `libftdi1_2.so` y la `libz.so` del sistema Android, y valida clase ELF, PIE, API mínima, alineación estricta `0x4000` (16 KiB) y ausencia de `RPATH`/`RUNPATH`. También se conservan los scripts por motor (`tools/eeprom24/build.sh`, `tools/memtool/build.sh`, `tools/avrdude/build.sh`, `tools/espflasher/build.sh`, `tools/ndk/build_ftdi_eeprom.sh`, `tools/ndk/build_python_ftdi.sh`, `tools/ndk/build_crashlytics_riscv64.sh`).

Consulta la [guía de validación USB e I2C](./GUIA_USO_EMULADOR.md#integración-i2c-en-android) para distinguir las pruebas con el emulador de las que requieren hardware.

### Programadores de bus local (PCI / I2C-DDC / MTD)

Estos backends de flashrom no usan USB y, por tanto, no tienen VID:PID ni aparecen en `USB_AUTO_MAP`/`device_filter.xml`. La app los reconoce como programadores de bus local (`UsbController.LOCAL_PROGRAMMERS`) y no exige conectar un programador USB para lanzarlos. El acceso real depende de que Android/Linux exponga el bus correspondiente (`/sys/bus/pci`, `/proc/bus/pci`, recursos MMIO o nodos `/dev/i2c-*`); en un teléfono convencional suele hacer falta root o un kernel con los controladores adecuados.

| ID de flashrom | Bus | Dispositivo / acceso | Parámetros de ejemplo |
|---|---|---|---|
| `satasii` | PCI | Silicon Image PCI0680 `1095:0680`; SiI 3112/3114/3124/3132/3512 `1095:3112`/`3114`/`3124`/`3132`/`3512` | `-p satasii` |
| `drkaiser` | PCI | Dr. Kaiser PC-Waechter (Actel FPGA) `1803:5057` | `-p drkaiser` |
| `gfxnvidia` | PCI | NVIDIA NV2–GeForce 3/Quadro con flash paralelo (tabla `10de:*` de flashrom) | `-p gfxnvidia` |
| `it8212` | PCI | ITE IT8212F PATA RAID `1283:8212` | `-p it8212` |
| `mediatek_i2c_spi` | I2C | Controladoras MediaTek (p. ej. TSUMOP82JUQ) | `-p mediatek_i2c_spi:bus=0,allow_brick=yes` |
| `mstarddc_spi` | I2C/DDC | Pantallas MSTAR por DDC (ISP en `0x49`) | `-p mstarddc_spi:dev=/dev/i2c-1:49` |
| `parade_lspcon` | I2C | Parade PS175 LSPCON | `-p parade_lspcon:bus=8,allow_brick=yes` |
| `realtek_mst_i2c_spi` | I2C | Hubs DisplayPort Realtek MST | `-p realtek_mst_i2c_spi:bus=0,enter_isp=1,allow_brick=yes` |

> [!NOTE]
> Este grupo también incluye los backends PCI/I2C que ya estaban compilados (`asm106x`, `atavia`, `nicintel`, `nicintel_spi`, `nicintel_eeprom`, `ogp_spi`) y los de Linux (`linux_mtd`, `linux_spi`, `pony_spi`). Los IDs PCI/I2C no se añaden a `USB_AUTO_MAP` porque no son dispositivos USB; añadirlos allí haría que la app intentara inyectarles `ANDROID_USB_FD` y los bloqueara con un error de conexión.

```
                               ┌─────────────────────────┐
                               │   Android USB Host API  │
                               │  (Permiso OTG Aprobado) │
                               └────────────┬────────────┘
                                            │ UsbDeviceConnection
                                            ▼
                               ┌─────────────────────────┐
                               │    USB_AUTO_MAP VID:PID │
                               └────────────┬────────────┘
                                            │
                     ┌──────────────────────┴──────────────────────┐
                     │                                             │
          [ Camino A: Serial PTY / TCP ]                [ Camino B: USB Directo ]
          serprog, buspirate_spi, spidriver             ch341a_spi, ch347, ft2232, etc.
                     │                                             │
          ┌──────────┴──────────┐                       ┌──────────┴──────────┐
          │   PtyBridge.java    │                       │   dup() + fcntl()   │
          │  Motor usb_bridge   │                       │  ANDROID_USB_FD=fd  │
          │  TCP /dev/pts/N     │                       │  libusb parcheada   │
          └──────────┬──────────┘                       └──────────┬──────────┘
                     │                                             │
                     └──────────────────────┬──────────────────────┘
                                            ▼
                               ┌─────────────────────────┐
                               │   flashrom Native Core  │
                               │    (GPLv3 - ARM32/64)   │
                               └────────────┬────────────┘
                                            ▼
                               ┌─────────────────────────┐
                               │    Memoria Flash SPI    │
                               │  (SOIC-8, DIP-8, WSON)  │
                               └─────────────────────────┘
```

> **Camino C (bus local):** los programadores PCI/I2C/MTD/paralelo no pasan por `UsbDeviceConnection`. `flashrom` abre directamente `/sys/bus/pci`, `/dev/i2c-*`, `/dev/mtd*`, `/dev/spidev*` o el puerto paralelo; la app solo le pasa `-p <id>` y no inyecta `ANDROID_USB_FD`.

> [!NOTE]
> **Coexistencia y Aislamiento Seguro entre Dispositivos Seriales y USB Directos:**
> 1. **Detección Dinámica y Desambiguación (`resolveAutoProgrammer`):**
>    - Para identificadores compartidos como `0403:6001` (usado indistintamente por Bus Pirate, SPIDriver, clones de USB-Blaster y adaptadores UART FT232R), el sistema inspecciona las cadenas descriptoras del producto USB. Si el dispositivo indica `"bus pirate"`, se asocia a `buspirate_spi`; si indica `"spidriver"`, se asocia a `spidriver`; si indica `"usb-blaster"`, se asocia a `usbblaster_spi`; si es genérico, solicita selección manual guiada sin forzar un protocolo incorrecto.
>    - De igual modo, en `0403:6015` (FT230X/FT231X), si el nombre no contiene `"spidriver"`, se vincula automáticamente como puente `serprog`.
> 2. **Prevención de Conflictos de Descriptor (`closePtyBridge` / `ensurePtyBridge`):**
>    - Si el usuario selecciona o conmuta hacia un programador USB directo (`ch341a_spi`, `ft2232_spi`, `usbblaster_spi`, `dediprog`, etc.), el puente serie PTY/TCP se destruye inmediatamente y libera todas las interfaces USB en Android, garantizando que el descriptor inyectado (`ANDROID_USB_FD`) sea reclamado limpiamente por `libusb` sin colisiones `LIBUSB_ERROR_BUSY` (`-6`) o `LIBUSB_ERROR_ACCESS` (`-3`).
>    - Al seleccionar un programador serie (`serprog`, `buspirate_spi`, `spidriver`), `FlashromExecutor` pasa `fd = -1` (inhibiendo `ANDROID_USB_FD`) y canaliza el tráfico exclusivamente a través del pseudo-terminal `/dev/pts/N` o del socket TCP loopback local.

---

## 🆓 Características Gratuitas (100% Libres y Sin Restricciones)

Todas las funciones indispensables para el trabajo con chips flash y recuperación de placas son y seguirán siendo **completamente gratuitas y sin límites de uso**:

- 🔍 **Detección Automática y Sondeo (Probe)**: Identificación exhaustiva de fabricantes y modelos JEDEC mediante comandos `RDID` (`0x9F`), `REMS` (`0x90`) y `RES` (`0xAB`).
- 💾 **EEPROM I2C 24Cxx en ARM32 y ARM64**. Lectura, escritura, verificación y borrado por terminal con CH341A, CH347T y FT232H. Los dos últimos son experimentales.
- 📥 **Lectura Completa (Read / Dump)**: Volcado íntegro de la memoria SPI hacia el almacenamiento local o hacia una ruta elegida mediante Android Storage Access Framework (SAF).
- ⚡ **Escritura y Flasheo Seguro (Write / Flash)**: Programación de bloques de memoria con verificación rigurosa byte a byte (`-v`) para certificar que el contenido grabado coincide exactamente con el archivo de origen.
- 🧹 **Borrado Completo de Chip (`--erase`)**: Limpieza de todos los sectores del silicio a estado inicial (`0xFF`) con confirmación de seguridad previa para prevenir borrados accidentales.
- 🧮 **Visor Hexadecimal Mapeado (mmap)**: Inspección de volcados completos con desplazamiento rápido, búsqueda y navegación por offsets sin cargar todo el archivo en la memoria RAM.
- 🔥 **Comparador Hex Diff con Detección Estricta y Mapa de Calor**:
  - **Detección Estricta en Tamaños Diferentes**: Identificación rigurosa byte a byte al comparar volcados de diferente tamaño (ej. 16 MB frente a 1 MB relleno de `0xFF`), descartando falsos positivos de archivos idénticos y señalando bytes excedentes con notación explícita (`XX→--` / `--→XX`).
  - **Cotejo Side-by-Side de Hashes MD5**: Cálculo simultáneo y visualización en paralelo de sumas de verificación MD5 y tamaños exactos en bytes de ambos archivos seleccionados.
  - **Cinta de Calor Visual (`DiffHeatmapView`)**: Mapeo dinámico por sectores de 4 KB con navegación instantánea hacia las diferencias exactas de firmware (`A → B`).
- 📐 **Guía Interactiva de Pinouts de Hardware**: Diagramas visuales en pantalla con asignación de pines y jumpers para encapsulados **DIP-8**, **SOIC-8** y **WSON-8**, así como diagramas para CH341A, Arduino Serprog, Bus Pirate y SPIDriver.
- 🎛️ **Terminal Interactiva Integrada**: Consola real en la parte inferior con comandos tipo shell dentro del espacio de trabajo (`ls`, `cd`, `pwd`, `cat`, `touch`, `mkdir`, `cp`, `mv`, `rm`, `echo`, `clear`, `history`, `help`), herramientas nativas del shell de Android (`grep`, `wc`, `sha256sum`, tuberías y redirecciones), historial de comandos, copiar/pegar, atajos de línea y ejecución directa de cualquier comando de flashrom (`flashrom -p ...`) o de `ch341eeprom`, `ch347eeprom` y `ft232heeprom` más atajos guiados (`read`, `write`, `verify`, `probe`, `erase`, `chip`, `programmer`). Los comandos interactivos/TUI que bloquearían la consola (`vi`, `top`, `less`, shells interactivos o `logcat` continuo) se rechazan con un aviso, la entrada estándar se redirige a `/dev/null` y el botón **Abortar** también detiene comandos del shell.
- 📂 **Espacio de Trabajo Multi-Archivo**: Importación de una o varias ROMs a la vez, selector visual de ROM activa (`bios.bin` o cualquier otro archivo o subcarpeta), lectura del chip a un archivo con nombre personalizado y gestión de archivos del workspace desde el menú **Archivos del espacio de trabajo**. Los archivos y carpetas internos del sistema quedan ocultos en la terminal y en los selectores.
- 🗂️ **Operaciones Multiarchivo y por Regiones**: Soporte nativo del archivo de layout (`-l layout.txt`) combinado con múltiples `-i región:archivo` para leer (`-r`), escribir (`-w`), verificar (`-v`) o extraer (`-x`) regiones independientes en una sola pasada, con validación automática en el emulador local.
- 🛰️ **Servicio en Primer Plano**: Las operaciones de lectura, escritura, verificación, borrado y extracción se ejecutan bajo un servicio en primer plano (`FlashromOperationService`) con notificación persistente. La notificación se solicita al crear el servicio y una operación nueva iniciada mientras Android cierra la anterior no se pierde, evitando que Android interrumpa el proceso nativo de flashrom.
- 🧪 **Modo Dummy de Pruebas**: Simulación de chips virtuales (ej. `W25Q128FV`, `MX25L6436`, `SST25VF040`) para pruebas de software sin necesidad de conectar hardware real. Las pruebas rápidas del menú funcionan con cualquier programador seleccionado y guardan sus binarios generados en el espacio de trabajo normal; el programador `dummy` seleccionado requiere una ROM real cargada y opera sobre una copia independiente.
- 📤 **Exportación de Firmware Serprog**: Extracción del firmware `serprog` incluido en los assets para grabarlo en Arduino, ESP32, RP2040 u otros microcontroladores compatibles.

---

## 💎 Flash SPI Tool Pro Suite (Monetización Ética & Híbrida)

Para respaldar el mantenimiento continuo del proyecto sin comprometer las operaciones básicas de silicio, la suite de ingeniería avanzada **Flash SPI Tool PRO** está disponible desde la versión 1.9.0 con un esquema de monetización justo, transparente y accesible:

### Esquema de Acceso Flexible y Justo
1. **Pase Pro Gratuito de 15 Minutos con Nube Firebase**: Cualquier usuario puede desbloquear la suite Pro completa de forma 100% gratuita durante 15 minutos continuos con solo visualizar un anuncio de video bonificado (Rewarded Video de Google AdMob). El pase cuenta con **persistencia multinivel en Firebase Firestore (colección `pro_passes`)**, respaldo local firmado con SHA-256 (`.flash_spi_pro_pass.dat`) y Google Cloud Backup para que no se pierda al reinstalar la app o limpiar datos. Puede renovarse indefinidamente. La activación usa `max(vencimiento actual, ahora + 15 min)`: un pase activo de mayor duración (por ejemplo, uno heredado de 12 horas) nunca se recorta.
2. **Desbloqueo Permanente In-App ($5.00 USD)**: Compra única de por vida mediante Google Play Billing (`remove_ads_pro`, con compatibilidad para los identificadores legacy `remove_ads` y `donacion_pizza`) con reconocimiento permanente de licencia (`acknowledgePurchase`) para técnicos profesionales.
3. **Sin anuncios de por vida**: Tanto con el Pase de 15 minutos como con la compra de por vida, se suprimen en su totalidad los banners, anuncios nativos e intersticiales publicitarios.

### Herramientas Avanzadas de la Suite Pro
- 🛡️ **Bóveda de Seguridad y Respaldo Pre-Flash Antibrick**:
  - **Snapshot Automático Pre-Flash**: Respaldo instantáneo del chip con hash SHA-256 en la bóveda de seguridad antes de cualquier operación destructiva de escritura (`-w`) o borrado (`--erase`).
  - **Rollback de Emergencia en 1 Clic**: Restauración instantánea del último volcado funcional garantizado en caso de interrupción de energía o corrupción de firmware.
- 🔐 **Verificador Criptográfico de Integridad MD5, SHA-1, SHA-256 y CRC32 (Streaming Zero-OOM)**:
  - **Acceso Directo desde el Menú Principal**: Opción dedicada **"Verificar Integridad MD5 / SHA-256"** para auditar y certificar el volcado cargado en cualquier instante.
  - **Verificador SHA-256 multi-dump**: pantalla dedicada para añadir varios volcados del mismo chip, calcular su SHA-256 en streaming y confirmar si todos coinciden.
  - **Cálculo multialgoritmo en streaming**: Generación en streaming (MD5, SHA-1, SHA-256 y CRC32) sobre canales NIO para archivos de hasta 64 MB o más sin sobrecargar la memoria RAM del teléfono.
  - **Cotejo inteligente con portapapeles**: Comparación automática en tiempo real contra hashes del portapapeles con confirmación visual de coincidencia.
  - **Copia instantánea y Sidecars GNU**: Botones rápidos para copiar hashes MD5 o SHA-256 al portapapeles con un solo toque y exportación de archivos sidecar estándar GNU (`.sha256` y `.md5`) compatibles con la utilidad de consola `sha256sum -c`.
- ✏️ **Editor Hexadecimal en Vivo con Parcheo In-Place**:
  - Inspección celda a celda con diálogo interactivo en múltiples bases (Hexadecimal, Decimal, Binario, ASCII) y edición de valores de 8, 16 y 32 bits con orden de bytes Little-endian / Big-endian (LE/BE) persistido entre sesiones. La cuadrícula mantiene siempre el orden físico de los bytes para no alterar la orientación del volcado.
  - Resaltado visual ámbar (`#FFB300`) para identificar de inmediato todos los bytes alterados.
  - Pila completa de **Deshacer/Rehacer (Undo/Redo)** basada en transacciones atómicas (`PatchTransaction`).
  - Capacidad de **Guardar y Flashear** directamente el archivo modificado a la memoria en un solo paso.
- 🌐 **Inyector MAC Intel GbE LAN con Checksum NVM 0xBABA**:
  - Detección automática de la región LAN de Intel en BIOS de placas base.
  - Asistente para reemplazar la dirección MAC física (EUI-48).
  - **Recálculo criptográfico automático de la suma de comprobación NVM `0xBABA`** para prevenir errores de tarjeta de red no operativa (`PXE-E05`).
- 🔑 **Extractor de Clave Windows OEM desde Tablas MSDM ACPI**:
  - Escaneo automático de tablas ACPI en el firmware de la BIOS.
  - Decodificación del algoritmo Base24 para recuperar la clave de producto original de 25 caracteres de Windows instalada de fábrica.
- 🔓 **Desbloqueo de Registros SPI SR1, SR2 y SR3 en 1 Clic**:
  - Desactivación con un solo clic de los bits de protección contra escritura de hardware (`--wp-disable`) en registros de estado.
- 🚀 **Activación y Verificación de Quad Enable (Bit QE)**:
  - Habilitación y consulta del bit QE en el registro SR2 para memorias Quad-SPI de alta velocidad requeridas por BIOS y GPUs modernas.

---

## 📱 Requisitos del Sistema

- **Dispositivo Móvil:** Teléfono o tablet Android con puerto USB Type-C o Micro-USB y soporte para **USB Host / OTG**.
- La instalación requiere **Android 7.0 (API 24)** o superior. Para las EEPROM I2C de la serie 24C usa [la terminal integrada](#cómo-programar-una-eeprom-i2c-de-la-serie-24c).
- En v1.9.39, `libpci.so.3` usa la ruta ACPI literal en Android 7 y 8, donde no están disponibles `glob` y `globfree`. En QEMU con las bibliotecas de Android 7, `flashrom` completó el borrado, la escritura, la verificación y la lectura SPI simulados en ambas arquitecturas.
- **Permisos Root:** **No requeridos**. La aplicación se ejecuta de forma completamente estándar aprovechando el sistema de permisos de Android `UsbManager` y descriptores de archivo pasados a capas nativas.
- **Accesorios Recomendados:**
  - Cable adaptador USB OTG de buena calidad.
  - Pinza clip de prueba SOIC-8 (Pomona 5250 o compatible) o socket ZIF DIP-8.
  - Adaptador de nivel de voltaje de 1.8V para memorias de bajo voltaje (ej. Winbond 25Q64FW/JW).

---

## 🏗️ Arquitectura del Sistema y Funcionamiento Interno

### 1. Manejo Seguro de Permisos y Descriptores USB en Android
Android protege el acceso directo a los nodos de `/dev/bus/usb/` mediante permisos de Linux en el sandbox de cada aplicación. Flash SPI Tool supera esta limitación técnica mediante dos estrategias de puente nativo:

- **Estrategia para Programadores Seriales (Camino A):** La app crea un par de pseudo-terminales maestro/esclavo (`/dev/pts/N`) mediante llamadas JNI (`openpty`) blindadas con la técnica del **Dummy Slave FD** para evitar la reversión a modo cooked del kernel. El puerto serie físico es transferido bidireccionalmente por un motor nativo C++ multihilo (`usb_bridge.cpp`) con prioridad `-8` y llamadas directas `ioctl(USBDEVFS_BULK)` o mediante un **Socket TCP local (`127.0.0.1`)** de latencia ultra baja.  
  👉 *Documentación completa:* Consulta la [Guía Técnica del Parche PTY USB](./GUIA_TECNICA_PARCHE_PTY_USB.md).

- **Estrategia para Programadores USB Directos (Camino B):** La aplicación solicita autorización formal al usuario mediante `UsbManager.requestPermission()`. Tras la confirmación, obtiene el descriptor de archivo de la conexión con `connection.getFileDescriptor()`. Debido a que Android activa por defecto el flag `O_CLOEXEC` en dicho descriptor, una rutina JNI ejecuta `dup()` y remueve el flag con `fcntl(newFd, F_SETFD, flags & ~FD_CLOEXEC)`, inyectando el nuevo descriptor en el entorno con `ANDROID_USB_FD`. Para eludir el cierre sistemático de descriptores de archivo en Android 10+ (`ProcessBuilder`), el proceso se bifurca en C++ (`fork()` + `execv()`). Una versión modificada de `libusb` intercepta este descriptor con `usbi_alloc_device()` y `libusb_wrap_sys_device()`.  
  👉 *Documentación completa:* Consulta la [Guía Técnica del Parche Libusb en Android](./GUIA_TECNICA_PARCHE_LIBUSB_ANDROID.md).

### 2. Rutas del Sistema y Runtime
Para garantizar que las librerías dinámicas y binarios nativos resuelvan sus dependencias sin errores de reubicación, la aplicación crea enlaces simbólicos en tiempo de ejecución:

- **Ruta de compilación canónica:** `/data/data/com.diamon.curso/files/usr`
- **Ruta en tiempo de ejecución:** `/data/user/0/com.diamon.curso/files/usr`
- **Binarios nativos:** Empaquetados en `jniLibs/<abi>` con nombres terminados en `.so` para satisfacer las políticas de empaquetado del instalador de paquetes de Android. La variante de 64 bits se compila con alineación de páginas de 16KB (`-Wl,-z,max-page-size=16384`) para Android 15+; los ejecutables EEPROM de 32 bits también usan alineación de 16 KiB.

### 3. Servicio en Primer Plano y Notificación Persistente
Las operaciones que invocan el motor nativo de flashrom se notifican a `FlashromOperationService`, un servicio en primer plano de tipo `dataSync` que mantiene viva la ejecución mientras el usuario cambia de aplicación o apaga la pantalla. El servicio publica una notificación persistente con el estado de la operación (lectura, escritura, verificación, borrado o extracción) y se detiene automáticamente al finalizar, abortar o destruir la actividad principal. Requiere los permisos `FOREGROUND_SERVICE` y `FOREGROUND_SERVICE_DATA_SYNC`, además del permiso de notificaciones ya existente en Android 13+.

Desde la versión 2.2.7 el servicio se promueve en primer plano en `onCreate()`, incluso si la operación termina enseguida, y su máquina de estados (`LifecycleState`) conserva la nueva solicitud cuando Android aún está cerrando la instancia anterior. Los avisos de progreso tardíos ya no reactivan un servicio detenido ni bloquean el siguiente intento; las pruebas `FlashromOperationServiceTest` cubren el arranque rápido, las solicitudes duplicadas, el reinicio durante el cierre y el fallo de lanzamiento.

---

## ⚙️ Compilación del Proyecto y Configuración del SDK

Para compilar el proyecto se debe seguir la directriz oficial establecida en [`GEMINI.md`](./GEMINI.md):

### 1. Instalación Automática del SDK de Android
El SDK, NDK y CMake se instalan en el directorio `/tmp/android-sdk` ejecutando el script provisto:
```bash
bash setup-sdk.sh
```

### 2. Compilación del APK
Una vez configurado el SDK, compila la aplicación utilizando el Gradle Wrapper del proyecto:

- **Compilación de depuración (Debug):**
  ```bash
  ./gradlew assembleDebug
  ```
- **Compilación de producción (Release):**
  ```bash
  ./gradlew :app:assembleRelease :app:bundleRelease
  ```

La biblioteca PCI de las cinco arquitecturas se incluye en el repositorio. Para regenerarla con el NDK de Linux, exporta `ANDROID_NDK_HOME` y ejecuta `bash build_extra_abis.sh armeabi-v7a arm64-v8a x86 x86_64 riscv64`. El [parche de compatibilidad](./tools/pciutils/android-api24.patch) conserva la expansión de comodines en versiones que la admiten.

### 3. Ubicación del APK Generado
Para mantener el árbol de trabajo limpio, Gradle redirige todos los artefactos de salida hacia `/tmp/`:
```text
/tmp/flashrom/outputs/apk/debug/app-debug.apk
/tmp/flashrom/outputs/apk/release/app-release.apk
/tmp/flashrom/outputs/bundle/release/app-release.aab
```

---

## 🧪 Pruebas Locales con el Emulador Flashrom (`emulador_flashrom`)

El repositorio incluye un **emulador local de silicio y hardware multiprotocolo** desarrollado en C++ dentro del directorio [`emulador_flashrom/`](./emulador_flashrom/). Este emulador simula un chip **GigaDevice GD25Q80 (1 Megabyte)** con soporte completo de comandos SPI e implementa los puentes de comunicación de los cinco programadores soportados para permitir pruebas completas sin periféricos conectados:

1. **Compilar el Emulador:**
   ```bash
   cd emulador_flashrom
   make clean && make
   ```
2. **Probar los 5 Modos de Emulación:**
   - **Emulador CH341A (Socket UNIX):**
     ```bash
     ./emulador_flashrom --ch341a ./flashrom_local.sh -p ch341a_spi -VVV
     ```
   - **Emulador Serprog (PTY Virtual):**
     ```bash
     ./emulador_flashrom --serprog &
     ./flashrom_local.sh -p serprog:dev=./serprog_pty:115200 -r dump.bin
     kill %1
     ```
   - **Emulador Bus Pirate (PTY Virtual):**
     ```bash
     ./emulador_flashrom --buspirate &
     ./flashrom_local.sh -p buspirate_spi:dev=./buspirate_pty -r dump.bin
     kill %1
     ```
   - **Emulador SPIDriver (PTY Virtual):**
     ```bash
     ./emulador_flashrom --spidriver &
     ./flashrom_local.sh -p spidriver:dev=./spidriver_pty -r dump.bin
     kill %1
     ```
   - **Emulador FTDI FT232H (USB Directo / libftdi):**
     ```bash
     ./emulador_flashrom --ftdi ./flashrom_local.sh -p ft2232_spi:type=232H -r dump.bin
     ```
3. **Ejecutar las pruebas**. Para la prueba del CH341A, [prepara primero `ch341eeprom` para Linux](./emulador_flashrom/README.md#preparar-ch341eeprom-para-linux).
   ```bash
   ./test_all_devices.sh
   python3 test_serprog_progress.py
   ./test_multifile_regions.sh
   ./test_issue_101.sh
   ./test_ch341eeprom.sh
   python3 test_eeprom24_cli.py
   ```
   `test_eeprom24_cli.py` comprueba los 11 perfiles en la CLI común de CH347T y FT232H con un archivo de memoria temporal.

   `test_serprog_progress.py` reproduce la escritura parcial de páginas en una Winbond W25Q128.V de 16 MiB por TCP y PTY. Comprueba el progreso, la lectura completa y la detección de un byte diferente.

   `test_all_devices.sh` comprueba automáticamente los cinco modos. `test_multifile_regions.sh` valida las operaciones con archivo de layout y múltiples regiones (`-r`, `-w`, `-v` y `-x`) sobre un chip virtual de 1 MB. `test_ch341eeprom.sh` valida `ch341eeprom` sobre la EEPROM I2C 24Cxx virtual (escritura, verificación correcta/fallida, lectura y borrado en los 11 modelos). `flashrom_local.sh` ya carga la `libusb` parcheada y `libftdi1` desde `local_root/lib`; **no requiere `LD_LIBRARY_PATH` externo**.

Para un desglose paso a paso de las opciones de emulación y validación de protocolos, consulta la [Guía de Uso del Emulador](./GUIA_USO_EMULADOR.md).

---

## 📑 Diagramas de Conexión y Pinouts de Referencia

La aplicación integra diagramas interactivos accesibles desde el menú principal para los encapsulados y programadores más habituales:

### Encapsulados Flash SPI Típicos (SOIC-8 / DIP-8 / WSON-8)
```
          ┌───┬───┐
   /CS ───┤ 1   8 ├─── VCC (3.3V / 1.8V)
  MISO ───┤ 2   7 ├─── /HOLD
   /WP ───┤ 3   6 ├─── SCK
   GND ───┤ 4   5 ├─── MOSI
          └───┴───┘
```

> **¡ADVERTENCIA IMPORTANTE DE VOLTAJE!**
> La gran mayoría de memorias modernas de la serie 25Q operan a **3.3V** o **1.8V**. Muchos programadores CH341A comerciales genéricos ("Black Edition") tienen una falla de diseño de fábrica que alimenta las líneas de datos SPI con 5V a pesar del jumper de 3.3V. Utiliza siempre un multímetro para verificar el voltaje en el pin 8 (VCC) o conecta un adaptador de nivel para evitar daños permanentes en el chip de memoria.

---

## 📚 Índice de Documentación Técnica y Arquitectura

Para facilitar la auditoría, mantenimiento y extensión del proyecto, se detallan a continuación las guías especializadas disponibles en el repositorio:

| Documento | Temática Principal | Audiencia y Utilidad |
|---|---|---|
| [**Guía Técnica del Parche PTY USB**](./GUIA_TECNICA_PARCHE_PTY_USB.md) | Análisis del bug de Line Discipline en terminales Linux, solución con **Dummy Slave FD**, prevención de overrun en CH340 y arquitectura del motor en C++ multihilo (`usb_bridge.cpp`). | Desarrolladores de firmware, programadores seriales (Serprog, Bus Pirate, SPIDriver). |
| [**Guía Técnica del Parche Libusb en Android**](./GUIA_TECNICA_PARCHE_LIBUSB_ANDROID.md) | Bypass de restricciones SELinux en Android sin root, inyección `ANDROID_USB_FD`, lecturas atómicas de descriptor con `ioctl` y preservación de FDs en Android 10+ vía JNI `fork()`/`execv()`. | Ingenieros de bajo nivel trabajando con `libusb` y herramientas de silicio nativas. |
| [**Especificación de Optimización de Velocidad USB**](./PROPUESTAS_OPTIMIZACION_USB_VELOCIDAD.md) | Especificación del transporte dual Socket TCP Loopback (`127.0.0.1`) vs PTY, eliminación del Garbage Collector del flujo en tiempo real y memoria `mmap` Zero-Copy. | Optimización de rendimiento y benchmarks. |
| [**Reporte Solución PTY Serprog / Bus Pirate**](./REPORTE_SOLUCION_PTY_SERPROG_BUSPIRATE_SPIDRIVER.md) | Informe histórico y técnico de resolución de corrupción de bytes `0x11` y `0x13` (`S_CMD_O_SPIOP`). | Diagnóstico de comunicaciones serie. |
| [**Reporte Parche Libusb Android**](./REPORTE_PARCHE_LIBUSB_ANDROID.md) | Informe técnico del cambio de enfoque destructivo (`*ctx = NULL`) a quirúrgico (`core.c` + `usbi_alloc_device`). | Historial de portabilidad nativa. |
| [**Reporte Optimización PTY Asíncrono**](./REPORTE_OPTIMIZACION_PTY_USB_ASYNC.md) | Implementación de `poll()` JNI, colas `UsbRequest` y beacons de sincronización `0xAA 0x55`. | Mitigación de timeouts de hardware. |
| [**Guía de Uso del Emulador Flashrom**](./GUIA_USO_EMULADOR.md) | Manual interactivo para ejecutar la suite de emulación de hardware sin dispositivos físicos conectados. | Pruebas locales y CI/CD. |
| [**Guía de Configuración de Monetización**](./GUIA_CONFIGURACION_PLAY_CONSOLE_MONETIZACION.md) | Pasos de Google Play Console para el producto `remove_ads_pro` (y IDs legacy), AdMob Rewarded Video/Nativo/Banner, consentimiento UMP y persistencia Firestore del Pase Pro de 15 minutos. | Administración y publicación en Play Store. |
| [**Guía de Optimización para Google Play**](./GUIA_OPTIMIZACION_GOOGLE_PLAY.md) | Buenas prácticas de compilación, ofuscación R8, firma y verificación del AAB/APK antes de publicar. | Preparación de lanzamientos y control de calidad. |
| [**Guía de Arquitecturas NDK (5 ABI y 16 KiB)**](./GUIA_ARQUITECTURAS_NDK.md) | Compilación cruzada uniforme de las 5 ABI, paridad de bibliotecas, Crashlytics NDK y DataStore para `riscv64`, y validación QEMU/ELF. | Compilación multiarquitectura y auditoría ELF. |
| [**Notas de lanzamiento v2.2.8**](./RELEASE_NOTES_v2.2.8.md) | Estabilidad del estado de instancia y lanzamiento seguro de selectores de archivo. | Resumen bilingüe de cambios de la versión vigente. |

---

## 📜 Licencia y Atribución

Este proyecto es software libre y de código abierto distribuido bajo la licencia **GNU General Public License v3.0**. Consulta el archivo [`LICENSE.txt`](./LICENSE.txt) para más información.

### Pila Tecnológica y Dependencias Gradle

Las dependencias y versiones oficiales del proyecto se gestionan centralizadamente mediante Gradle Version Catalogs ([`gradle/libs.versions.toml`](./gradle/libs.versions.toml)) y [`app/build.gradle`](./app/build.gradle):

| Componente / Herramienta | Versión | Declaración / Artefacto | Propósito |
| :--- | :--- | :--- | :--- |
| **Gradle Wrapper** | `9.9.1` | `gradle-9.9.1-bin.zip` | Motor de construcción del proyecto |
| **Android Gradle Plugin (AGP)** | `9.5.1` | `com.android.application` | Plugin oficial de compilación para Android |
| **Android NDK** | `30.0.16248370` | `ndkVersion` (NDK r30 estable) | Compilación nativa C/C++ con soporte de páginas de 16 KB |
| **CMake** | `4.1.2` | `externalNativeBuild.cmake` | Sistema de compilación de `usb_bridge.cpp` |
| **Compilador SDK (`compileSdk`)** | `API 37` | `compileSdk { version = release(37) }` | Compatibilidad total con Android 17 |
| **SDK Objetivo (`targetSdk`)** | `API 37` | `targetSdk 37` | Últimas políticas de Google Play Store |
| **SDK Mínimo (`minSdk`)** | `API 24` | `minSdk 24` | Android 7.0 Nougat en adelante |
| **Java Compatibility** | `Java 11` | `JavaVersion.VERSION_11` | Compatibilidad de bytecode Java |
| **Google Play Billing** | `8.3.0` | `com.android.billingclient:billing` | Compras in-app permanentes (8.x estable hasta 2027 sin errores en Android 14) |
| **Google Mobile Ads (AdMob)** | `25.5.0` | `com.google.android.gms:play-services-ads` | Banner adaptativo, tarjeta nativa, intersticial y video recompensado; integración directa sin mediación |
| **User Messaging Platform (UMP)** | `4.0.0` | `com.google.android.ump:user-messaging-platform` | Gestión de consentimiento RGPD y normativas de privacidad en EE. UU. |
| **Google Play HSDP Shim** | `2.2.0` | `com.google.android.play:hsdp` | Resuelve crash por `targetPackageName is null` en `HsdpShimActivity` |
| **Firebase BoM** | `35.3.0` | `com.google.firebase:firebase-bom` | BoM unificado (Firestore, Crashlytics 21.1.1, Crashlytics NDK y Analytics) |
| **USB Serial for Android** | `3.12.0` | `com.github.mik3y:usb-serial-for-android` | Comunicación con dispositivos serie USB (FTDI, CH34x, CP210x, CDC) |
| **AndroidX AppCompat** | `1.8.0` | `androidx.appcompat:appcompat` | Soporte de UI retrocompatible |
| **Google Material Design** | `1.14.0` | `com.google.android.material:material` | Componentes visuales Material Design |
| **AndroidX ConstraintLayout** | `2.2.2` | `androidx.constraintlayout:constraintlayout` | Disposición de vistas reactiva |
| **AndroidX DocumentFile** | `1.1.0` | `androidx.documentfile:documentfile` | Soporte para Android Storage Access Framework (SAF) |
| **Microsoft AppCenter** | `5.0.6` | `com.microsoft.appcenter:appcenter-*` | Telemetría y diagnóstico |
| **Testing** | `JUnit 4.13.2`, `Mockito 5.25.0`, `Espresso 3.7.0`, `Ext JUnit 1.3.0` | `libs.*` | Suite de pruebas unitarias e instrumentadas |

### Proyectos y Bibliotecas Nativas de Terceros
- **[flashrom](https://github.com/flashrom/flashrom)** — Licencia GPL-2.0+
- **[MiniPro](https://gitlab.com/DavidGriffith/minipro)** (`0.7.4`, rev. `3e2f491`, catálogos `infoic.xml` y `logicic.xml`) — Licencia GPL-3.0+ · Ver [`app/src/main/assets/minipro/NOTICE.txt`](./app/src/main/assets/minipro/NOTICE.txt)
- **[AVRDUDE](https://github.com/avrdudes/avrdude)** (`8.3` + `avrdude.conf`) — Licencia GPL-2.0+ · Ver [`app/src/main/assets/avrdude/COPYING`](./app/src/main/assets/avrdude/COPYING) y [`NOTICE.txt`](./app/src/main/assets/avrdude/NOTICE.txt)
- **[esp-serial-flasher](https://github.com/espressif/esp-serial-flasher)** (`2.2.0`, Espressif Systems) — Licencia Apache 2.0 · Ver [`app/src/main/assets/espflasher/LICENSE`](./app/src/main/assets/espflasher/LICENSE) y [`NOTICE.txt`](./app/src/main/assets/espflasher/NOTICE.txt)
- **[ch341eeprom](https://github.com/command-tab/ch341eeprom)**, **[ch347eeprom](https://github.com/minkione/ch347eeprom)** e **[IMSProg](https://github.com/bigbigmdm/IMSProg)** (referencia de controladores EEPROM) — Licencia GPL-3.0+ · Ver [`app/src/main/assets/eeprom24/COPYING`](./app/src/main/assets/eeprom24/COPYING) y [`NOTICE.txt`](./app/src/main/assets/eeprom24/NOTICE.txt)
- **[libusb](https://github.com/libusb/libusb)** — Licencia LGPL-2.1+
- **[usb-serial-for-android](https://github.com/mik3y/usb-serial-for-android)** — Licencia MIT
- **[pciutils](https://github.com/pciutils/pciutils)** — Licencia GPL-2.0+
- **[libftdi](https://developer.intra2net.com/git/libftdi)** — Licencia LGPL-2.1+
- **[libjaylink](https://gitlab.zapb.de/libjaylink/libjaylink)** — Licencia GPL-2.0+
- **[zlib](https://zlib.net/)** — Licencia zlib (biblioteca del sistema Android)
- **[OpenSSL](https://www.openssl.org/)** (`3.5.10 LTS`, soporte RPMC en `flashrom`) — Licencia Apache 2.0
- **[libconfuse](https://github.com/libconfuse/libconfuse)** (`3.3`, enlazada estáticamente en `ftdi_eeprom`) — Licencia ISC
- **[AndroidX DataStore](https://android.googlesource.com/platform/frameworks/support/)** (`shared_counter` JNI para `riscv64`) — Licencia Apache 2.0 · Ver [`app/src/main/cpp/third_party/datastore/README.md`](./app/src/main/cpp/third_party/datastore/README.md)
- **[Firebase Crashlytics NDK](https://github.com/firebase/firebase-android-sdk/tree/main/firebase-crashlytics-ndk)** (`21.1.1` + Crashpad / mini_chromium / LSS compilado para `riscv64`) — Licencias Apache 2.0 y BSD 3-Clause · Ver [`app/src/main/cpp/third_party/crashlytics-ndk/README.md`](./app/src/main/cpp/third_party/crashlytics-ndk/README.md)

### Colaboradores y Agradecimientos Especiales
- **Jesse Li-Yates ([jegly](https://github.com/jegly))** — Autor del fork [flashrom for Android](https://github.com/jegly/flashrom-android), cuyas correcciones del diálogo de chips ambiguos, window insets, comparador HEX de 64 MB, verificador SHA-256 y `allowBackup=false` se integraron en la v1.9.31.
- **fsvip** — Pruebas de hardware y especificaciones para el soporte de CH347F / CH347.
- **mingming987** — Pruebas de hardware FT232H (FT2232) y reportes de ambigüedad de chips ([issue #101](https://github.com/Danielk10/Flash-EEPROM-Tool/issues/101)).
- **Mohsen** — Detectó y comunicó el bajo contraste de los botones de los diálogos de confirmación en el tema oscuro.

---

## ☕ Apoyo y Donaciones

Si este proyecto te ha sido de utilidad y deseas apoyar el desarrollo continuo:

[![Buy Me A Coffee](https://img.buymeacoffee.com/button-api/?text=Cómprame%20un%20café&emoji=☕&slug=danielpdiai&button_colour=FFDD00&font_colour=000000&font_family=Cookie&outline_colour=000000&coffee_colour=ffffff)](https://buymeacoffee.com/danielpdiai)
[![Support me on Ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/danieleliasdiamonvazquez)
