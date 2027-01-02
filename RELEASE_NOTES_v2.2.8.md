# Flash SPI Tool v2.2.8 · Android · 138

2 de enero de 2027 / January 2, 2027

## Español

- Corregido el cierre inesperado al guardar el estado de la actividad con scripts o comandos extensos (`TransactionTooLargeException`, issue #115). Los editores y visores de texto grande ya no se incluyen en el estado de instancia.
- Evitado el fallo al abrir o exportar archivos en dispositivos sin gestor de archivos SAF (`ActivityNotFoundException`, issue #114). El visor hexadecimal, SHA-256, comparador y las exportaciones usan un lanzador seguro con alternativa y aviso localizado.
- La importación y exportación de archivos sigue disponible mediante el selector del sistema o el respaldo compatible.

El APK y el AAB de GitHub incluyen ARM e Intel de 32 y 64 bits y RISC-V de 64 bits experimental (API 37 o superior con el NDK r30 estable). Google Play recibe las cuatro arquitecturas ARM e Intel. El firmware Serprog 3 adjunto sigue siendo el de la versión 2.2.6.

## English

- Fixed the crash when saving activity state with large scripts or commands (`TransactionTooLargeException`, issue #115). Large editors and text viewers are no longer included in the instance state.
- Prevented crashes when opening or exporting files on devices without a SAF file manager (`ActivityNotFoundException`, issue #114). The hex viewer, SHA-256, diff tool, and export actions now use a safe launcher with a fallback and a localized message.
- File import and export remain available through the system picker or the compatible fallback.

The GitHub APK and AAB include 32-bit and 64-bit ARM and Intel, plus experimental 64-bit RISC-V (API 37 or later with the stable r30 NDK). Google Play receives the four ARM and Intel architectures. The attached Serprog 3 firmware is unchanged from version 2.2.6.
