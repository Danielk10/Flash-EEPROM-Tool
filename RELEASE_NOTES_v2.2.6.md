# Flash SPI Tool v2.2.6 · Android · 136

26 de diciembre de 2026 / December 26, 2026

## Español

- Corregimos el indicador que podía quedarse en el 20 % al grabar una imagen completa. Ahora flashrom cuenta los bloques que se borran y las páginas que quedan por escribir.
- Serprog vacía el búfer TCP sin intentar una operación de puerto serie. El registro indica si el puente utiliza TCP o PTY con C++, o PTY con Java en modo de compatibilidad.
- El firmware Serprog 3 para Arduino UNO con CH340G rechaza las órdenes incompletas antes de activar el chip. Exporta el archivo `.ino` o `.hex` desde Ajustes y actualiza la placa por separado.
- Para confirmar que los datos coinciden, activa **Verificar escritura** o pulsa **Verificar ROM** después de grabar. Espera a que aparezca `VERIFIED.`.

El APK y el AAB de GitHub incluyen ARM e Intel de 32 y 64 bits y RISC-V de 64 bits experimental desde la API 36. Google Play recibe las cuatro arquitecturas ARM e Intel.

## English

- Fixed a progress indicator that could stop at 20% when writing a full image. Flashrom now counts the blocks selected for erasure and the pages that still need programming.
- Serprog drains TCP input without issuing a serial port command. The log identifies the active bridge as TCP or PTY with C++, or PTY with Java in compatibility mode.
- Serprog firmware 3 for Arduino UNO with CH340G rejects incomplete requests before selecting the chip. Export the `.ino` or `.hex` file from Settings and update the board separately.
- To confirm that the data matches, enable **Verify Write** or run **Verify ROM** after writing. Wait for `VERIFIED.`.

The GitHub APK and AAB include 32-bit and 64-bit ARM and Intel, plus experimental 64-bit RISC-V from API 36. The Google Play bundle includes the four ARM and Intel architectures.
