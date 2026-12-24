# Flash SPI Tool v2.0.0 (versionCode 126)

24 de diciembre de 2026 / December 24, 2026

## Español

**🎄 ¡Feliz Navidad y próspero Año Nuevo!** Gracias por acompañarnos todo este año con sus pruebas, reportes y sugerencias. Como regalo navideño lanzamos **Flash SPI Tool v2.0.0**, nuestra mayor actualización hasta la fecha para Android ARM32 y ARM64 (API 24–37, alineación de 16 KiB, USB OTG sin root).

### Novedades principales

- **Interfaz unificada multimotor y seguridad de sesiones:** selector de **Función** (Memoria externa, AVR MCU, Placa Espressif, Programador universal MiniPro, Flashrom directo) y **Familia**, catálogo buscable con alias y recientes, barra de estado de operación siempre visible con botón **Detener**, confirmación detallada previa a escritura/borrado con SHA-256 y respaldo previo recomendado, y bloqueo exclusivo de operaciones físicas entre interfaz y terminal.
- **9 nuevos diagramas interactivos de conexión (`PinoutView`):** EEPROM I²C 24Cxx, **Microchip 24LC1025** (destacando Pin 3 `A2 → VCC`), **FTDI AN_113 MPSSE I²C** (`AD1+AD2` puenteados), **CH347T/F**, **Microwire 93Cxx** (`ORG x8/x16`), **DataFlash AT45DB** (con aviso de pinout SOIC-8 distinto a 25Q), **AVR ICSP 6 pines**, **ESP8266/ESP32 UART 3.3V** y **zócalo ZIF MiniPro/XGecu**.
- **Integración de MiniPro 0.7.4 (`TL866A/CS`, `TL866II+`, `T48`, `T56`, `T76`):** extracción bajo demanda con verificación SHA-256 atómica de `infoic.xml` y `logicic.xml`, buscador offline por flujo de baja RAM, detección por `-k`, comando `minipro` en terminal y aviso claro cuando `T56`/`T76` requieren `algorithm.xml`.
- **Ampliación de memorias y buses (experimental):**
  - EEPROM I²C 24C01–24C1024 + **`24LC1025`** (`0x50`/`0x54`) en **CH341A**, **CH347T/F** y **FT232H/FT2232H/FT4232H** (canales MPSSE A/B; C/D excluidos).
  - Motor nativo **`memtool`** para **SPI EEPROM** (`25LC`/`95xxx`), **Microwire `93Cxx` x8/x16** (CH341A/FTDI; excluido en CH347), **DataFlash `AT45DB`** (páginas 256/264 B preservadas) y **SPI NAND `W25N01GV`** (lectura/verificación con datos o `--raw-oob`, marcas de bloques defectuosos e informe ECC; escritura protegida).
- **Microcontroladores AVR y placas Espressif (experimental):**
  - **AVRDUDE 8.3** con su `avrdude.conf` emparejado para `USBasp`, `USBtinyISP`, `AVRISP mkII` y cargadores Arduino/STK500, separando Flash y EEPROM (`-D`) y manteniendo fusibles/lock bloqueados en operaciones estándar.
  - **ESP Serial Flasher 2.2.0** (`espflasher`) para ESP8266/ESP32/C3/S3 por UART/CDC con validación estricta de segmentos de 4 KiB, solapamientos y capacidad, sin escritura de eFuses.
- **Asistentes de firmware y corrección de colisiones USB:** `2e8a:0003` se reconoce ahora correctamente como **RP2040 BOOTSEL** (no serprog) con guía de instalación de `pico-serprog`; nuevo sketch dedicado `i2c_eeprom_arduino.ino` con protocolo CRC-8; soporte I²C binario en Bus Pirate con retorno limpio a SPI; y exportación de registros saneados.

### Estado de validación

Se mantiene intacta toda la compatibilidad de `flashrom`, `ch341eeprom`, terminal, visor/comparador HEX, bóveda Antibrick y Pro Suite de v1.9.39 (rama de respaldo `v1.9.39-stable`). Todas las pruebas unitarias (209), lint, auditorías ELF (16 KiB, sin RPATH) y suites de emuladores locales (`emulador_flashrom`, `emulador_minipro`, `eeprom24`, `memtool` y `espflasher`) pasaron satisfactoriamente. Las combinaciones marcadas como **Experimentales** en la interfaz cuentan con compilación ARM32/ARM64 y pruebas simuladas/emuladas, quedando pendientes de validación adicional sobre hardware físico variado.

---

## English

**🎄 Merry Christmas & Happy New Year!** Thank you for supporting Flash SPI Tool throughout the year with your feedback and hardware test reports. As our holiday release, **Flash SPI Tool v2.0.0** brings our biggest multi-engine update yet for Android ARM32 and ARM64 (API 24–37, 16 KiB ELF alignment, rootless USB OTG).

### Highlights

- **Unified multi-engine workbench & session safety:** **Function** (External memory, AVR MCU, Espressif board, MiniPro universal programmer, Flashrom direct) and **Family** selectors, searchable component catalog with aliases & recents, always-visible operation status bar with **Stop** control, detailed pre-write/erase confirmation with SHA-256 & backup prompt, and exclusive hardware session locking across UI and terminal.
- **9 new contextual wiring diagrams (`PinoutView`):** I²C 24Cxx, **Microchip 24LC1025** (highlighting Pin 3 `A2 → VCC`), **FTDI AN_113 MPSSE I²C** (`AD1+AD2` bridged), **CH347T/F**, **Microwire 93Cxx** (`ORG x8/x16`), **DataFlash AT45DB** (non-standard SOIC-8 pinout warning), **AVR 6-pin ICSP**, **ESP8266/ESP32 3.3V UART**, and **MiniPro/XGecu ZIF socket orientation**.
- **MiniPro 0.7.4 integration (`TL866A/CS`, `TL866II+`, `T48`, `T56`, `T76`):** on-demand SHA-256 verified extraction of `infoic.xml` & `logicic.xml`, low-RAM streaming offline catalog search, `-k` hardware detection, `minipro` terminal command, and clear `algorithm.xml` gating notice for `T56`/`T76`.
- **Expanded memory families & adapters (experimental):**
  - I²C 24C01–24C1024 + **`24LC1025`** (`0x50`/`0x54`) on **CH341A**, **CH347T/F**, and **FT232H/FT2232H/FT4232H** (MPSSE channels A/B only; C/D excluded).
  - Native **`memtool`** engine for **SPI EEPROM** (`25LC`/`95xxx`), **Microwire `93Cxx` x8/x16** (CH341A/FTDI; excluded on CH347), **DataFlash `AT45DB`** (256/264 B page preservation), and **SPI NAND `W25N01GV`** (data vs `--raw-oob`, factory bad-block preservation, ECC reporting, write-gated).
- **AVR microcontrollers & Espressif boards (experimental):**
  - **AVRDUDE 8.3** with matching `avrdude.conf` for `USBasp`, `USBtinyISP`, `AVRISP mkII`, and Arduino/STK500 bootloaders — separating Flash and EEPROM (`-D`) while blocking fuse/lock writes in standard mode.
  - **ESP Serial Flasher 2.2.0** (`espflasher`) for ESP8266/ESP32/C3/S3 over UART/CDC with strict 4 KiB alignment, overlap, and flash capacity checks — zero eFuse writes.
- **Firmware assistants & USB collision fixes:** `2e8a:0003` is now properly recognized as **RP2040 BOOTSEL** (not serprog) with `pico-serprog` guidance; dedicated `i2c_eeprom_arduino.ino` sketch with CRC-8 framing; Bus Pirate binary I²C protocol with clean return to SPI; and sanitized diagnostic log sharing.

### Validation status

Full compatibility with v1.9.39 `flashrom`, `ch341eeprom`, terminal, HEX viewer/diff, Antibrick vault, and Pro Suite is preserved (`v1.9.39-stable` branch kept intact). All 209 unit tests, Android Lint, 16 KiB/RPATH ELF audits, and local emulator/simulator suites (`emulador_flashrom`, `emulador_minipro`, `eeprom24`, `memtool`, `espflasher`) passed. Combinations marked **Experimental** in the UI are built for both ARM32/ARM64 and verified via emulator/simulation while awaiting further physical hardware testing across board variants.
