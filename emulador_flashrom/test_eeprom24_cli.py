#!/usr/bin/env python3
"""Prueba la CLI común de CH347T/F y FTDI MPSSE sin enviar comandos al USB.

Valida:
- Los 11 perfiles 24C01..24C1024 (bancos en 0x50/0x51 para 24C1024)
- El perfil independiente Microchip 24LC1025 (direcciones de 7 bits 0x50 y 0x54,
  páginas de 128 B y desplazamientos 65535, 65536 y 131071)
- Protección contra escritura, fallo de lectura, timeout de ACK y --events
- Rechazo de direcciones no seleccionables y canales MPSSE C/D
"""
import os
import random
import subprocess
import tempfile
from pathlib import Path

SOURCE = Path(__file__).resolve().parents[1] / "tools/eeprom24"
MEMORY_ADAPTER = r'''
#include "adapter.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

const char *programmer = "memory";
static FILE *memory;
static int bank_mode_1025 = 0;

int adapter_open(const struct eeprom24_adapter_opts *opts) {
    (void)opts;
    bank_mode_1025 = getenv("TEST_24LC1025") != NULL;
    memory = fopen("memory.bin", "r+b");
    return memory == NULL;
}

void adapter_close(void) {
    if (memory) fclose(memory);
    memory = NULL;
}

int adapter_wait_ready(uint8_t addr7, unsigned timeout_ms) {
    (void)addr7;
    (void)timeout_ms;
    if (getenv("TEST_ACK_TIMEOUT")) return -1;
    return 0;
}

int transfer_ex(const struct eeprom24_xfer *x) {
    if (!x || !x->data || !x->length || x->length > MAX_BLOCK) return -1;
    unsigned pos = 0;
    if (bank_mode_1025) {
        // DS20001941M: con A1=A0=0, banco 0 = 0x50, banco 1 = 0x54.
        if (x->addr_bytes != 2) return -1;
        if (x->addr7 != 0x50 && x->addr7 != 0x54) {
            fprintf(stderr, "BAD_24LC1025_ADDR=0x%02x\n", x->addr7);
            return -1;
        }
        unsigned bank = (x->addr7 == 0x54) ? 1u : 0u;
        pos = bank * 65536u + x->internal_addr;
        // Verificar que la escritura no cruza página de 128 B ni banco de 64 KiB
        if (x->write && (x->internal_addr % 128u) + x->length > 128u) return -1;
        if (x->internal_addr + x->length > 65536u) return -1;
    } else {
        unsigned bank = (unsigned)(x->addr7 & 0x07u);
        unsigned bank_bytes = (x->addr_bytes == 1) ? 256u : 65536u;
        pos = bank * bank_bytes + x->internal_addr;
        if (x->internal_addr + x->length > bank_bytes) return -1;
    }
    if (fseek(memory, (long)pos, SEEK_SET)) return -1;
    if (x->write && getenv("TEST_WRITE_PROTECT")) return 0;
    if (x->write) return fwrite(x->data, 1, x->length, memory) != x->length;
    if (getenv("TEST_READ_ERROR") && pos + x->length >= (unsigned)atoi(getenv("TEST_SIZE") ? getenv("TEST_SIZE") : "0")) return -1;
    return fread(x->data, 1, x->length, memory) != x->length;
}
'''


def test_cli():
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        adapter = root / 'memory.c'
        adapter.write_text(MEMORY_ADAPTER, encoding='utf-8')
        exe = root / 'eeprom'
        subprocess.run(['cc', '-Wall', '-Wextra', '-Werror', '-I', SOURCE, SOURCE / 'cli.c',
                        adapter, '-o', exe], check=True)
        memory, image, backup = [root / name for name in ('memory.bin', 'in.bin', 'out.bin')]

        def run(profile, *args, status=0, **env):
            cmd = [exe, '-s', profile, *args]
            result = subprocess.run(cmd, cwd=root, capture_output=True, text=True, timeout=15,
                                    env={**os.environ, 'EEPROM_LANG': 'es', **env})
            assert result.returncode == status, (cmd, result.returncode, result.stdout, result.stderr)
            return result

        # Validar rechazo de canales C y D (no tienen MPSSE) y direcciones fuera de rango
        run('24c256', '-e', '--channel', 'C', status=2)
        run('24c256', '-e', '--channel', 'D', status=2)
        run('24c16', '-e', '--addr', '0x51', status=2)  # 24c16 no tiene pines seleccionables
        run('24lc1025', '-e', '--addr', '0x54', status=2)  # bit 2 es banco, no seleccionable

        profiles = [(f'24c{1 << i:02}', 128 << i, False) for i in range(11)]
        profiles.append(('24lc1025', 131072, True))

        for profile, size, is_1025 in profiles:
            extra_env = {'TEST_SIZE': str(size)}
            if is_1025:
                extra_env['TEST_24LC1025'] = '1'
            data = random.Random(size + (1 if is_1025 else 0)).randbytes(size)
            memory.write_bytes(bytes(size))
            for length in [size - 1, size + 1]:
                image.write_bytes(bytes([1]) * length)
                run(profile, '-w', image, status=1, **extra_env)
                assert memory.read_bytes() == bytes(size)
            image.write_bytes(data)
            run(profile, '-w', image, status=1, TEST_WRITE_PROTECT='1', **extra_env)
            run(profile, '-w', image, status=1, TEST_ACK_TIMEOUT='1', **extra_env)
            res = run(profile, '-w', image, '--events', **extra_env)
            assert '@@EVT phase=done' in res.stdout
            assert memory.read_bytes() == data
            run(profile, '-V', image, **extra_env)
            run(profile, '-r', backup, status=1, TEST_READ_ERROR='1', **extra_env)
            assert not backup.exists()
            run(profile, '-r', backup, **extra_env)
            assert backup.read_bytes() == data
            offsets = [65535, 65536, size - 1] if size == 131072 else [size - 1]
            for offset in offsets:
                bad = bytearray(data)
                bad[offset] ^= 1
                image.write_bytes(bad)
                res_bad = run(profile, '-V', image, status=1, **extra_env)
                assert str(offset) in res_bad.stderr
            run(profile, '-e', **extra_env)
            assert memory.read_bytes() == b'\xff' * size
            run(profile, '-r', backup, status=1, **extra_env)
            assert backup.read_bytes() == data
            backup.unlink()
            print(profile, 'OK')


if __name__ == '__main__':
    test_cli()
