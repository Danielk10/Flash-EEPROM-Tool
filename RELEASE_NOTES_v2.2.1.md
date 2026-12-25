# Flash SPI Tool v2.2.1 · Android · 131

25 de diciembre de 2026 / December 25, 2026

## Español

- **Python 3.14.11 oficial integrado y soporte completo `pyftdi1` / `libftdipp1` en las cinco ABI:** compilado con NDK r30 (`libpython3_14.so`, `libpython3_bin.so`, `libpyftdi1.so` + `ftdi1.py` y `libftdipp1_3.so`), con `libffi 3.5.2` (`ctypes`) y OpenSSL 3.5.10 (`ssl`/`hashlib`) integrados y paso directo de `ANDROID_USB_FD` sobre USB OTG. Alineación estricta de **16 KiB** y paridad exacta de 27 bibliotecas por ABI.
- **Editor de scripts en pestaña `Editor` de la terminal (estilo C-PIC) y mini `nano`:** alterna entre las pestañas **Terminal** y **Editor** sin dividir ni perder espacio vertical; edita scripts Python (`.py`), configuraciones (`.conf`, `.layout`) o texto con numeración de líneas, resaltado de sintaxis acotado, plantilla FTDI, carga desde el teléfono y ejecución inmediata (`python3`) con comandos `nano`/`edit`.
- **Interfaz compacta sin scroll y terminal legible con teclado abierto:** selector de binarios (`ROM:`) y todos los controles principales caben en pantalla sin scroll incluso con anuncios activos, el teclado nunca tapa la terminal ni el editor, el texto de sugerencia de la caja de comandos ya no se corta y el desplazamiento automático muestra siempre el último comando.

**Distribución:** Google Play recibe el AAB limpio de **4 ABI** (`arm64-v8a`, `armeabi-v7a`, `x86` y `x86_64`, ya que Play limita actualmente `riscv64` a WearOS). Este lanzamiento de GitHub distribuye el APK y AAB firmados con las **cinco arquitecturas**, incluida `riscv64` completa (motores + OpenSSL RPMC + `ftdi_eeprom` + Python 3.14/`pyftdi1`/`libftdipp1` + DataStore + Crashlytics NDK).

## English

- **Official embedded Python 3.14.11 with full `pyftdi1` and `libftdipp1` support across all five ABIs:** natively cross-compiled with NDK r30 (`libpython3_14.so`, `libpython3_bin.so`, `libpyftdi1.so` + `ftdi1.py`, and `libftdipp1_3.so`) with built-in `libffi 3.5.2` (`ctypes`), OpenSSL 3.5.10 (`ssl`/`hashlib`), and direct `ANDROID_USB_FD` USB OTG handoff. Strict **16 KiB** page alignment and exact 27-library parity per ABI.
- **Tabbed `Editor` panel inside the terminal (C-PIC style) and mini `nano`:** switch between the **Terminal** and **Editor** tabs without splitting vertical space; create/edit Python (`.py`), configuration (`.conf`, `.layout`), and text scripts with line numbers, bounded syntax highlighting, a ready-to-run FTDI template, phone storage import, and one-tap execution (`python3`) plus `nano`/`edit` console commands.
- **Compact no-scroll layout and keyboard-safe terminal:** the active binary ROM selector and all main controls fit on screen without scrolling even with ads shown, the keyboard never covers the terminal or editor, the terminal command box hint fits without clipping, and auto-scroll always keeps the latest command visible.

**Distribution:** Google Play delivers the clean **4-ABI** AAB (`arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`, as Google Play currently limits `riscv64` to WearOS). This GitHub release ships signed **5-ABI** APK and AAB packages including full `riscv64` support (engines + OpenSSL RPMC + `ftdi_eeprom` + Python 3.14/`pyftdi1`/`libftdipp1` + DataStore + Crashlytics NDK).
