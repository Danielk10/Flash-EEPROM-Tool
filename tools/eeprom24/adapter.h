// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <stdbool.h>
#include <stdint.h>

enum { MAX_BLOCK = 32 };

struct eeprom24_adapter_opts {
    char channel;            // 0 (default/A), 'A', 'B' (FTDI MPSSE; C/D rejected)
    char mode;               // 0 (auto), 'T', 'F' (CH347)
    const char *ftdi_model;  // NULL (auto), "232H", "2232H", "4232H"
};

struct eeprom24_xfer {
    uint8_t addr7;           // Exact 7-bit I2C bus address (e.g. 0x50, 0x51, 0x54)
    unsigned internal_addr;  // Offset inside current bank (8-bit or 16-bit)
    unsigned addr_bytes;     // 1 or 2 internal address bytes
    unsigned length;         // <= page_bytes, <= MAX_BLOCK, never crosses page or bank
    unsigned write_cycle_ms; // Profile write cycle timeout budget in ms
    uint8_t *data;
    bool write;
};

extern const char *programmer;

int adapter_open(const struct eeprom24_adapter_opts *opts);
void adapter_close(void);
int transfer_ex(const struct eeprom24_xfer *xfer);
// Waits for EEPROM write completion (ACK poll or timed delay). Returns 0 on ready, != 0 on timeout/NACK.
int adapter_wait_ready(uint8_t addr7, unsigned timeout_ms);
