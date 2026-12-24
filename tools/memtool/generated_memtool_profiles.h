// SPDX-License-Identifier: GPL-3.0-or-later
// AUTO-GENERATED from tools/catalog/chips_catalog.json by tools/catalog/generate_profiles.py
#pragma once
#include <stdint.h>

struct spi_eeprom_profile {
    const char *name;
    uint32_t capacity_bytes;
    uint32_t page_bytes;
    uint8_t address_bytes;
    uint8_t a8_in_opcode;
    uint16_t write_cycle_ms;
};

struct microwire_profile {
    const char *name;
    uint32_t capacity_bytes;
    uint8_t org_bits;
    uint8_t addr_bits;
    uint16_t write_cycle_ms;
};

struct dataflash_profile {
    const char *name;
    uint32_t page_count;
    uint32_t bin_page_bytes;
    uint32_t df_page_bytes;
    uint32_t bin_capacity_bytes;
    uint32_t df_capacity_bytes;
    uint16_t write_cycle_ms;
};

struct spi_nand_profile {
    const char *name;
    uint32_t page_bytes;
    uint32_t oob_bytes;
    uint32_t pages_per_block;
    uint32_t block_count;
};

static const struct spi_eeprom_profile SPI_EEPROM_PROFILES[] = {
    { "25lc040a", 512u, 16u, 1u, 1u, 5u },
    { "25lc640", 8192u, 32u, 2u, 0u, 5u },
    { "25lc256", 32768u, 64u, 2u, 0u, 5u },
    { "25lc512", 65536u, 128u, 2u, 0u, 5u },
    { "25lc1024", 131072u, 256u, 3u, 0u, 6u },
};
static const unsigned SPI_EEPROM_PROFILE_COUNT = sizeof(SPI_EEPROM_PROFILES) / sizeof(SPI_EEPROM_PROFILES[0]);

static const struct microwire_profile MICROWIRE_PROFILES[] = {
    { "93c46_x16", 128u, 16u, 6u, 6u },
    { "93c46_x8", 128u, 8u, 7u, 6u },
    { "93c66_x16", 512u, 16u, 8u, 6u },
    { "93c86_x16", 2048u, 16u, 10u, 6u },
};
static const unsigned MICROWIRE_PROFILE_COUNT = sizeof(MICROWIRE_PROFILES) / sizeof(MICROWIRE_PROFILES[0]);

static const struct dataflash_profile DATAFLASH_PROFILES[] = {
    { "at45db041e", 2048u, 256u, 264u, 524288u, 540672u, 15u },
    { "at45db161e", 4096u, 512u, 528u, 2097152u, 2162688u, 20u },
};
static const unsigned DATAFLASH_PROFILE_COUNT = sizeof(DATAFLASH_PROFILES) / sizeof(DATAFLASH_PROFILES[0]);

static const struct spi_nand_profile SPI_NAND_PROFILES[] = {
    { "w25n01gv", 2048u, 64u, 64u, 1024u },
};
static const unsigned SPI_NAND_PROFILE_COUNT = sizeof(SPI_NAND_PROFILES) / sizeof(SPI_NAND_PROFILES[0]);
