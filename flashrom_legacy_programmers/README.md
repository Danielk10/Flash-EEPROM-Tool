# Programadores PCI restaurados de flashrom v1.8.0

Estos cuatro fuentes fueron eliminados de flashrom master después de la
etiqueta `v1.8.0`:

- `satasii.c`
- `drkaiser.c`
- `gfxnvidia.c`
- `it8212.c`

Se conservan aquí para restaurarlos en `v2.0.0-devel` mediante
`patch_flashrom_legacy.py`. Solo se adaptaron a la API actual de master:

- `#include "hwaccess_physmap.h"` → `#include "hwaccess_mmio.h"`
- se añadió `#include "platform/physmap.h"` para `rphysmap()`

El código original es de flashrom y mantiene sus cabeceras SPDX
(`GPL-2.0-or-later`, salvo `it8212.c`, que es `GPL-2.0-only`).
