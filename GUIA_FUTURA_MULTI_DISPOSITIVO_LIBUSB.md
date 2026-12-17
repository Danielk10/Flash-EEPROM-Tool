# Guía futura: soporte multi-dispositivo en el parche de libusb para Android

> **Estado:** propuesta de diseño. No implementada todavía.
>
> **Ámbito:** `build_libusb_custom.sh` (con el parche de libusb integrado) y la integración Java/Kotlin
> que inyecta descriptores USB en la app Android.
>
> **Objetivo:** que el mismo `libusb-1.0.so` parcheado pueda exponer **varios
> dispositivos USB** a la vez, sin romper el caso actual de un solo dispositivo.

---

## 1. Resumen ejecutivo

El parche actual funciona así:

1. La app Android abre un `UsbDeviceConnection`.
2. Duplica el descriptor de archivo (`dup()`), le quita `FD_CLOEXEC` y lo publica
   en `ANDROID_USB_FD`.
3. El proceso nativo hereda ese FD.
4. El parche de libusb crea un dispositivo USB falso y hace que `libusb_open()`
   envuelva ese único FD con `libusb_wrap_sys_device()`.

Ese diseño es correcto para una herramienta que usa un programador a la vez
(`flashrom`, `minipro`, `avrdude`, etc.). Para soportar varios dispositivos hay que
cambiar tres cosas:

- la variable de entorno debe aceptar una lista;
- cada dispositivo falso debe recordar **qué FD le corresponde**;
- las cachés de descriptores deben ser **por dispositivo**, no globales.

La buena noticia: no hace falta cambiar la API pública de libusb ni el código de
las herramientas que lo usan. El cambio queda contenido en el parche.

---

## 2. Situación actual y versión de libusb

Los binarios empaquetados actualmente en la app ya usan **libusb 1.0.30**:

| Archivo | Arquitectura | Versión detectada |
|---|---|---|
| `app/src/main/jniLibs/arm64-v8a/libusb_1_0.so` | ARM64 | 1.0.30 (`nano = 12037`) |
| `app/src/main/jniLibs/armeabi-v7a/libusb_1_0.so` | ARMv7 | 1.0.30 (`nano = 12037`) |
| `fake_root_32_bit/.../lib/libusb-1.0.so` | ARMv7 | 1.0.30 (`nano = 12037`) |

La comprobación se hizo leyendo `libusb_version_internal`, la estructura que
devuelve `libusb_get_version()`:

```text
major = 1
minor = 0
micro = 30
nano  = 12037  (0x2F05)
```

`12037` es el valor de `LIBUSB_NANO` en la etiqueta `v1.0.30` de libusb. La app
reporta 1.0.30, pero el binario se compiló desde **master**, no desde la etiqueta:
el script antiguo hacía `git clone` sin fijar versión. En master (agosto de 2026)
renombraron `DEVICE_CTX` a `usbi_device_ctx`, y por eso el parche compilaba.

El parche integrado en `build_libusb_custom.sh` ya usa `DEVICE_CTX(dev)`, que existe tanto en
`v1.0.30` como en master (allí queda como alias de `usbi_device_ctx`). Con ese
cambio el parche compila contra la etiqueta y contra master. Además, los scripts
ahora fijan el commit de master que usa la app
(`2958bdbadeb37a5476b104d3feab9fb48db7840e`), que sigue reportando `1.0.30` con
`nano = 12037` pero incluye los commits posteriores a la etiqueta.

Por tanto, la corrección de compatibilidad ya está aplicada; el soporte
multi-dispositivo sigue siendo el trabajo futuro de esta guía.

---

## 3. Contrato de entorno propuesto

### 3.1. Caso de un solo dispositivo

Se mantiene exactamente igual:

```bash
export ANDROID_USB_FD=42
```

### 3.2. Caso de varios dispositivos

La misma variable acepta una lista separada por comas:

```bash
export ANDROID_USB_FD=42,43,47
```

### 3.3. Reglas de validación

- Solo números enteros no negativos.
- Sin espacios internos; se pueden tolerar espacios alrededor de cada elemento.
- Sin FDs duplicados.
- Máximo configurable, por ejemplo `ANDROID_USB_MAX_FDS = 16` o `32`.
- Si la variable no existe o está vacía, el parche se comporta como si no hubiera
  dispositivos, igual que ahora.
- Si la lista es inválida, registrar el error y devolver una lista vacía. No abortar
  el proceso por una variable de entorno mal formada.

Un parser robusto evita el `atoi()` actual, que solo leería el primer número:

```c
#define MAX_ANDROID_FDS 16

static int g_fds[MAX_ANDROID_FDS];
static int g_fd_count = -1;

static int android_parse_fds(void)
{
    const char *env = getenv("ANDROID_USB_FD");
    int n = 0;

    if (!env || !*env) {
        g_fd_count = 0;
        return 0;
    }

    while (*env && n < MAX_ANDROID_FDS) {
        char *end = NULL;
        long fd = strtol(env, &end, 10);

        if (end == env || fd < 0 || fd > INT_MAX)
            return -1;

        for (int i = 0; i < n; i++) {
            if (g_fds[i] == (int)fd)
                return -1;
        }

        g_fds[n++] = (int)fd;

        if (*end == ',')
            env = end + 1;
        else if (*end == '\0')
            break;
        else
            return -1;
    }

    g_fd_count = n;
    return n;
}
```

---

## 4. Diseño interno del parche

### 4.1. Identificador de cada dispositivo falso

`usbi_alloc_device(ctx, session_id)` recibe un identificador de sesión. Hoy se usa
`0` para el único dispositivo. Para varios dispositivos se puede usar:

```c
dev = usbi_alloc_device(usbi_get_context(ctx), i + 1);
```

Así:

- `session_data == 0` identifica dispositivos reales creados internamente por
  `libusb_wrap_sys_device()`;
- `session_data >= 1` identifica dispositivos falsos del parche;
- el FD correspondiente es `g_fds[dev->session_data - 1]`.

Esto es más seguro que usar la posición dentro de la lista, porque permite omitir
un dispositivo defectuoso sin desalinear el resto.

### 4.2. `libusb_get_device_list()`

Debe crear `N` dispositivos falsos, no uno:

```c
ssize_t API_EXPORTED libusb_get_device_list(libusb_context *ctx,
    libusb_device ***list)
{
    int n = android_parse_fds();

    if (n <= 0) {
        *list = calloc(1, sizeof(void *));
        return 0;
    }

    libusb_device **ret = calloc((size_t)n + 1, sizeof(*ret));
    if (!ret)
        return LIBUSB_ERROR_NO_MEM;

    for (int i = 0; i < n; i++) {
        struct libusb_device *dev =
            usbi_alloc_device(usbi_get_context(ctx), i + 1);

        if (!dev) {
            for (int j = 0; j < i; j++)
                libusb_unref_device(ret[j]);
            free(ret);
            return LIBUSB_ERROR_NO_MEM;
        }

        dev->bus_number     = 1;
        dev->device_address = (uint8_t)(i + 1);
        dev->port_number    = (uint8_t)(i + 1);

        /*
         * Leer el descriptor real del FD g_fds[i] mediante
         * USBDEVFS_CONTROL y guardarlo en dev->device_descriptor.
         * Si falla, registrar el error y dejar el descriptor a cero.
         */

        ret[i] = dev;
    }

    ret[n] = NULL;
    *list = ret;
    return n;
}
```

### 4.3. `libusb_open()`

Debe seleccionar el FD según el dispositivo recibido:

```c
int API_EXPORTED libusb_open(libusb_device *dev,
    libusb_device_handle **dev_handle)
{
    if (getenv("ANDROID_USB_FD")) {
        unsigned long slot = dev->session_data;

        if (slot < 1 || slot > (unsigned long)g_fd_count)
            return LIBUSB_ERROR_NO_DEVICE;

        int fd = g_fds[slot - 1];
        return libusb_wrap_sys_device(DEVICE_CTX(dev),
                                      (intptr_t)fd, dev_handle);
    }

    /* Camino normal de libusb */
    ...
}
```

### 4.4. Descriptores por dispositivo

El parche actual usa variables `static` de un solo elemento:

```c
static unsigned char cached_desc[18];
static int has_cached_desc = 0;

static unsigned char cached_config[1024];
static int cached_config_len = 0;
```

Eso es incompatible con varios dispositivos. Hay dos opciones:

**Opción recomendada:** obtener el descriptor de dispositivo al crear cada
dispositivo falso y guardarlo en `dev->device_descriptor`. Así
`libusb_get_device_descriptor()` solo tiene que copiarlo.

Para la configuración, usar cachés indexadas por `session_data - 1`:

```c
static unsigned char g_cfg[MAX_ANDROID_FDS][1024];
static int g_cfg_len[MAX_ANDROID_FDS];
```

**Opción alternativa:** mantener cachés, pero con arrays y un mutex. Es más código
y más propenso a errores.

### 4.5. Distinguir dispositivos falsos de dispositivos reales

Este punto es crítico. `libusb_wrap_sys_device()` crea internamente un
`libusb_device` real con `session_data == 0`. Si el parche intercepta todos los
dispositivos cuando `ANDROID_USB_FD` está definido, puede romper el dispositivo
que se acaba de abrir.

La condición correcta es:

```c
unsigned long slot = dev->session_data;

if (slot >= 1 && slot <= (unsigned long)g_fd_count) {
    /* dispositivo falso del parche */
} else {
    /* dispositivo real: dejar que libusb siga su camino normal */
}
```

### 4.6. `libusb_get_configuration()`

El parche actual devuelve siempre `1` cuando `ANDROID_USB_FD` existe. Para varios
dispositivos se puede mantener ese comportamiento, pero conviene que solo aplique
a handles de dispositivos falsos. Si no se puede distinguir fácilmente desde el
handle, una opción segura es consultar la configuración real al backend y usar el
valor simulado solo como fallback.

### 4.7. Números de bus y dirección

Los dispositivos falsos necesitan valores únicos para que las herramientas puedan
distinguirlos:

```c
dev->bus_number     = 1;
dev->device_address = (uint8_t)(slot);       /* 1..N */
dev->port_number    = (uint8_t)(slot);
```

No tienen que coincidir con el bus físico real. Son valores sintéticos, pero
estables durante la vida del proceso.

### 4.8. Velocidad y otros campos

`usbi_alloc_device()` deja `speed = LIBUSB_SPEED_UNKNOWN`. Algunas herramientas
muestran ese dato o lo usan para calcular tiempos. Se puede derivar del
`bcdUSB` del descriptor:

- `0x0200` o superior: `LIBUSB_SPEED_HIGH` (aproximado).
- `0x0110`: `LIBUSB_SPEED_FULL`.
- Si no se puede determinar: dejar `LIBUSB_SPEED_UNKNOWN`.

No es imprescindible para que `libusb_open()` funcione, pero mejora la
compatibilidad con utilidades que muestran información del dispositivo.

---

## 5. Integración en la app Android

### 5.1. Apertura de varios dispositivos

Para cada `UsbDevice` que se quiera exponer:

```java
UsbDeviceConnection connection = usbManager.openDevice(device);
int originalFd = connection.getFileDescriptor();
int dupFd = dup(originalFd);
fcntl(dupFd, F_SETFD, fcntl(dupFd, F_GETFD) & ~FD_CLOEXEC);
```

Después se construye la lista:

```java
String env = "42,43,47";
```

### 5.2. Herencia de FDs

El proceso nativo debe lanzarse con `fork()` + `execv()` para que los FDs
duplicados sobrevivan. Si se usa `ProcessBuilder`, Android puede cerrar los
descriptores en Android 10+.

### 5.3. Qué dispositivos pasar

No conviene pasar todos los dispositivos del hub. Si el hub tiene teclado, ratón
y programador, libusb los expondría todos y herramientas como `flashrom` o
`minipro` podrían intentar abrir el primero que encuentren.

La app debe:

- pasar solo los FDs de programadores compatibles;
- o añadir un filtro por VID/PID;
- o dejar que el usuario seleccione qué dispositivos exponer.

### 5.4. Dos programadores idénticos

Si hay dos CH341A con el mismo VID/PID, el orden de la lista es el único criterio
inmediato. Para distinguirlos de forma estable se puede:

- leer el número de serie por control transfer y guardarlo en una tabla;
- usar `UsbDevice.getDeviceName()` para mapear la ruta física;
- añadir metadatos al entorno, por ejemplo:

```bash
ANDROID_USB_FD=42,43
ANDROID_USB_META=1a86:5512:SN123,1a86:5512:SN456
```

Esto último es opcional. Para la mayoría de herramientas basta con el orden y una
interfaz de selección.

---

## 6. Compatibilidad con herramientas existentes

El parche no cambia la API pública de libusb, así que las herramientas no necesitan
recompilarse. Solo cambia la implementación interna de:

- `libusb_get_device_list()`
- `libusb_open()`
- `libusb_get_device_descriptor()`
- `libusb_get_config_descriptor()`
- `libusb_get_configuration()`

Herramientas que podrían beneficiarse:

| Herramienta | Uso |
|---|---|
| `flashrom` | Varios programadores o selección explícita. |
| `minipro` | Varios TL866 conectados por hub. |
| `avrdude` | Varios programadores AVR. |
| `rtl-sdr` / `rtl_tcp` | Varios dongles RTL-SDR. |
| Cualquier herramienta basada en libusb | Enumeración y apertura estándar. |

Limitación importante: aunque libusb exponga varios dispositivos, la herramienta
puede seguir abriendo solo el primero. Eso depende de su lógica, no del parche.

---

## 7. Plan de pruebas

### 7.1. Pruebas unitarias del parser

- `ANDROID_USB_FD` vacío → 0 dispositivos.
- `ANDROID_USB_FD=42` → 1 dispositivo, FD 42.
- `ANDROID_USB_FD=42,43` → 2 dispositivos, FDs 42 y 43.
- `ANDROID_USB_FD=42,42` → error.
- `ANDROID_USB_FD=42,` → error.
- `ANDROID_USB_FD=abc` → error.
- Lista mayor que `MAX_ANDROID_FDS` → truncar o error controlado.

### 7.2. Pruebas con hardware real

1. Un solo programador: verificar que todo sigue igual que antes.
2. Dos programadores distintos: comprobar que aparecen dos dispositivos con
   VID/PID correctos.
3. Dos programadores idénticos: comprobar que se pueden abrir por separado.
4. Abrir el primero, cerrarlo y abrir el segundo.
5. Abrir ambos a la vez si la herramienta lo permite.
6. Desconectar uno durante la operación: verificar que el otro sigue funcionando.

### 7.3. Pruebas con las herramientas

```bash
LIBUSB_DEBUG=4 flashrom -p ch341a_spi
LIBUSB_DEBUG=4 minipro -l
```

Comprobar:

- número de dispositivos listados;
- descriptor de cada uno;
- apertura y cierre;
- lectura/escritura;
- que no se cierra un FD que pertenece a la app.

### 7.4. Pruebas de regresión

- Sin `ANDROID_USB_FD`: el parche no debe ocultar dispositivos reales.
- Con un solo FD: comportamiento idéntico al actual.
- Con `libusb_wrap_sys_device()`: el dispositivo real interno no debe ser
  interceptado por error.

---

## 8. Riesgos y limitaciones

| Riesgo | Mitigación |
|---|---|
| Herramientas que solo abren el primer dispositivo | Documentar; no se puede arreglar desde libusb. |
| Dos dispositivos con el mismo VID/PID | Orden estable, número de serie o selección en la app. |
| FDs duplicados o inválidos | Validación estricta del entorno. |
| Procesos que cierran FDs | `fork()` + `execv()` y limpiar `FD_CLOEXEC`. |
| Límite de FDs del proceso | Máximo configurable y cierre ordenado en la app. |
| Condiciones de carrera | Mutex para el parser y las cachés. |
| Hotplug | No soportado en esta fase; la lista se lee al arrancar. |
| Fuga de FDs | El parche nunca debe cerrar FDs; la propiedad es de la app. |
| Interceptar dispositivos reales | Distinguir por `session_data == 0`. |

---

## 9. Plan de implementación sugerido

### Fase 1: compatibilidad con libusb 1.0.30

- Sustituir `usbi_device_ctx(dev)` por `DEVICE_CTX(dev)` en `descriptor.c`.
- Compilar contra `v1.0.30` y verificar que no hay más errores.
- Confirmar que el caso de un solo FD sigue funcionando.

### Fase 2: parser y lista de FDs

- Añadir `android_parse_fds()`.
- Cambiar `libusb_get_device_list()` para crear `N` dispositivos.
- Asignar `session_data = i + 1`.
- Asignar bus/address sintéticos.

### Fase 3: apertura y descriptores

- Cambiar `libusb_open()` para usar `g_fds[slot - 1]`.
- Obtener el descriptor de cada dispositivo al enumerar.
- Convertir las cachés de configuración en arrays por dispositivo.
- Distinguir dispositivos falsos de reales.

### Fase 4: integración Android

- Abrir varios `UsbDeviceConnection`.
- Duplicar y heredar cada FD.
- Construir la lista separada por comas.
- Añadir selección/filtro de programadores.

### Fase 5: pruebas y documentación

- Probar con uno y con dos dispositivos.
- Probar `flashrom`, `minipro` y `avrdude`.
- Documentar el contrato de `ANDROID_USB_FD`.
- Actualizar `GUIA_TECNICA_PARCHE_LIBUSB_ANDROID.md`.

---

## 10. Criterios de aceptación

- [ ] `ANDROID_USB_FD=42` sigue funcionando exactamente igual que antes.
- [ ] `ANDROID_USB_FD=42,43` expone dos dispositivos.
- [ ] Cada dispositivo devuelve su descriptor correcto.
- [ ] `libusb_open()` abre el FD correspondiente, no siempre el primero.
- [ ] No se interceptan dispositivos reales de `libusb_wrap_sys_device()`.
- [ ] No se cierra ningún FD propiedad de la app.
- [ ] El parche compila contra libusb `v1.0.30`.
- [ ] Las pruebas de regresión de un solo dispositivo pasan.
- [ ] La documentación describe el formato y los límites.

---

## 11. Referencias

- libusb API: `libusb_get_device_list`, `libusb_open`,
  `libusb_wrap_sys_device`, `libusb_get_device_descriptor`.
- Linux USBFS: `USBDEVFS_CONTROL`, `usbdevfs_ctrltransfer`.
- Android: `UsbManager`, `UsbDeviceConnection.getFileDescriptor()`,
  `dup()`, `fcntl(F_SETFD)`.
- Documentación existente:
  - `GUIA_TECNICA_PARCHE_LIBUSB_ANDROID.md`
  - `REPORTE_PARCHE_LIBUSB_ANDROID.md`
  - `NOMBRES_BINARIOS_VS_ANTIGUOS.md`

---

## 12. Nota final

Esta guía es una propuesta. **No se ha modificado ningún script ni el parche
actual como parte de este documento.** La implementación debe hacerse en una rama
separada y validarse primero con un solo dispositivo antes de habilitar la lista
múltiple.
