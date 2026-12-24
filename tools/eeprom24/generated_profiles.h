// SPDX-License-Identifier: GPL-3.0-or-later
// AUTO-GENERATED from tools/catalog/chips_catalog.json by tools/catalog/generate_profiles.py
#pragma once
#include <stdint.h>

struct eeprom24_profile {
    const char *name;
    unsigned capacity_bytes;
    unsigned page_bytes;
    unsigned address_bytes;
    unsigned bank_bytes;
    int bank_bit_in_addr7;
    uint8_t base_addr7;
    uint8_t selectable_pin_mask;
    unsigned write_cycle_ms;
};

static const struct eeprom24_profile EEPROM24_PROFILES[] = {
    { "24c01", 128u, 8u, 1u, 128u, -1, 0x50u, 0x07u, 5u },
    { "24c02", 256u, 8u, 1u, 256u, -1, 0x50u, 0x07u, 5u },
    { "24c04", 512u, 16u, 1u, 256u, 0, 0x50u, 0x06u, 5u },
    { "24c08", 1024u, 16u, 1u, 256u, 0, 0x50u, 0x04u, 5u },
    { "24c16", 2048u, 16u, 1u, 256u, 0, 0x50u, 0x00u, 5u },
    { "24c32", 4096u, 32u, 2u, 4096u, -1, 0x50u, 0x07u, 5u },
    { "24c64", 8192u, 32u, 2u, 8192u, -1, 0x50u, 0x07u, 5u },
    { "24c128", 16384u, 64u, 2u, 16384u, -1, 0x50u, 0x07u, 5u },
    { "24c256", 32768u, 64u, 2u, 32768u, -1, 0x50u, 0x07u, 5u },
    { "24c512", 65536u, 128u, 2u, 65536u, -1, 0x50u, 0x07u, 5u },
    { "24c1024", 131072u, 256u, 2u, 65536u, 0, 0x50u, 0x06u, 5u },
    { "24lc1025", 131072u, 128u, 2u, 65536u, 2, 0x50u, 0x03u, 5u },
};

static const unsigned EEPROM24_PROFILE_COUNT = sizeof(EEPROM24_PROFILES) / sizeof(EEPROM24_PROFILES[0]);
