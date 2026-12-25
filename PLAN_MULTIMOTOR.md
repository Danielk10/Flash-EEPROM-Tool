# Plan de trabajo de la interfaz y los motores

Base de comparación de la interfaz: `v1.9.39-stable`. Punto de partida del código: `47dc2f3`.
Para coordinar cambios en paralelo, cada fila identifica los archivos principales. Una tarea marcada como terminada tiene una comprobación registrada al final del documento.

| Área | Trabajo previsto | Estado |
| --- | --- | --- |
| Interfaz y anuncios | Comparar los controles de la rama estable, hacer accesible la verificación, revisar el anuncio nativo y el intersticial al regresar del visor. Revisar consentimiento y acceso Pro. Archivos en `res/layout`, `ads` y `MainActivity`. | En revisión |
| Selección | Mostrar la función y el motor aplicables a cada dispositivo. Ofrecer catálogos reales, búsqueda, selección manual y autodetección cuando exista. Archivos en `core/catalog` y `ui/workbench`. | En curso |
| Ejecución | Aislar la selección, los permisos Pro, la terminal y las operaciones por motor. El programador dummy se inicia con la ROM cargada. Las pruebas rápidas usan datos emulados y el mismo ejecutable, sin cambiar el programador activo. Archivos en `core`, `terminal` y `MainActivity`. | En curso |
| Arquitecturas | Instalar el SDK. Compilar para x86 y x86_64, conservar ARM y preparar RISC-V de forma experimental. Documentar el procedimiento, las dependencias y los límites en [la guía del NDK](GUIA_ARQUITECTURAS_NDK.md). | Compilación y QEMU de las cuatro ABI terminados. RISC-V compilado e inspeccionado. |
| Validación | Pruebas unitarias, motores en simulación, ensamblado debug y release, bundle de producción e inspección de los artefactos. Separar lo validado localmente de las pruebas pendientes en hardware. | En curso |

## Comprobaciones y entrega

- La casilla de la rama estable controla la verificación posterior a la escritura en Flashrom. El botón de verificación compara la memoria con un archivo.
- Probar los cambios de dispositivo, familia y programador durante una sesión. Una orden para un motor distinto debe identificar la herramienta y comprobar la compatibilidad del dispositivo.
- Revisar el funcionamiento sin USB, con USB, con pase temporal y con compra permanente. Probar los anuncios solo con identificadores de prueba.
- Verificar los artefactos de cada ABI y dejar constancia de cualquier impedimento. Este ciclo prepara binarios locales, sin publicar una nueva versión en las tiendas.

### Arquitecturas

- Se instaló el SDK con `bash setup-sdk.sh`. Pasaron los ocho motores de `jniLibs` con Android y QEMU en ARMv7, ARM64, x86 y x86_64.
- Los ocho motores y JNI RISC-V se compilaron para API 36 y pasaron `check_elf.py`. Su ejecución requiere una raíz Android RISC-V.
