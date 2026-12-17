# Flash SPI Tool v1.9.35 (versionCode 121) — correcciones de terminal, verificación de escritura y acceso Pro

Fecha / Date: 17 de diciembre de 2026 / December 17, 2026

> **Publicado / Published:** compilado y firmado con el SDK de Android. Publicado en GitHub Releases.

---

## 🇪🇸 Español

### 📌 Resumen

Esta versión evoluciona la aplicación en profundidad: la consola de comandos pasa a ser una **terminal interactiva real** dentro del espacio de trabajo, se añaden **operaciones multiarchivo y por regiones** de flashrom, las tareas nativas se protegen con un **servicio en primer plano**, el editor hexadecimal admite **valores de 8, 16 y 32 bits con orden LE/BE**, y toda la interfaz se renueva con localización completa en **5 idiomas** y compatibilidad auditada de **API 24 a API 37**.

### 🛠️ Cambios

- **Terminal interactiva real:**
  - Ejecución directa de comandos `flashrom` y atajos guiados (`read`, `write`, `verify`, `probe`, `erase`, `chip`, `programmer`).
  - Comandos de archivos dentro del espacio de trabajo (`ls`, `cd`, `pwd`, `cat`, `touch`, `mkdir`, `cp`, `mv`, `rm`, `echo`, `clear`, `history`, `help`), además de herramientas nativas de Android (`grep`, `wc`, `sha256sum`), tuberías y redirecciones mediante `/system/bin/sh`.
  - Historial navegable, copiar/pegar, atajos de línea, tabulación, cursor, abortar y limpiar; panel de controles plegable que el usuario decide cuándo ocultar o mostrar (sin maximizado automático).
  - Protección contra bloqueos: los comandos interactivos/TUI que esperan entrada o lanzan menús de pantalla completa (`vi`, `top`, `less`, shells interactivos, `logcat` continuo, etc.) se rechazan con un aviso localizado; la entrada estándar de flashrom y del shell se redirige a `/dev/null`, y el botón **Abortar** ahora también termina comandos del shell.
  - **Corrección de teclado:** la caja de entrada de comandos permanece visible al escribir; al abrirse el teclado el panel de controles se adapta y se desplaza sin ocultarse automáticamente, reservando espacio para el historial y la barra de entrada.
  - **Comandos nativos completos:** la terminal acepta todos los parámetros nativos de flashrom (`-h`, `-L`, `-R`, `--flash-name`, `--flash-size`, `--ifd`, `--fmap-file`, `--read-repeated`, `--progress`, `--wp-status`, `--wp-list`, etc.) además de las herramientas de archivos y shell; las operaciones Pro de protección de escritura (`--wp-disable`, `--wp-enable`, `--wp-range`, `--wp-region`) exigen Pro activo.
  - **Verificación de escritura corregida:** la casilla **Verificar escritura** inicia desmarcada; al marcarla flashrom verifica realmente tras escribir (sin `-n`) en GUI, terminal, modo dummy y operaciones por regiones; desmarcada añade `-n` de forma coherente. El snapshot pre-flash Pro se aplica ahora a todas las rutas de escritura.
  - Los archivos y carpetas internos del sistema quedan ocultos en la terminal y en los selectores de archivos; solo se muestran archivos del usuario y ROMs importadas/leídas.
- **Operaciones multiarchivo y por regiones:**
  - Importación de varias ROMs, selector de ROM activa, lectura del chip a un archivo con nombre personalizado y gestor de archivos del espacio de trabajo.
  - Nuevo motor `FlashromLayout` para interpretar archivos de layout (`-l layout.txt`) con múltiples `-i región:archivo` y ejecutar lectura (`-r`), escritura (`-w`), verificación (`-v`) y extracción (`-x`) de regiones independientes.
- **Servicio en primer plano:**
  - Nuevo `FlashromOperationService` con notificación persistente para mantener activo el proceso nativo de flashrom durante operaciones largas.
  - Ciclo de vida conectado a inicio, finalización, aborto, ambigüedad de chip y destrucción de la actividad; permisos `FOREGROUND_SERVICE` y `FOREGROUND_SERVICE_DATA_SYNC`.
- **Editor hexadecimal industrial:**
  - Edición de valores de 8, 16 y 32 bits con conversión automática entre Little-endian y Big-endian (`HexEndianUtils`).
  - Selector de orden de bytes LE/BE persistido entre sesiones; la cuadrícula mantiene el orden físico de los bytes.
- **Interfaz y experiencia de usuario:**
  - Nueva paleta oscura, botones con estados de color, paneles y campos redondeados, e iconos propios para las acciones de terminal, portapapeles, historial y controles.
  - Controles adaptativos con desplazamiento de altura máxima para pantallas pequeñas, grandes y orientación horizontal.
  - Menú reorganizado: estado Pro siempre visible, herramientas agrupadas en **Herramientas**, configuración en **Configuración**, y Política de privacidad y Acerca de en el nivel superior; se eliminaron emojis de las opciones y se conserva la estrella ⭐ en el texto de modo Pro. Las etiquetas del menú ya no usan barras `/`, salvo el ítem **Acerca de / Licencias**.
  - **Acerca de** rediseñado: cabecera con icono, versión y número de build, contenido reorganizado en secciones claras con enlaces y texto profesional en los 5 idiomas.
  - Pantallas secundarias y diálogos unificados con la nueva paleta y mayor contraste: Política de privacidad, Ajustes de programador, Sumas SHA-256, Hex Diff, editor hexadecimal, diálogos de selección/lectura/regiones, pinouts y diálogo Pro; se reemplazaron colores heredados y se mejoró la legibilidad sobre fondos oscuros.
  - Diálogo Pro actualizado con la lista completa y verificada de herramientas disponibles: se añadieron **Quad Enable (Bit QE)** y **verificación SHA-256 multi-volcado**, se detallaron las capacidades del editor hexadecimal y de la bóveda Antibrick, y se retiraron referencias a funciones no implementadas.
  - Desbloqueo Pro inmediato tras compra permanente o pase de video para la herramienta solicitada; las funciones gratuitas siguen disponibles sin Pro y las herramientas Pro exigen Pro activo.
  - Menú: el ítem de operaciones multiarchivo/regiones ya no muestra paréntesis ni el nombre «flashrom».
- **Localización completa:**
  - Todas las cadenas de interfaz y la ayuda de la terminal están traducidas en `values`, `values-es`, `values-zh`, `values-zh-rCN` y `values-zh-rTW`.
  - Claves sincronizadas en los cinco idiomas, sin duplicados ni marcadores de formato inconsistentes; se eliminaron cadenas y recursos sin uso.
- **Compatibilidad API 24–37 y estabilidad:**
  - Eliminado el uso de `java.nio.file` para mantener compatibilidad con API 24 y retirado un atributo de recurso introducido en API 27; los insets edge-to-edge se aplican solo desde API 35.
  - Corrección de la facturación en emuladores para evitar el fallo de `ProxyBillingActivity` y corrección de la condición de carrera al reconocer compras (`acknowledgePurchase`).
  - Limpieza de código muerto, importaciones y recursos sin uso.
- **Versión:** `versionCode 121`, `versionName 1.9.35`.

### ✅ Validación

- **181 pruebas unitarias** superadas con 0 fallos y 0 errores (`testDebugUnitTest`), incluyendo las suites de terminal, layout multirregión, endianness y facturación.
- `lintDebug` sin errores.
- Suite de emulación local: `test_all_devices.sh` con **5/5** dispositivos (Serprog, Bus Pirate, SPIDriver, CH341A y FTDI FT232H) y `test_multifile_regions.sh` con **4/4** operaciones de regiones (lectura, escritura, verificación y extracción).
- Compilaciones `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `assembleRelease` y `bundleRelease` completadas con éxito; APK y AAB firmados y verificados.
- Instalación de la compilación de producción en dispositivo Android vía ADB.

---

## 🇺🇸 English

### 📌 Overview

This release brings a deep upgrade: the command console becomes a **real interactive terminal** inside the workspace, **multi-file and multi-region** flashrom operations are added, native tasks are protected by a **foreground service**, the hex editor supports **8, 16 and 32-bit values with LE/BE byte order**, and the entire UI is refreshed with full localization in **5 languages** and audited compatibility from **API 24 through API 37**.

### 🛠️ Changes

- **Real interactive terminal:**
  - Direct execution of `flashrom` commands and guided shortcuts (`read`, `write`, `verify`, `probe`, `erase`, `chip`, `programmer`).
  - Workspace file commands (`ls`, `cd`, `pwd`, `cat`, `touch`, `mkdir`, `cp`, `mv`, `rm`, `echo`, `clear`, `history`, `help`), plus native Android shell tools (`grep`, `wc`, `sha256sum`), pipes and redirections through `/system/bin/sh`.
  - Navigable history, copy/paste, line shortcuts, tab completion, cursor, abort and clear; collapsible controls panel that the user chooses when to hide or show (no automatic maximize/collapse).
  - Hang protection: interactive/TUI commands that wait for input or open full-screen menus (`vi`, `top`, `less`, interactive shells, continuous `logcat`, etc.) are rejected with a localized notice; stdin for flashrom and the shell is redirected from `/dev/null`, and the **Abort** button now also stops shell commands.
  - **Keyboard fix:** the command input box stays visible while typing; when the keyboard opens, the controls panel adapts and scrolls without hiding automatically, reserving space for the log and input bar.
  - **Complete native commands:** the terminal accepts all native flashrom parameters (`-h`, `-L`, `-R`, `--flash-name`, `--flash-size`, `--ifd`, `--fmap-file`, `--read-repeated`, `--progress`, `--wp-status`, `--wp-list`, etc.) plus file/shell tools; Pro write-protection operations (`--wp-disable`, `--wp-enable`, `--wp-range`, `--wp-region`) require active Pro.
  - **Verify Write checkbox fixed:** it starts unchecked; when checked, flashrom actually verifies after writing (without `-n`) across GUI, terminal, dummy mode and region operations; when unchecked it adds `-n` consistently. The Pro pre-flash snapshot now applies to every write path.
  - System/internal files and folders are hidden in the terminal and file pickers; only user-created files and imported/read ROMs are shown.
- **Multi-file and region operations:**
  - Import multiple ROMs, active ROM selector, read chip data to a custom-named file, and workspace file manager.
  - New `FlashromLayout` engine to parse layout files (`-l layout.txt`) with multiple `-i region:file` entries and run read (`-r`), write (`-w`), verify (`-v`) and extract (`-x`) operations on independent regions.
- **Foreground service:**
  - New `FlashromOperationService` with a persistent notification to keep the native flashrom process alive during long operations.
  - Lifecycle wired to start, finish, abort, chip ambiguity and activity destruction; `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_DATA_SYNC` permissions.
- **Industrial hex editor:**
  - 8, 16 and 32-bit value editing with automatic Little-endian / Big-endian conversion (`HexEndianUtils`).
  - Persistent LE/BE byte-order selector; the grid keeps the physical byte order.
- **UI and user experience:**
  - New dark palette, stateful button colors, rounded panels and inputs, and dedicated icons for terminal, clipboard, history and controls.
  - Adaptive controls with max-height scrolling for small, large and landscape screens.
  - Reorganized menu: Pro status always visible, tools grouped under **Tools**, settings under **Settings**, and Privacy Policy and About at the top level; emojis removed from menu items while keeping the ⭐ star in Pro Mode text. Menu labels no longer use `/` slashes except the **About / Licenses** item.
  - **About** redesigned: header with icon, version and build number, content reorganized into clear sections with links and professional copy in all 5 languages.
  - Secondary screens and dialogs unified with the new palette and higher contrast: Privacy Policy, Programmer Settings, SHA-256 Checksums, Hex Diff, hex editor, selection/read/region dialogs, pinouts and the Pro dialog; legacy colors were replaced and readability over dark backgrounds improved.
  - Pro dialog updated with the complete, verified feature list: added **Quad Enable (Bit QE)** and **multi-dump SHA-256 verification**, detailed the hex editor and Antibrick vault capabilities, and removed references to unimplemented features.
  - Immediate Pro unlock of the requested tool after lifetime purchase or rewarded video pass; free tools remain available without Pro and Pro tools require active Pro.
  - Menu: the multi-file/regions item no longer shows parentheses or the word “flashrom”.
- **Full localization:**
  - All UI strings and terminal help are translated in `values`, `values-es`, `values-zh`, `values-zh-rCN` and `values-zh-rTW`.
  - Synchronized keys across all five languages, with no duplicates or placeholder mismatches; unused strings and resources were removed.
- **API 24–37 compatibility and stability:**
  - Removed `java.nio.file` usage to preserve API 24 compatibility and dropped an API 27 resource attribute; edge-to-edge insets now apply only from API 35.
  - Fixed billing emulator handling to avoid the `ProxyBillingActivity` crash and fixed the `acknowledgePurchase` race condition.
  - Dead code, unused imports and unused resources cleanup.
- **Version:** `versionCode 121`, `versionName 1.9.35`.

### ✅ Validation

- **181 unit tests** passed with 0 failures and 0 errors (`testDebugUnitTest`), including terminal, multi-region layout, endianness and billing suites.
- `lintDebug` completed with no errors.
- Local emulator suites: `test_all_devices.sh` passed **5/5** devices (Serprog, Bus Pirate, SPIDriver, CH341A and FTDI FT232H) and `test_multifile_regions.sh` passed **4/4** region operations (read, write, verify and extract).
- `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `assembleRelease` and `bundleRelease` builds succeeded; signed APK and AAB verified.
- Production build installed on an Android device via ADB.
