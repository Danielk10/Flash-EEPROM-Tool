#!/usr/bin/env python3
"""Genera cabeceras C sincronizadas a partir de tools/catalog/chips_catalog.json
y valida coherencia de tamaños, páginas, bancos y ausencia de duplicados."""

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CATALOG_PATH = ROOT / "tools" / "catalog" / "chips_catalog.json"
EEPROM24_HEADER = ROOT / "tools" / "eeprom24" / "generated_profiles.h"
MEMTOOL_HEADER = ROOT / "tools" / "memtool" / "generated_memtool_profiles.h"


def validate_catalog(data: dict) -> list:
    chips = data.get("chips", [])
    seen_ids = set()
    seen_aliases = {}
    errors = []

    for c in chips:
        cid = c.get("id", "")
        if not cid:
            errors.append("Chip sin id")
            continue
        if cid in seen_ids:
            errors.append(f"ID duplicado: {cid}")
        seen_ids.add(cid)

        cap = int(c.get("capacityBytes", 0))
        page = int(c.get("pageBytes", 0))
        bank = int(c.get("bankBytes", 0))
        addr = int(c.get("addressBytes", 0))
        if cap <= 0 or page <= 0 or bank <= 0 or addr <= 0:
            errors.append(f"Geometría inválida en {cid}: cap={cap} page={page} bank={bank} addr={addr}")
        if page > cap:
            errors.append(f"pageBytes > capacityBytes en {cid}")
        if cap % bank != 0:
            errors.append(f"capacityBytes no múltiplo de bankBytes en {cid}")

        for alias in c.get("aliases", []):
            key = (c.get("family"), alias.lower())
            if key in seen_aliases:
                errors.append(f"Alias duplicado en familia {key}: {cid} vs {seen_aliases[key]}")
            seen_aliases[key] = cid

    return errors


def generate_eeprom24_header(data: dict) -> str:
    rows = []
    for c in data["chips"]:
        if c.get("family") != "i2c_eeprom":
            continue
        engines = c.get("engines", {})
        native_id = None
        for eng in ("ch347eeprom", "ft232heeprom", "ch341eeprom"):
            if eng in engines:
                native_id = engines[eng]["nativeId"]
                break
        if not native_id:
            continue
        cap = int(c["capacityBytes"])
        page = int(c["pageBytes"])
        addr = int(c["addressBytes"])
        bank_bytes = int(c["bankBytes"])
        bank_bit = int(c.get("bankBitInAddress7", -1))
        base_addr = int(c.get("baseAddress7", 0x50))
        write_ms = int(c.get("writeCycleMs", 5))
        pin_mask = 0
        for p in c.get("selectablePins", []):
            if p == "A0":
                pin_mask |= 1
            elif p == "A1":
                pin_mask |= 2
            elif p == "A2":
                pin_mask |= 4
        rows.append(
            f'    {{ "{native_id}", {cap}u, {page}u, {addr}u, {bank_bytes}u, {bank_bit}, 0x{base_addr:02x}u, 0x{pin_mask:02x}u, {write_ms}u }},'
        )

    lines = [
        "// SPDX-License-Identifier: GPL-3.0-or-later",
        "// AUTO-GENERATED from tools/catalog/chips_catalog.json by tools/catalog/generate_profiles.py",
        "#pragma once",
        "#include <stdint.h>",
        "",
        "struct eeprom24_profile {",
        "    const char *name;",
        "    unsigned capacity_bytes;",
        "    unsigned page_bytes;",
        "    unsigned address_bytes;",
        "    unsigned bank_bytes;",
        "    int bank_bit_in_addr7;",
        "    uint8_t base_addr7;",
        "    uint8_t selectable_pin_mask;",
        "    unsigned write_cycle_ms;",
        "};",
        "",
        "static const struct eeprom24_profile EEPROM24_PROFILES[] = {",
        *rows,
        "};",
        "",
        "static const unsigned EEPROM24_PROFILE_COUNT = sizeof(EEPROM24_PROFILES) / sizeof(EEPROM24_PROFILES[0]);",
        "",
    ]
    return "\n".join(lines)


def generate_memtool_header(data: dict) -> str:
    spi_rows = []
    mw_rows = []
    df_rows = []
    nand_rows = []

    for c in data["chips"]:
        fam = c.get("family")
        eng = c.get("engines", {}).get("memtool")
        if not eng:
            continue
        nid = eng["nativeId"]
        cap = int(c["capacityBytes"])
        page = int(c["pageBytes"])
        addr = int(c["addressBytes"])
        wms = int(c.get("writeCycleMs", 5))
        if fam == "spi_eeprom":
            a8_in_op = 1 if int(c.get("bankBitInAddress7", -1)) == 3 else 0
            spi_rows.append(
                f'    {{ "{nid}", {cap}u, {page}u, {addr}u, {a8_in_op}u, {wms}u }},'
            )
        elif fam == "microwire_eeprom":
            org = int(c.get("wordWidthBits", 16))
            # Address bits for 93C46/56/66/76/86:
            words = cap // (org // 8)
            abits = 0
            v = 1
            while v < words:
                v <<= 1
                abits += 1
            # 93C56 (128x16 or 256x8) and 93C76 use 8/9 and 10/11 address bits
            mw_rows.append(
                f'    {{ "{nid}", {cap}u, {org}u, {abits}u, {wms}u }},'
            )
        elif fam == "dataflash":
            alt_cap = int(c.get("altCapacityBytes", cap))
            alt_page = int(c.get("altPageBytes", page))
            pages = cap // page
            df_rows.append(
                f'    {{ "{nid}", {pages}u, {page}u, {alt_page}u, {cap}u, {alt_cap}u, {wms}u }},'
            )
        elif fam == "spi_nand":
            nand = c.get("nand", {})
            oob = int(nand.get("oobBytes", 64))
            ppb = int(nand.get("pagesPerBlock", 64))
            blocks = int(nand.get("blocksCount", 1024))
            nand_rows.append(
                f'    {{ "{nid}", {page}u, {oob}u, {ppb}u, {blocks}u }},'
            )

    lines = [
        "// SPDX-License-Identifier: GPL-3.0-or-later",
        "// AUTO-GENERATED from tools/catalog/chips_catalog.json by tools/catalog/generate_profiles.py",
        "#pragma once",
        "#include <stdint.h>",
        "",
        "struct spi_eeprom_profile {",
        "    const char *name;",
        "    uint32_t capacity_bytes;",
        "    uint32_t page_bytes;",
        "    uint8_t address_bytes;",
        "    uint8_t a8_in_opcode;",
        "    uint16_t write_cycle_ms;",
        "};",
        "",
        "struct microwire_profile {",
        "    const char *name;",
        "    uint32_t capacity_bytes;",
        "    uint8_t org_bits;",
        "    uint8_t addr_bits;",
        "    uint16_t write_cycle_ms;",
        "};",
        "",
        "struct dataflash_profile {",
        "    const char *name;",
        "    uint32_t page_count;",
        "    uint32_t bin_page_bytes;",
        "    uint32_t df_page_bytes;",
        "    uint32_t bin_capacity_bytes;",
        "    uint32_t df_capacity_bytes;",
        "    uint16_t write_cycle_ms;",
        "};",
        "",
        "struct spi_nand_profile {",
        "    const char *name;",
        "    uint32_t page_bytes;",
        "    uint32_t oob_bytes;",
        "    uint32_t pages_per_block;",
        "    uint32_t block_count;",
        "};",
        "",
        "static const struct spi_eeprom_profile SPI_EEPROM_PROFILES[] = {",
        *spi_rows,
        "};",
        "static const unsigned SPI_EEPROM_PROFILE_COUNT = sizeof(SPI_EEPROM_PROFILES) / sizeof(SPI_EEPROM_PROFILES[0]);",
        "",
        "static const struct microwire_profile MICROWIRE_PROFILES[] = {",
        *mw_rows,
        "};",
        "static const unsigned MICROWIRE_PROFILE_COUNT = sizeof(MICROWIRE_PROFILES) / sizeof(MICROWIRE_PROFILES[0]);",
        "",
        "static const struct dataflash_profile DATAFLASH_PROFILES[] = {",
        *df_rows,
        "};",
        "static const unsigned DATAFLASH_PROFILE_COUNT = sizeof(DATAFLASH_PROFILES) / sizeof(DATAFLASH_PROFILES[0]);",
        "",
        "static const struct spi_nand_profile SPI_NAND_PROFILES[] = {",
        *nand_rows,
        "};",
        "static const unsigned SPI_NAND_PROFILE_COUNT = sizeof(SPI_NAND_PROFILES) / sizeof(SPI_NAND_PROFILES[0]);",
        "",
    ]
    return "\n".join(lines)


def main() -> int:
    data = json.loads(CATALOG_PATH.read_text(encoding="utf-8"))
    errors = validate_catalog(data)
    if errors:
        for e in errors:
            print(f"ERROR: {e}", file=sys.stderr)
        return 1

    EEPROM24_HEADER.parent.mkdir(parents=True, exist_ok=True)
    EEPROM24_HEADER.write_text(generate_eeprom24_header(data), encoding="utf-8")

    MEMTOOL_HEADER.parent.mkdir(parents=True, exist_ok=True)
    MEMTOOL_HEADER.write_text(generate_memtool_header(data), encoding="utf-8")

    print(f"Generated {EEPROM24_HEADER.relative_to(ROOT)} and {MEMTOOL_HEADER.relative_to(ROOT)} ({len(data['chips'])} chips)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
