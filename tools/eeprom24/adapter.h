// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <stdbool.h>
#include <stdint.h>

enum { MAX_BLOCK = 32 };
extern const char *programmer;
int adapter_open(void);
void adapter_close(void);
// El bloque está alineado y no cruza páginas ni bancos.
int transfer(bool write, uint8_t *data, unsigned offset, unsigned length, unsigned capacity);
