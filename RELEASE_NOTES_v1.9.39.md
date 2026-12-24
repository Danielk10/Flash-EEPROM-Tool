# Flash SPI Tool v1.9.39 (versionCode 125)

24 de diciembre de 2026 / December 24, 2026

## Español

**¡Feliz Navidad! 🎄** Gracias por compartir sus pruebas y por pedirnos compatibilidad con más programadores.

### EEPROM I2C de la serie 24C

La terminal incluye tres comandos en Android ARM de 32 y 64 bits. El CH341A ahora también funciona en la variante de 32 bits. El soporte para CH347T y FT232H es experimental.

| Programador | Lectura de una 24C256 de 32 KiB |
|---|---|
| CH341A | `ch341eeprom -s 24c256 -r copia341.bin` |
| CH347T | `ch347eeprom -s 24c256 -r copia347.bin` |
| FT232H | `ft232heeprom -s 24c256 -r copiaft.bin` |

- Selecciona el modelo correcto entre los 11 perfiles de 24C01 a 24C1024. Guarda una copia antes de modificar el chip. Sustituye `-r` por `-V` para comparar la copia con el chip.
- La terminal comprueba el dispositivo USB y usa la conexión autorizada por Android. El CH347F y el FT2232H siguen fuera de estos comandos I2C.
- Los dos controladores experimentales exigen imágenes del tamaño correcto, conservan los archivos existentes y verifican por relectura las escrituras y los borrados.
- La ayuda de la terminal está disponible en español, inglés, chino simplificado y chino tradicional.

### Compatibilidad y validación

Se corrigió la solicitud de descriptores USB en ARM32 y la carga de `flashrom` en Android 7 y 8. Las pruebas locales incluyeron los ejecutables de ambas arquitecturas, memoria simulada y los programas reales de Linux con el emulador. Falta validar los dos controladores experimentales con programadores USB físicos.

## English

**Merry Christmas! 🎄** Thank you for sharing your test results and asking us to support more programmers.

### 24C series I2C EEPROMs

The terminal now includes three commands on 32-bit and 64-bit ARM Android. CH341A support extends to 32-bit devices. CH347T and FT232H support is experimental.

| Programmer | Read a 32 KiB 24C256 |
|---|---|
| CH341A | `ch341eeprom -s 24c256 -r backup341.bin` |
| CH347T | `ch347eeprom -s 24c256 -r backup347.bin` |
| FT232H | `ft232heeprom -s 24c256 -r backupft.bin` |

- Choose the correct model from 11 profiles covering 24C01 through 24C1024. Back up the chip before modifying it. Replace `-r` with `-V` to compare the backup against the chip.
- The terminal checks the USB device and uses the Android-authorized connection. These I2C commands do not cover CH347F or FT2232H.
- The two experimental drivers check image size, preserve existing backup files and verify writes and erases by reading the chip back.
- Terminal help is available in English, Spanish, Simplified Chinese and Traditional Chinese.

### Compatibility and validation

This release fixes USB descriptor requests on ARM32 and `flashrom` startup on Android 7 and 8. Local tests covered both ARM architectures, simulated memory and the Linux tools running against the emulator. The two experimental drivers still need testing with physical USB programmers.
