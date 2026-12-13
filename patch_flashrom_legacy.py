#!/usr/bin/env python3
"""
Restaura en flashrom master los programadores PCI que upstream eliminó después
de la etiqueta v1.8.0:

  - satasii    (Silicon Image SATA/IDE)
  - drkaiser   (Dr. Kaiser PC-Waechter)
  - gfxnvidia  (NVIDIA graphics cards)
  - it8212     (ITE IT8212F ATA/RAID)

Los fuentes vienen de v1.8.0 y solo se adaptaron a master:
  - hwaccess_physmap.h -> hwaccess_mmio.h
  - se añadió platform/physmap.h para rphysmap()

El script también registra los cuatro en meson.build, programmer_table.c y
include/programmer.h. Es idempotente: si ya están integrados, no duplica nada.

Uso:
    python3 patch_flashrom_legacy.py [ruta_del_arbol_de_flashrom]
"""

from pathlib import Path
import shutil
import sys

PROGRAMMERS = ("satasii", "drkaiser", "gfxnvidia", "it8212")

MESON_ENTRIES = {
    "drkaiser": """  'drkaiser' : {
    'systems' : systems_hwaccess,
    'deps'    : [ libpci ],
    'groups'  : [ group_pci, group_internal ],
    'srcs'    : files('programmers/drkaiser.c', 'pcidev.c'),
    'flags'   : [ '-DCONFIG_DRKAISER=1' ],
  },
""",
    "gfxnvidia": """  'gfxnvidia' : {
    'systems' : systems_hwaccess,
    'deps'    : [ libpci ],
    'groups'  : [ group_pci, group_internal ],
    'srcs'    : files('programmers/gfxnvidia.c', 'pcidev.c', 'programmers/par_mmio.c'),
    'flags'   : [ '-DCONFIG_GFXNVIDIA=1' ],
  },
""",
    "it8212": """  'it8212' : {
    'systems' : systems_hwaccess,
    'deps'    : [ libpci ],
    'groups'  : [ group_pci, group_internal ],
    'srcs'    : files('programmers/it8212.c', 'pcidev.c', 'programmers/par_mmio.c'),
    'flags'   : [ '-DCONFIG_IT8212=1' ],
  },
""",
    "satasii": """  'satasii' : {
    'systems' : systems_hwaccess,
    'deps'    : [ libpci ],
    'groups'  : [ group_pci, group_internal ],
    'srcs'    : files('programmers/satasii.c', 'pcidev.c'),
    'flags'   : [ '-DCONFIG_SATASII=1' ],
  },
""",
}

MESON_ANCHORS = {
    "drkaiser": "  'dirtyjtag_spi' : {",
    "gfxnvidia": "  'internal' : {",
    "it8212": "  'jlink_spi' : {",
    "satasii": "  'serprog' : {",
}

DECL_ANCHORS = {
    "drkaiser": "extern const struct programmer_entry programmer_digilent_spi;\n",
    "gfxnvidia": "extern const struct programmer_entry programmer_ft2232_spi;\n",
    "it8212": "extern const struct programmer_entry programmer_internal;\n",
    "satasii": "extern const struct programmer_entry programmer_realtek_mst_i2c_spi;\n",
}

TABLE_ANCHORS = {
    "gfxnvidia": "#if CONFIG_RAIDEN_DEBUG_SPI == 1\n",
    "drkaiser": "#if CONFIG_ASM106X == 1\n",
    "satasii": "#if CONFIG_ASM106X == 1\n",
    "it8212": "#if CONFIG_FT2232_SPI == 1\n",
}


def fail(message: str) -> None:
    print(f"Error: {message}", file=sys.stderr)
    raise SystemExit(1)


def patch_meson(root: Path) -> None:
    path = root / "meson.build"
    if not path.is_file():
        fail(f"no se encontró {path}")

    content = path.read_text(encoding="utf-8")
    for name in PROGRAMMERS:
        marker = f"  '{name}' : {{"
        if marker in content:
            continue

        anchor = MESON_ANCHORS[name]
        if anchor not in content:
            fail(f"no se encontró el ancla {anchor!r} en meson.build")

        content = content.replace(anchor, MESON_ENTRIES[name] + anchor, 1)

    path.write_text(content, encoding="utf-8")


def patch_programmer_header(root: Path) -> None:
    path = root / "include" / "programmer.h"
    if not path.is_file():
        fail(f"no se encontró {path}")

    content = path.read_text(encoding="utf-8")
    for name in PROGRAMMERS:
        declaration = f"extern const struct programmer_entry programmer_{name};\n"
        if declaration in content:
            continue

        anchor = DECL_ANCHORS[name]
        if anchor not in content:
            fail(f"no se encontró el ancla {anchor!r} en include/programmer.h")

        content = content.replace(anchor, anchor + declaration, 1)

    path.write_text(content, encoding="utf-8")


def patch_programmer_table(root: Path) -> None:
    path = root / "programmer_table.c"
    if not path.is_file():
        fail(f"no se encontró {path}")

    content = path.read_text(encoding="utf-8")
    for name in PROGRAMMERS:
        if f"&programmer_{name}," in content:
            continue

        anchor = TABLE_ANCHORS[name]
        if anchor not in content:
            fail(f"no se encontró el ancla {anchor!r} en programmer_table.c")

        block = (
            f"#if CONFIG_{name.upper()} == 1\n"
            f"    &programmer_{name},\n"
            "#endif\n\n"
        )
        content = content.replace(anchor, block + anchor, 1)

    path.write_text(content, encoding="utf-8")


def copy_sources(root: Path) -> None:
    source_dir = Path(__file__).resolve().parent / "flashrom_legacy_programmers"
    target_dir = root / "programmers"

    if not target_dir.is_dir():
        fail(f"no se encontró el directorio {target_dir}")

    for name in PROGRAMMERS:
        source = source_dir / f"{name}.c"
        if not source.is_file():
            fail(f"no se encontró el fuente {source}")

        shutil.copy2(source, target_dir / f"{name}.c")


def main() -> None:
    root = Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()

    copy_sources(root)
    patch_meson(root)
    patch_programmer_header(root)
    patch_programmer_table(root)

    print("[LEGACY] Restaurados satasii, drkaiser, gfxnvidia e it8212 para master.")


if __name__ == "__main__":
    main()
