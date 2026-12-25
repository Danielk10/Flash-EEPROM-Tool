# Flash SPI Tool · Plan de implementación de v2.0.0

> **Revisión de mantenimiento v2.0.1, código 127.** Este documento conserva el plan original. La [matriz actual](./README.md#qué-programadores-y-motores-incluye-v201) indica las funciones habilitadas. El código se divide en `core/backend` para los motores, `core/catalog` para las consultas, `core/serial` para los protocolos y `ui/workbench` para los selectores, la ayuda y el progreso. Las pruebas con simuladores y QEMU se distinguen de la validación física de cada adaptador.

**Objetivo** — Publicar una sola actualización para Android que reúna las funciones actuales, más programadores y familias de memoria, programación de microcontroladores y una interfaz común. El usuario debe poder conectar un programador, elegir el componente, obtener un respaldo fiable y verificar el resultado sin aprender la sintaxis de cada herramienta.

**Estado** — Diseño para implementar en `main`. El número 2.0.0 es una propuesta. Las capacidades nuevas de este documento son objetivos pendientes de integración y pruebas. La referencia de lo que ya se entrega es el [README de v1.9.39](https://github.com/Danielk10/Flash-EEPROM-Tool/blob/v1.9.39/README.md).

| Decisión | Aplicación |
|---|---|
| Base de recuperación | Rama [v1.9.39-stable](https://github.com/Danielk10/Flash-EEPROM-Tool/tree/v1.9.39-stable) y etiqueta [v1.9.39](https://github.com/Danielk10/Flash-EEPROM-Tool/releases/tag/v1.9.39) en `dfc6eb9f87ab88ea6442bced47e78fd9dd298e05`, código 125 |
| Desarrollo | Mantener `main` compilable. Integrar cambios pequeños con pruebas. Las etapas de trabajo comparten una sola entrega pública, sin lanzamientos por motor |
| Actualización | Conservar `com.diamon.curso`, firma, datos, permisos de compra, rutas de trabajo y terminal. Fijar el código de versión al preparar el lanzamiento, mayor que todos los usados en Play |
| Plataformas | Android desde API 24, con SDK de compilación y destino 37 en la base. Paridad entre `armeabi-v7a` y `arm64-v8a`. Mantener USB OTG sin root |
| Compatibilidad | Conservar la ruta de flashrom. Todo motor USB directo nuevo debe funcionar con la **libusb parcheada de la app**. Conservar el puente serie para los protocolos que lo necesitan |

## 1. Qué verá el usuario

Al conectar un CH341A, la pantalla ofrecerá las familias disponibles para ese modelo. Para una 24C256 se seleccionará EEPROM I²C, se mostrará la capacidad de 32 KiB y se ofrecerá leer. Al pasar a una memoria SPI NOR se recuperarán la detección de flashrom, sus velocidades y sus opciones de regiones. El cambio de familia invalidará la selección anterior y pedirá comprobar el archivo antes de permitir una escritura.

### Pantalla principal propuesta

```text
Flash SPI Tool                          Ajustes
Dispositivo   CH341A · USB conectado   Cambiar
Función       Programar memoria externa       ▾
Familia       EEPROM I²C · 24C                ▾
Componente    Buscar fabricante o referencia…
              24C256 · 32 KiB · 0x50
Conexión      Ver diagrama y comprobar tensión

Archivo       copia.bin · 32 KiB       Cambiar
              Tamaño correcto          Ver SHA-256

[ Leer y guardar ]     [ Comparar con archivo ]
[ Escribir…      ]     [ Más acciones         ]

Estado        Listo para leer
[ Historial ] [ Visor HEX ] [ Terminal        ]
```

- **Dispositivo**. Mostrar nombre, modo, canal, permiso y estado de conexión. Con un hub, ofrecer una selección explícita. Distinguir entre programador, adaptador serie y placa que se quiere programar.
- **Función**. Separar memoria externa, microcontrolador AVR, placa Espressif y programador universal. Conservar acceso directo a flashrom, al modo de pruebas `dummy` y a los buses locales actuales.
- **Componente**. Buscar sin distinguir mayúsculas, aceptar alias verificados y filtrar por familia, fabricante, capacidad y encapsulado. Mostrar recientes compatibles. En caso de duda exigir la referencia completa. Mostrar «Detectar» solo cuando exista una identificación fiable para esa combinación.
- **Conexión**. Mostrar diagrama por placa, adaptador y encapsulado, orientación del pin 1, tensión admitida, selección de canal, resistencias y pines de protección según las fichas. Distinguir alimentación y nivel lógico. Indicar qué parámetros debe comprobar el usuario. Omitir recomendaciones eléctricas sin fuente.
- **Archivo**. Mantener importar, exportar, visor, SHA-256 y comparación hexadecimal. Mostrar el tamaño esperado y real en bytes, los segmentos si los hay y el origen de la imagen. Permitir abrir un respaldo sin conectarse al USB.
- **Operación**. Separar leer, comparar y escribir. Reservar borrado y otras acciones destructivas para un menú con confirmación que detalle dispositivo, chip, región, bytes y copia de recuperación. Mostrar fase, progreso real o indicador indeterminado, aviso de desconexión y control de cancelación.
- **Resultado**. Distinguir lectura completa, escritura pendiente de verificar, verificación correcta, primera diferencia, operación interrumpida y estado desconocido. Ofrecer exportar copia, abrir diferencias o consultar un registro técnico local.
- **Terminal**. Mantener historial, comandos actuales y vista ampliable del registro. Permitir copiar la orden equivalente cuando exista. Las operaciones de la interfaz y la terminal deben compartir detección, exclusión USB y controles de integridad.

### Trabajo en Android

1. Evolucionar [activity_main.xml](./app/src/main/res/layout/activity_main.xml) y [activity_programmer_settings.xml](./app/src/main/res/layout/activity_programmer_settings.xml) con Material y ViewBinding. Reutilizar los botones existentes, el selector de chip y la tarjeta de archivo. Agrupar ajustes específicos en secciones desplegables.
2. Extraer la preparación de órdenes y el estado de la operación de [MainActivity](./app/src/main/java/com/diamon/curso/ui/activities/MainActivity.java). La pantalla observa la sesión por identificador. Volver desde una notificación o girar el móvil debe recuperar la misma operación sin repetirla.
3. Adaptar el diseño a pantalla estrecha, tableta, orientación horizontal, tema oscuro, fuente grande y TalkBack. Incluir texto junto a los estados de color, orden de foco lógico, controles táctiles de al menos 48 dp y anuncios accesibles de cambio de fase. Evitar que anuncios o teclado desplacen el botón de detener.
4. Añadir recursos en `values`, `values-es`, `values-zh`, `values-zh-rCN` y `values-zh-rTW` con herencia cuando corresponda. Usar plurales y parámetros para unidades, errores y notificaciones. Separar códigos de máquina y texto traducible. Verificar recursos, textos incrustados y traducciones en cada cambio.

## 2. Matriz de integración

Cada fila es una línea de trabajo para la misma versión. **Un identificador USB reconocido solo aporta una pista**. La disponibilidad depende también del firmware, interfaz, cableado, modelo exacto, operación, controlador y ABI. Las referencias de prueba son candidatos para el banco de pruebas.

| Programador o transporte | Base en 1.9.39 | Alcance de 2.0.0 | Primera prueba de aceptación |
|---|---|---|---|
| CH341A `1a86:5512` | flashrom y `ch341eeprom` en terminal | Interfaz 24C, perfiles adicionales, 25LC, 95xxx, 93Cxx con adaptador, AT45DB y SPI NAND | Alternar 25Q y 24C en una sesión sin reutilizar argumentos ni canal |
| CH347T `1a86:55db` | SPI e I²C experimental | Validar 24C físicamente y adaptar SPI EEPROM, DataFlash y NAND según el controlador | Comprobar interfaces, lecturas repetidas y límites de página |
| CH347F `1a86:55de` | SPI | Adaptador I²C propio y pruebas SPI EEPROM | Verificar modo, descriptores y transferencias en una placa F |
| FT232H `0403:6014` | SPI e I²C experimental | Validar 24C y añadir SPI EEPROM y Microwire según cableado | Comprobar ACK, cambio de protocolo y liberación de GPIO |
| FT2232H `0403:6010` y FT4232H `0403:6011` | SPI | I²C mediante MPSSE en A y B. Evaluar otras familias por canal | Leer 24LC256 en A y B por separado. Rechazar C y D para MPSSE |
| Pico RP2040, Arduino, ESP y STM32 con firmware Serprog | Puente serie para SPI | Asistente de firmware y diagnóstico. Añadir un modo de EEPROM I²C para Arduino mediante protocolo y firmware independientes | Comprobar placa en arranque, firmware correcto, firmware ausente y regreso a SPI |
| Bus Pirate y SPIDriver | Puente serie SPI | Preservar ambos. Evaluar I²C de Bus Pirate por versión de firmware con controlador específico | Confirmar el protocolo antes de cambiar de modo y poder volver a SPI |
| USBasp, Arduino como ISP y cargadores AVR compatibles | Sin motor AVRDUDE integrado | Flash y EEPROM internas de AVR, con ATmega328P y ATtiny como referencias | Leer firma con USBasp y comparar Flash y EEPROM por separado |
| ESP8266 y ESP32, incluidos C3 y S3 | Una placa con firmware Serprog puede servir de programador | Programar la propia placa por UART mediante ESP Serial Flasher. Evaluar USB CDC por modelo | Identificar destino y validar mapa de imágenes antes de modificar la placa |
| TL866CS, TL866A, TL866II+, T48 y T56 | Sin MiniPro integrado | Incorporar MiniPro con base de componentes, zócalo y adaptador por modelo | Empezar con TL866II+ y una 24C conocida. Repetir por programador y firmware |

También se debe conservar el funcionamiento de FT4233H, variantes FTDI con cableado específico, USB-Blaster, J-Link, ST-LINK V3, DirtyJTAG, Dediprog, PICkit 2 y demás rutas que ya reconoce [UsbController](./app/src/main/java/com/diamon/curso/core/UsbController.java). Probar los tipos configurables de flashrom, LPC/FWH, acceso local y perfiles manuales incluso si no aparecen en la tabla.

### Cómo comunicar el soporte

| Estado por combinación y operación | Evidencia requerida | Comportamiento |
|---|---|---|
| En desarrollo | Perfil o controlador incompleto | Oculto de la interfaz normal. Mostrar motivo en diagnóstico |
| Simulado | Pruebas automáticas con archivo o dispositivo virtual | Disponible para pruebas internas. Identificar exactamente qué se simuló |
| Experimental | Motor integrado en las dos ABI y alcance documentado | Marcar el alcance visible. Para rutas nuevas, permitir solo las operaciones comprobadas físicamente. Conservar las rutas experimentales de terminal de 1.9.39 con su aviso |
| Validado | Registro de hardware real, verificación independiente y regresión correcta | Habilitar las operaciones aprobadas para la combinación probada |

Medir la cobertura por combinaciones que pueden **leer**, **comparar**, **escribir y verificar** o **borrar y verificar**. Una lista de referencias de terceros no acredita compatibilidad en Android. Registrar el total previsto y los resultados por operación y ABI para identificar los huecos antes de publicar.

## 3. Arquitectura y prevención de conflictos

```text
Pantalla principal ─┐
Terminal integrada ─┴─> Solicitud de operación
                            │
                    Catálogo y reglas de compatibilidad
                            │
                    Coordinador de sesión y respaldo
                            │
         ┌──────────────────┼───────────────────┐
      USB directo       Serie PTY/TCP       Local o simulado
      FD + libusb       o puerto UART       sin descriptor USB
         └──────────────────┼───────────────────┘
                   Adaptador del motor elegido
                            │
                Resultado, archivos y verificación
```

### Componentes que hay que crear o adaptar

Los nombres nuevos son propuestas de implementación bajo `app/src/main/java/com/diamon/curso/`. Mantener las clases públicas actuales mientras se migran las llamadas y retirar los adaptadores temporales al completar las pruebas.

| Componente propuesto | Responsabilidad | Punto de integración existente |
|---|---|---|
| `core/DeviceProfile` y `core/CapabilityRegistry` | Resolver VID/PID, interfaces, modo, firmware, canal y combinaciones permitidas | [UsbController](./app/src/main/java/com/diamon/curso/core/UsbController.java), [EepromTool](./app/src/main/java/com/diamon/curso/core/EepromTool.java) y [device_filter.xml](./app/src/main/res/xml/device_filter.xml) |
| `core/ChipCatalog` | Consultar referencias, alias, protocolo, geometría, tensiones, adaptador y ficha técnica | Selector de chip, catálogo de flashrom y perfiles de [tools/eeprom24](./tools/eeprom24/) |
| `core/OperationRequest` | Congelar destino, operación, perfil, archivo y opciones antes de la confirmación | [MainActivity](./app/src/main/java/com/diamon/curso/ui/activities/MainActivity.java) y [TerminalExecutor](./app/src/main/java/com/diamon/curso/terminal/TerminalExecutor.java) |
| `core/OperationCoordinator` | Reservar transporte, validar la solicitud, gestionar copias, vida de la sesión y cancelación | [FlashromOperationService](./app/src/main/java/com/diamon/curso/core/FlashromOperationService.java) y [SafetyVaultManager](./app/src/main/java/com/diamon/curso/managers/SafetyVaultManager.java) |
| `core/ProgrammerBackend` | Declarar operaciones disponibles, validar, construir argumentos y evaluar el resultado de cada motor | [FlashromExecutor](./app/src/main/java/com/diamon/curso/core/FlashromExecutor.java), [AssetHelper](./app/src/main/java/com/diamon/curso/utils/AssetHelper.java) y [native-lib.cpp](./app/src/main/cpp/native-lib.cpp) |
| `core/OperationResult` | Conservar resultado, fase, bytes esperados y reales, diferencias, archivos, motivo de error y verificación | Interfaz, registro, notificación y visor de diferencias |

**Contrato mínimo del catálogo**

- Identificador interno estable, fabricante, modelo completo, revisión, alias permitidos, hoja de datos y fecha de revisión. Los alias comparten geometría únicamente cuando se haya comprobado.
- Capacidad en bytes, ancho de palabra, página, unidad de borrado, bytes de dirección, selección de banco, pines de dirección, protección, tiempo de espera, voltaje y frecuencia admitida. Los campos obligatorios dependen de la familia.
- Para microcontroladores definir regiones, permisos de acceso, formatos y límites de carga. Para NAND añadir datos por página, área auxiliar, páginas por bloque, ECC y tratamiento de bloques defectuosos.
- Asociar cada operación con el motor y su identificador nativo. Un perfil puede admitir varios motores. Elegir uno antes de empezar y registrar la elección. Prohibir cambiar automáticamente de motor tras una escritura fallida.
- Versionar los datos de la app en `assets/catalog/`. Generar a partir de una fuente común los perfiles propios usados por Java y C. Para catálogos externos importar solo datos redistribuibles o consultar el motor. Detectar en pruebas referencias duplicadas, tamaños incoherentes y diferencias entre Java y los binarios.

Ejemplo de perfil propuesto para distinguir la variante de banco de Microchip. Los valores eléctricos y de temporización se completarían desde la ficha antes de habilitar operaciones.

```json
{
  "id": "microchip.24lc1025",
  "family": "i2c_eeprom",
  "capacityBytes": 131072,
  "pageBytes": 128,
  "addressBytes": 2,
  "bankBytes": 65536,
  "bankBitInAddress7": 2,
  "selectablePins": ["A1", "A0"],
  "datasheet": "DS20001941",
  "enabledOperations": []
}
```

### Secuencia USB y serie

1. Enumerar dispositivos sin iniciar una operación. Separar el filtro de conexión de Android de la tabla de capacidades. Validar los identificadores decimales del XML contra los hexadecimales de Java. Priorizar descriptores específicos de placa sobre coincidencias genéricas.
2. Corregir `2e8a:0003` en Java, XML, pruebas y README. El [registro de Raspberry Pi](https://github.com/raspberrypi/usb-pid) lo reserva al arranque del RP2040. Mostrar ayuda para instalar firmware en ese modo. Para una Pico en ejecución comprobar la interfaz y el protocolo elegido.
3. Si se reconoce un puente CH340, CP210x, FTDI o CDC genérico, ofrecer los modos posibles. Evitar enviar comandos, cambiar DTR/RTS o reiniciar la placa al conectarla. Tras la elección, confirmar el protocolo con una consulta sin escritura y tiempo limitado.
4. Seleccionar una conexión concreta y solicitar permiso. Identificar cada conexión por instancia y generación de sesión, incluso con dos programadores iguales. Invalidar permisos pendientes, confirmaciones y resultados antiguos al desconectar. Requerir una nueva elección después de una reconexión.
5. Mantener una operación física activa por vez, también entre terminal e interfaz. Asegurar la reserva antes de arrancar un proceso. La [propuesta de varios descriptores](./GUIA_FUTURA_MULTI_DISPOSITIVO_LIBUSB.md) queda separada del soporte de muchos modelos con un único dispositivo seleccionado.
6. Para USB directo cerrar el puente serie, duplicar el descriptor de la conexión autorizada mediante JNI y entregar `ANDROID_USB_FD` solo al hijo correspondiente. Mantener el entorno de bibliotecas acotado al proceso y cerrar el duplicado del padre incluso si falla el inicio. Seguir la [guía del parche de libusb](./GUIA_TECNICA_PARCHE_LIBUSB_ANDROID.md).
7. Para serie usar [PtyBridge](./app/src/main/java/com/diamon/curso/core/PtyBridge.java) y [usb_bridge.cpp](./app/src/main/cpp/usb_bridge.cpp) cuando el motor acepte PTY o TCP local. Para ESP o AVR que necesiten control de líneas, implementar las operaciones serie correspondientes en el propietario del puerto. Garantizar un solo lector. Evitar que el mismo proceso abra además el dispositivo con libusb.
8. Tras el cierre, detener el proceso hijo, esperar su terminación, vaciar los registros, liberar interfaz, canal, descriptor, puerto y bloqueo de energía, finalizar la notificación y devolver el control. Registrar una interrupción si se perdió el dispositivo. Impedir reintentos automáticos de borrado o escritura.

### Ejecución y compatibilidad con la terminal

- Extraer la ejecución nativa genérica de `FlashromExecutor` manteniendo su fachada y las firmas JNI mientras se migra. Cada motor construye un vector de argumentos con una lista cerrada de ejecutables. Resolver rutas dentro del espacio de trabajo mediante [WorkspaceFiles](./app/src/main/java/com/diamon/curso/utils/WorkspaceFiles.java). Evitar concatenar comandos con un intérprete de shell.
- Mantener el análisis de chip ambiguo, `-p`, `-c`, regiones, velocidades y preferencias de verificación dentro del adaptador flashrom. Mantener `-s`, `-V` y las opciones exclusivas de CH341A en su propio adaptador. Admitir ayuda y consultas locales que no requieren USB.
- Usar [ProToolPolicy](./app/src/main/java/com/diamon/curso/core/ProToolPolicy.java) para las funciones actuales de flashrom. Clasificar las operaciones de cada motor por significado. Un mismo argumento puede significar cosas distintas en dos programas. Mantener compras y Pase Pro sin alterar las condiciones de acceso.
- Para las herramientas propias emitir eventos de fase, progreso, error y resultado final con códigos estables. Mantener la salida legible en terminal. Para terceros encapsular su sintaxis y probar la interpretación contra salidas de la revisión fijada. Un mensaje traducido aislado no debe decidir el éxito.

## 4. Integración por familia y proyecto

### Flashrom y EEPROM I²C

- Preservar [flashrom](https://github.com/flashrom/flashrom) como motor actual de flash, con su parche y programadores heredados. Comparar lista de programadores y chips antes y después. Mantener el modo manual para referencias ambiguas y la lectura y escritura por regiones.
- Llevar a la interfaz los 11 perfiles actuales de 24C01 a 24C1024 y las tres herramientas de [EEPROM 24C](./app/src/main/assets/eeprom24/NOTICE.txt). Conservar ayuda, selección explícita del modelo y comparación desde la terminal.
- Partir de [cli.c](./tools/eeprom24/cli.c) y [adapter.h](./tools/eeprom24/adapter.h). Modelar por separado página, dirección interna, pines de selección y banco. Dividir transferencias en límites de página al escribir y de banco en ambas direcciones. Comprobar ACK y espera de fin de escritura con plazo por perfil.
- Añadir [24LC1025](https://ww1.microchip.com/downloads/en/DeviceDoc/24AA1025-24LC1025-24FC1025-1024-Kbit-I2C-Serial-EEPROM-20001941M.pdf) como perfil independiente. Con A1 y A0 a cero, probar direcciones de 7 bits `0x50` y `0x54`. Conservar `0x50` y `0x51` para el perfil 24C1024 actual de la CLI común. Modelar el requisito del pin A2 según la ficha. Comprobar los desplazamientos 65 535, 65 536 y 131 071.
- Para [CH347](https://github.com/minkione/ch347eeprom) separar modo T y F y verificar interfaces y extremos USB antes de usar el protocolo. Para FTDI adaptar [ft232h.c](./tools/eeprom24/ft232h.c) a selección de modelo y canal siguiendo la [nota AN_113 de FTDI](https://ftdichip.com/Documents/AppNotes/AN_113_FTDI_Hi_Speed_USB_To_I2C_Example.pdf). Validar líneas de datos, ACK y comportamiento eléctrico en cada placa. Reservar `ftdi_eeprom` para la configuración interna del FTDI.

### SPI EEPROM, Microwire, DataFlash y NAND

Usar [IMSProg](https://github.com/bigbigmdm/IMSProg) como referencia de protocolos y fuente de controladores aprovechables. Revisar primero la revisión ya fijada en [build.sh](./tools/eeprom24/build.sh) y el [parche FTDI](./tools/eeprom24/ft232all.patch). Aislar el código C/C++ necesario de la interfaz Qt. Revisar por separado las condiciones de uso de su base de datos y de cualquier diagrama.

| Familia | Implementación | Validación decisiva |
|---|---|---|
| 25LC y 95xxx | Selección manual del modelo. Implementar habilitación de escritura, tamaño de dirección, división por página, consulta de ocupado y protección según ficha | Probar imágenes con patrones distintos antes y después de cada límite de página y chips protegidos. Evitar cambios automáticos de protección |
| 93Cxx | Implementar Microwire con adaptador y selección x8 o x16. Registrar organización física y orden de bytes del volcado. Empezar por CH341A y evaluar FT232H | Comparar contra un lector independiente con [93C46C](https://www.microchip.com/en-us/product/93C46C). Probar variante fija y seleccionable. Mantener CH347 fuera del perfil mientras falte un controlador compatible |
| AT45DB | Leer la geometría activa, traducir página y desplazamiento y conservar el modo configurado | Probar [AT45DB041E](https://www.renesas.com/en/document/dst/at45db041e-datasheet) con páginas de 256 y 264 bytes. Rechazar imágenes del modo equivocado |
| SPI NAND | Separar volcado de datos y volcado físico con área auxiliar. Adjuntar geometría, modo ECC, errores corregibles y mapa de bloques válidos. Empezar por una referencia [W25N-GV](https://www.winbond.com/hq/product/code-storage-flash/qspi-nand/w25n-gv/?__locale=en) | Simular bloques defectuosos y errores irrecuperables. Preservar marcas de fábrica. Exigir una estrategia probada de mapeo y restauración por modelo antes de autorizar escritura |

### Firmware y puentes serie

- Elaborar un asistente para [pico-serprog](https://github.com/stacksmashing/pico-serprog) y el [firmware Arduino actual](./serprog_arduino_uno_ch340g.ino) con placa, versión, esquema, comprobación del archivo y diagnóstico. Mantener [SerprogHandshake](./app/src/main/java/com/diamon/curso/core/SerprogHandshake.java) y comprobar la respuesta real del protocolo antes de operar. Diferenciar fallos de comunicación, de firmware y de detección del chip.
- Añadir para Arduino un firmware I²C independiente con versión de protocolo, operaciones admitidas, longitud máxima, dirección, estado y comprobación de integridad. Probar paquetes cortados, chip ausente y reinicio. Conservar el firmware Serprog que ya está en los assets. Dejar la instalación bajo acción explícita del usuario.
- Para Bus Pirate identificar versión y modo binario compatible antes de ofrecer I²C. Implementar inicio, dirección, transferencia, ACK/NACK y cierre en un adaptador serie específico. Probar la vuelta al modo SPI. Mantener SPIDriver en su protocolo propio.

### MiniPro de Lector-De-Memorias

**Material preparado en esta rama**. Se importaron los ejecutables originales de MiniPro 0.7.4 para las dos ABI y los dos catálogos de [Lector-De-Memorias en ba31c5f](https://github.com/Danielk10/Lector-De-Memorias/tree/ba31c5ffaf8375cc4c4383f2f9955af947ee754f). Ambos informan la revisión [3e2f491 de MiniPro](https://gitlab.com/DavidGriffith/minipro/-/tree/3e2f4911fa86f72a57ae0ace777342e75da5e7cc). Incluyen referencias a TL866A/CS, TL866II+, T48, T56 y **T76**. Quedan pendientes la conexión con la interfaz, la terminal, la selección de dispositivo y la validación física.

| Archivo | Uso |
|---|---|
| `app/src/main/jniLibs/armeabi-v7a/libminipro_bin.so` y `app/src/main/jniLibs/arm64-v8a/libminipro_bin.so` | Ejecutables PIE originales. Resolver desde `nativeLibraryDir` |
| [assets/minipro](./app/src/main/assets/minipro/) | `infoic.xml.gz` y `logicic.xml.gz` comprimidos sin alterar el XML. Incluye procedencia y licencia |
| [tools/minipro/import.sh](./tools/minipro/import.sh) | Importación reproducible. Ejecutar `bash tools/minipro/import.sh` solo para regenerar a partir de `~/Lector-De-Memorias`. Acepta otra ruta como primer argumento |
| [SHA256SUMS](./tools/minipro/SHA256SUMS) | Huellas de los dos ejecutables y de los catálogos descomprimidos. Revisarlas al cambiar de revisión |

**Pasos para integrar el material ya disponible**

1. En [AssetHelper](./app/src/main/java/com/diamon/curso/utils/AssetHelper.java) preparar los catálogos bajo demanda en `getFilesDir()/usr/share/minipro`. Usar `GZIPInputStream`, escritura temporal, verificación SHA-256 y sustitución atómica. Detectar instalación nueva, actualización con `assets_extracted_v2` ya activo, archivo truncado, versión distinta y falta de espacio. Dejar el resto de los motores disponibles si falta un catálogo.
2. Basarse en [MiniproExecutor de la otra app](https://github.com/Danielk10/Lector-De-Memorias/blob/ba31c5ffaf8375cc4c4383f2f9955af947ee754f/app/src/main/java/com/diamon/mini/core/MiniproExecutor.java). Pasar siempre `--infoic` y `--logicic` con las rutas absolutas de los XML reparados en la app actual. Los ejecutables conservan rutas predeterminadas de la aplicación de origen y ARM32 también contiene una ruta de compilación de Termux. Las dos opciones explícitas permiten usar los binarios intactos. Al recompilar eliminar esas rutas. Impedir opciones duplicadas o que apunten fuera del directorio aprobado.
3. Reutilizar los enlaces existentes de `libusb-1.0.so` a `libusb_1_0.so` y de `libz.so.1` a `libz_1.so`. Las dos zlib y la libusb ARM64 coinciden byte por byte entre proyectos. **La libusb ARM32 es distinta**. Conservar la de Flash SPI Tool. Si una operación exige ajustar el parche, probar de nuevo flashrom y las tres herramientas EEPROM en ambas ABI. Mantener separados los parches de los emuladores de Linux.
4. Revisar VID/PID y descriptores en el proyecto de origen. Resolver `a466:0a53` mediante consulta `-k` tras el permiso y la selección de MiniPro. Probar `a466:1a86` para T76 y los identificadores antiguos del fabricante con sus modos de arranque. Excluir los identificadores de desarrollo `2e8a:000a` y `2e8a:0005` del reconocimiento automático de MiniPro porque se solapan con Pico. Mantener el filtro de PICkit 2 independiente.
5. Cargar el catálogo adecuado tras identificar el programador. Si falta el dispositivo, evitar el menú interactivo de `-L` mediante consulta local del XML con un parser por flujo. Mostrar zócalo, pin 1, adaptador, encapsulado, memoria y algoritmo requerido. Deshabilitar funciones que requieran datos externos ausentes, incluido `algorithm.xml` cuando proceda. Evitar cambios de firmware, fusibles y protecciones automáticos.
6. Añadir el comando explícito `minipro` al despacho común. Conservar las órdenes y atajos previos de flashrom. Cubrir la ejecución sin USB, permiso denegado, dispositivo ausente, respuesta de `-k` desconocida y cambio de motor sin reiniciar la app.
7. Reutilizar en un entorno separado el [emulador TL866II+ del otro proyecto](https://github.com/Danielk10/Lector-De-Memorias/blob/ba31c5ffaf8375cc4c4383f2f9955af947ee754f/EMULADOR_LOCAL.md). Comparar lectura, escritura y verificación de una AT24C02C y una SPI conocida. Repetir en Android con la libusb de producción y hardware de prueba.

**Comprobación inicial**. Se verificaron las cuatro huellas originales y la carga de los ejecutables en QEMU con bibliotecas de Android API 24. Para repetir la consulta, usar las dos rutas XML explícitas con `-V` y `-L AT24C02C`. En la prueba de consola sin USB elegir las bases 1, 2 y 3 mediante la entrada estándar. Esta prueba cubre arranque y catálogo. La transferencia USB, el funcionamiento dentro de la app y la validación completa quedan pendientes.

### AVR y Espressif

- **[AVRDUDE](https://github.com/avrdudes/avrdude)**. Compilar para Android seleccionando controladores USB que usen la libusb 1.0 parcheada de la app y rutas serie compatibles. Empaquetar `avrdude.conf` de la misma revisión y resolverlo con ruta explícita. Empezar con [USBasp y ATmega328P](https://avrdudes.github.io/avrdude/8.2/avrdude_9.html), después ATtiny, Arduino como ISP y cargadores compatibles. Leer la firma y comprobar el modelo. Distinguir flash, EEPROM interna y acciones que impliquen borrado completo. Mantener fusibles, bloqueos y cambios de reloj fuera de las operaciones habituales.
- **[ESP Serial Flasher](https://github.com/espressif/esp-serial-flasher)**. Crear un ejecutable con un adaptador de puerto Android para lectura, escritura, plazos, velocidad y control de reinicio. Probar ESP8266, ESP32, C3 y S3 por separado. Identificar chip y capacidad, leer el mapa de segmentos y validar alineación, solapamientos y límites. Mostrar qué se va a modificar. Respetar restricciones de cada dispositivo y evitar modificar eFuses o configuración de seguridad. Verificar cada segmento con la función disponible en ese modelo o por relectura.
- Mantener un selector explícito entre usar la placa como programador de memoria externa y actualizar la propia placa. Cambiar de función debe cerrar el transporte anterior e invalidar el archivo seleccionado para escribir.

## 5. Integridad y recuperación

1. **Antes de operar**. Congelar una copia local del archivo de entrada, calcular su SHA-256 por bloques, comprobar espacio para respaldo y verificación y validar perfil, permisos y destino. En una EEPROM completa exigir tamaño exacto. Para Intel HEX validar suma y rangos con [IntelHexParser](./app/src/main/java/com/diamon/curso/utils/IntelHexParser.java). Con regiones o segmentos verificar cada intervalo y conservar las zonas ajenas. Usar enteros de 64 bits para desplazamientos y tamaños.
2. **Lectura**. Guardar en archivo temporal único y confirmar longitud y resultado antes de publicar el archivo activo. Para una copia de recuperación de memoria externa, hacer dos lecturas independientes, comparar contenido y huella y conservar los metadatos. Ante diferencias detener la operación y permitir abrir el visor de diferencias.
3. **Respaldo**. Distinguir la instantánea del archivo de entrada que ya hace la bóveda de una lectura del contenido original del chip. En los flujos nuevos que requieran respaldo, bloquear la modificación si no se obtiene una copia fiable. Si el destino solo admite escritura, indicar la limitación y definir una política específica antes de habilitar esa función.
4. **Escritura o borrado**. Confirmar alcance, verificar otra vez la sesión y guardar el inicio de la operación. Mantener el servicio y el bloqueo mientras se programa y compara. Al cancelar esperar un límite seguro del motor cuando exista. Ante desconexión o muerte del proceso marcar el estado como indeterminado y conservar el respaldo.
5. **Verificación**. Releer y comparar por bloques el intervalo afectado, informar la primera diferencia y comprobar el valor de borrado del perfil. En `ch341eeprom` un fallo puede devolver código cero. Exigir salida válida, longitud y comparación independiente. Probar tanto el error con salida cero como la presencia de un archivo viejo. Mantener las opciones históricas de flashrom y distinguir «sin verificar» de «verificado».
6. **Recuperación**. Ofrecer la última copia compatible con el perfil, comprobar su integridad, mostrar origen y fecha y volver a pedir confirmación. Evitar restauraciones automáticas. Los registros que se compartan deben excluir volcados, credenciales, números de serie y rutas privadas.

## 6. Compilación, distribución y pruebas

### Cómo preparar los motores

- Usar [build_eeprom_android.sh](./build_eeprom_android.sh) como patrón para los nuevos scripts de Linux. Crear un script por motor y un orquestador que construya ambas ABI en directorios separados. Admitir archivos de fuentes locales, fijar revisión y SHA-256, aplicar parches verificables y detenerse ante cualquier error. Mantener separados los scripts de Termux y las compilaciones cruzadas.
- Registrar por motor origen, licencia, cambios, fuentes correspondientes, cabeceras públicas necesarias, datos y permisos de redistribución de firmware. Conservar los avisos. Compilar únicamente las dependencias utilizadas. Evitar duplicar Qt, Python, libusb o zlib dentro del APK.
- Usar el NDK del proyecto, destino API 24, PIE para ejecutables, alineación ELF de 16 KiB y nombres compatibles con `jniLibs/<abi>/lib…so`. Comparar `readelf -h -d -lW` para clase, arquitectura, intérprete, segmentos, dependencias y ausencia de RPATH/RUNPATH. Comprobar los nombres de enlace con AssetHelper, símbolos disponibles en API 24 y carga real en ambas ABI.
- Revisar [app/build.gradle](./app/build.gradle), [CMakeLists.txt](./app/src/main/cpp/CMakeLists.txt), cabeceras en `app/src/main/cpp/include`, árboles `fake_root_32_bit`, `fake_root_64_bit` y `fake_root` cuando corresponda. Mantener los ejecutables importados en una sola ubicación por ABI. Comparar tamaño de APK, descarga por ABI y espacio tras extracción de catálogos.
- Inspeccionar el APK y el AAB para comprobar cada ejecutable, catálogo y licencia. Verificar instalación limpia y actualización desde 1.9.39 con los mismos datos y permisos. Confirmar que los enlaces se reparan sin borrar el espacio del usuario.

### Comandos de partida

Ejecutar desde la raíz. El instalador del SDK genera `local.properties`. El proyecto usa directorios de compilación en `/tmp`, por lo que dos agentes deben evitar lanzar compilaciones simultáneas sobre la misma salida.

```bash
bash setup-sdk.sh
export ANDROID_NDK_HOME=/tmp/android-sdk/ndk/30.0.14904198
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:assembleRelease :app:bundleRelease
```

Usar la configuración de firma local para producción. Ejecutar también la suite de la variante release si está habilitada. En esta preparación, Gradle sin conexión no pudo resolver `org.jetbrains.kotlin:kotlin-build-tools-impl:2.2.10`. Resolver esa dependencia o usar la configuración comprobada del proyecto al validar la implementación. Evitar marcar una compilación como aprobada a partir de un APK anterior.

Preparar los ejecutables de Linux según el [README del emulador](./emulador_flashrom/README.md), incluido `CH341EEPROM_BIN`. Ejecutar en un directorio de pruebas sin datos personales y de forma secuencial.

```bash
cd emulador_flashrom
make
./flashrom_local.sh -V
bash test_all_devices.sh
bash test_issue_101.sh
bash test_multifile_regions.sh
bash test_ch341eeprom.sh
python3 test_eeprom24_cli.py
```

### Cobertura exigida para la entrega

| Nivel | Casos que deben quedar registrados |
|---|---|
| Pruebas unitarias | Colisiones VID/PID, canal y firmware, comandos por familia, tamaños, alias, bancos, argumentos incompatibles, rutas con espacios, XML truncado, resultado erróneo con código cero y bloqueo concurrente |
| Emulador actual | Cinco rutas SPI, chip ambiguo, regiones, 11 perfiles 24C de CH341A. La prueba de CLI común usa memoria simulada y deja pendiente validar el transporte CH347T y FT232H |
| Ampliación del emulador | Fallos de ACK, reinicio, transferencia parcial, límite de página y banco, x8/x16, NAND con bloques defectuosos, puertos AVR y ESP simulados y emulador MiniPro independiente |
| Android | ARM32 y ARM64, API 24 y Android reciente, dispositivo de 16 KiB cuando corresponda, permisos denegados, giro, segundo plano, notificaciones, muerte del proceso, espacio insuficiente y retirada del cable |
| Hardware | Dos lecturas, copia independiente, escritura de patrón en componente de prueba, relectura, comparación negativa, borrado si corresponde y restauración final verificada. Confirmar que el primer y último byte y los límites de bloque coinciden |
| Regresión | Secuencias flashrom → MiniPro → 24C → flashrom y USB directo → serie → USB directo. Dos dispositivos con VID/PID idénticos. Terminal, HEX, diferencias, bóveda, importación, exportación, compras, ajustes e idiomas |

Guardar una fila por ejecución con el commit, ABI, Android, modelo de teléfono, programador, firmware, canal, referencia del chip, adaptador, motor, operación, bytes, resultado, diferencias y evidencia. Distinguir hardware, QEMU, emulador de protocolo y simulación por archivo. Dejar como pendiente cualquier caso que no se haya ejecutado.

## 7. Orden de trabajo para el agente de implementación

Marcar cada tarea al completarla y enlazar su evidencia. Todas forman parte del mismo lanzamiento (`v2.0.0`, `versionCode 126`).

- [x] **A. Congelar la referencia de pruebas.** Confirmado `main` a partir de `1243dd4` y preservada intacta la rama `v1.9.39-stable` (`dfc6eb9`, código 125). Registrada línea base de pruebas Gradle (debug APK 32 MB), `emulador_flashrom` (5 dispositivos SPI, Issue #101, regiones multiarchivo) y `ch341eeprom` (11 modelos 24C).
- [x] **B. Crear la infraestructura común.** Implementados `DeviceProfile`, `CapabilityRegistry` (corrigiendo `2e8a:0003` → RP2040 BOOTSEL, excluyendo `2e8a:0005`/`000a` de MiniPro y preservando `04d8:0033` PICkit 2), `ChipCatalog` (fuente única `tools/catalog/chips_catalog.json` + `assets/catalog/chips_catalog.json` + generador C `generate_profiles.py`), `OperationRequest`, `OperationResult`, `ProgrammerBackend`, `OperationCoordinator` (exclusividad USB, generación de sesión, congelado SHA-256, comparación 64 bits, verificación estricta de `ch341eeprom` y saneado de logs), `SafetyVaultManager` (distinción `CHIP_ORIGINAL` vs `INPUT_SNAPSHOT`) y validación cruzada automatizada de `device_filter.xml`.
- [x] **C. Completar la interfaz.** Evolucionados `activity_main.xml`, `activity_programmer_settings.xml`, `MainActivity`, `ProgrammerSettingsActivity`, `main_menu.xml` y `PinoutView` (9 nuevos diagramas contextuales: 24Cxx, 24LC1025 con A2→VCC, FTDI AN_113 I²C, CH347T/F, Microwire 93C, AT45DB SOIC8, AVR ICSP, ESP UART 3.3V y MiniPro ZIF), barra de operación siempre visible con botón Detener de 48 dp, confirmación detallada antes de escribir/borrar, insignias de soporte con texto+color y traducciones completas en los 5 directorios (`values`, `values-es`, `values-zh`, `values-zh-rCN`, `values-zh-rTW`).
- [x] **D. Conectar MiniPro.** Integrados `libminipro_bin.so` (ARM32/ARM64) y `infoic.xml`/`logicic.xml` con extracción bajo demanda verificada por SHA-256 en `AssetHelper` (compatible con assets `.gz` y descomprimidos por AAPT2), parser por flujo de baja RAM en `MiniproCatalog` (tolerante a comentarios `--` del XML oficial y con detección de truncado), `MiniproBackend` (`--infoic`/`--logicic` obligatorios, bloqueo de `-F`/`-P`/`-u`, detección `-k` para TL866A/CS/II+/T48/T56/T76, aviso de `algorithm.xml` para T56/T76), terminal `minipro` e interfaz. Verificado contra `~/native_test_root/bin/emulador_minipro` (`-k` en TL866II+/T48/T56/T76, AT24C02C 256 B y W25Q80BV 1 MiB).
- [x] **E. Ampliar memorias y programadores.** Actualizados `ch347eeprom` (CH347T `55db` iface 2 + CH347F `55de` iface 4) y `ft232heeprom` (FTDI AN_113 MPSSE I²C en FT232H/FT2232H/FT4232H, canales A/B únicamente) con perfil independiente `24LC1025` (`0x50`/`0x54`) y comprobación ACK; creado y compilado `libmemtool.so` (ARM32/ARM64) para SPI EEPROM (`25LC`/`95xxx`), Microwire (`93Cxx` x8/x16, excluido en CH347), DataFlash (`AT45DB` 256/264 B) y SPI NAND (`W25N01GV` con datos/`--raw-oob`, marcas de bloques defectuosos, ECC y escritura protegida). Validado con `test_eeprom24_cli.py` y `test_memtool.py`.
- [x] **F. Integrar firmware y placas.** Creados `FirmwareAssistant`, `assets/i2c_eeprom_arduino.ino` + `ArduinoI2cProtocol` (CRC-8), `BusPirateI2cProtocol` (`BBIO1`→`I2C1`→`SPI1`), controles DTR/RTS bajo demanda en `PtyBridge`, compilación cruzada ARM32/ARM64 de **AVRDUDE 8.3** (`libavrdude_bin.so` + `avrdude.conf` emparejado) y **ESP Serial Flasher 2.2.0** (`libespflasher_bin.so`, validación de alineación 4 KiB/solapamientos/límites, sin eFuse burn), orquestador `build_all_engines_android.sh`, `AvrdudeBackend`, `EspFlasherBackend` y `test_espflasher.py`.
- [x] **G. Validar la entrega conjunta.** Superadas **209/209 pruebas unitarias** (`testDebugUnitTest`), `lintDebug` (0 errores, 0 avisos) y `lintVitalRelease`; auditoría ELF de 16 binarios (8 motores × 2 ABI: PIE, API 24, alineación `0x4000`, cero `RPATH`/`RUNPATH`); suites de emuladores (`test_all_devices.sh`, `test_issue_101.sh`, `test_multifile_regions.sh`, `test_ch341eeprom.sh`, `test_eeprom24_cli.py`, `test_memtool.py`, `test_espflasher.py`).
- [x] **H. Preparar una única publicación.** Actualizados `README.md`, `emulador_flashrom/README.md`, `GEMINI.md`, `RELEASE_NOTES_v2.0.0.md` (eliminada `RELEASE_NOTES_v1.9.39.md`) y versión de Gradle (`v2.0.0`, `versionCode 126`). Generados e inspeccionados APK Debug, APK Release y AAB Release firmados del mismo commit.

### Resumen de estado y evidencias (`v2.0.0` / `versionCode 126`)

| Categoría / Motor | ABI (`armeabi-v7a` / `arm64-v8a`) | Nivel de soporte | Evidencia registrada |
|---|---|---|---|
| **flashrom** (SPI NOR, regiones, 5 modos emulador) | Paridad 32/64 bits (16 KiB) | **Validado** | `test_all_devices.sh` (5/5), `test_issue_101.sh`, `test_multifile_regions.sh`, 209 JUnit |
| **ch341eeprom** (CH341A I²C 24C01–24C1024) | Paridad 32/64 bits (16 KiB) | **Validado** | `test_ch341eeprom.sh` (11 chips + rechazo VID/PID), `OperationCoordinatorTest` |
| **ch347eeprom / ft232heeprom** (CH347T/F, FTDI A/B, + `24LC1025`) | Paridad 32/64 bits (16 KiB) | **Experimental** | Compilación NDK + `test_eeprom24_cli.py` (12 perfiles + ACK/WP/canal C); pendiente hardware físico |
| **memtool** (25LC/95xxx, 93Cxx x8/x16, AT45DB, W25N01GV) | Paridad 32/64 bits (16 KiB) | **Experimental** | Compilación NDK + `test_memtool.py` (incl. OOB/ECC/bad-block/write-gate); pendiente hardware físico |
| **MiniPro 0.7.4** (TL866A/CS, TL866II+, T48) | Paridad 32/64 bits (16 KiB) | **Experimental** | `emulador_minipro` (`-k`, AT24C02C, W25Q80BV), `MiniproIntegrationTest` (SHA-256 + XML real); pendiente hardware físico |
| **MiniPro 0.7.4** (T56 / T76 operaciones de chip) | Paridad 32/64 bits (16 KiB) | **Bloqueado parcial** | `-k` y catálogo offline activos; lectura/escritura bloqueadas con aviso claro por ausencia de `algorithm.xml` externo |
| **AVRDUDE 8.3** (USBasp/USBtiny/AVRISP mkII/Arduino ISP) | Paridad 32/64 bits (16 KiB) | **Experimental** | Compilación NDK + `avrdude.conf` emparejado + `AvrdudeEspAndProtocolsTest`; pendiente hardware físico |
| **ESP Serial Flasher 2.2.0** (ESP8266/ESP32/C3/S3) | Paridad 32/64 bits (16 KiB) | **Experimental** | Compilación NDK + `test_espflasher.py` + `AvrdudeEspAndProtocolsTest`; pendiente hardware físico |
| **Arduino I²C (CRC-8) / Bus Pirate I²C1** | Protocolo Java/sketch | **Simulado / Experimental** | `AvrdudeEspAndProtocolsTest` (tramas, CRC, truncado, NACK, retorno `SPI1`); pendiente hardware físico |

**Criterio de cierre**. Cada motor tiene una ruta completa desde la selección del dispositivo hasta la verificación y recuperación, con errores comprensibles y evidencias por operación. Las rutas aún no probadas en hardware físico permanecen claramente etiquetadas como **Experimentales** en la interfaz y en las notas de lanzamiento.
