#!/usr/bin/env python3
"""Prueba la CLI común de CH347T y FT232H sin enviar comandos al USB."""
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

const char *programmer = "memory";
static FILE *memory;
int adapter_open(void) {
    memory = fopen("memory.bin", "r+b");
    return memory == NULL;
}
void adapter_close(void) { fclose(memory); }
int usleep(unsigned delay) { (void)delay; return 0; }
int transfer(bool write, uint8_t *data, unsigned pos, unsigned n, unsigned capacity) {
    unsigned page = capacity <= 256 ? 8 : capacity <= 2048 ? 16 : 32;
    if (!n || n > page - pos % page || pos + n > capacity) return -1;
    if (fseek(memory, pos, SEEK_SET)) return -1;
    if (write && getenv("TEST_WRITE_PROTECT")) return 0;
    if (write) return fwrite(data, 1, n, memory) != n;
    if (getenv("TEST_READ_ERROR") && pos + n == capacity) return -1;
    return fread(data, 1, n, memory) != n;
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

        def run(*args, status=0, **env):
            cmd = [exe, '-s', profile, *args]
            result = subprocess.run(cmd, cwd=root, capture_output=True, text=True, timeout=10,
                                    env={**os.environ, 'EEPROM_LANG': 'es', **env})
            assert result.returncode == status, (cmd, result.stdout, result.stderr)
            return result.stderr

        for i in range(11):
            profile, size = f'24c{1 << i:02}', 128 << i
            data = random.Random(size).randbytes(size)
            memory.write_bytes(bytes(size))
            for length in [size - 1, size + 1]:
                image.write_bytes(bytes([1]) * length)
                run('-w', image, status=1)
                assert memory.read_bytes() == bytes(size)
            image.write_bytes(data)
            run('-w', image, status=1, TEST_WRITE_PROTECT='1')
            run('-w', image)
            assert memory.read_bytes() == data
            run('-V', image)
            run('-r', backup, status=1, TEST_READ_ERROR='1')
            assert not backup.exists()
            run('-r', backup)
            assert backup.read_bytes() == data
            for offset in ([65535, 65536, size - 1] if i == 10 else [size - 1]):
                bad = bytearray(data)
                bad[offset] ^= 1
                image.write_bytes(bad)
                assert str(offset) in run('-V', image, status=1)
            run('-e')
            assert memory.read_bytes() == b'\xff' * size
            run('-r', backup, status=1)
            assert backup.read_bytes() == data
            backup.unlink()
            print(profile, 'OK')


if __name__ == '__main__':
    test_cli()
