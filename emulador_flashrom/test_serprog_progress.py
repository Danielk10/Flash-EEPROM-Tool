#!/usr/bin/env python3
"""Reproduce WRITE 20% en W25Q128.V con una ROM sintética, sin USB físico."""
import argparse
import os
from pathlib import Path
import re
import select
import socket
import subprocess
import tempfile
import time
import tty
from concurrent.futures import ThreadPoolExecutor

HERE = Path(__file__).resolve().parent
SIZE = 16 * 1024 * 1024


def prepare(directory):
    # Diez sectores aislados y un bloque completo de 32 KiB. La primera
    # página se conserva. De 288 páginas distintas, 58 requieren escritura.
    rom = bytearray(bytes(range(256)) * (SIZE // 256))
    before = bytearray(rom)
    for index, sector in enumerate([*range(1, 21, 2), *range(24, 32)]):
        start = sector * 4096
        used = (3 + (index < 4)) * 256
        before[start:start + 4096] = bytes(4096)
        rom[start + used:start + 4096] = b'\xff' * (4096 - used)
    (directory / 'old.bin').write_bytes(before)
    (directory / 'rom.bin').write_bytes(rom)
    return rom


def forward(server, serial):
    # Simula el puente de la app. Solo se acepta una conexión en loopback.
    sock, _ = server.accept()
    with sock:
        sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        while True:
            ready, _, _ = select.select([serial, sock], [], [], 30)
            if not ready:
                raise TimeoutError("Puente serprog inactivo")
            if sock in ready:
                data = sock.recv(65536)
                if not data:
                    return
                while data:
                    data = data[os.write(serial, data):]
            if serial in ready:
                data = os.read(serial, 65536)
                if not data:
                    raise EOFError("El emulador cerró el PTY")
                sock.sendall(data)


def run(args, directory, serial, tcp, *operation, mismatch=False):
    def execute(programmer):
        return subprocess.run([args.flashrom, '-p', programmer, '--progress', *operation],
                              cwd=directory, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                              timeout=180, text=True)

    if tcp:
        with socket.socket() as server, ThreadPoolExecutor(max_workers=1) as pool:
            server.bind(('127.0.0.1', 0))
            server.listen(1)
            server.settimeout(10)
            bridge = pool.submit(forward, server, serial.fileno())
            result = execute('serprog:ip=127.0.0.1:%d' % server.getsockname()[1])
            bridge.result()
    else:
        result = execute('serprog:dev=./serprog_pty:115200')
    output = result.stdout
    if (result.returncode != (3 if mismatch else 0) or 'W25Q128.V' not in output
            or 'exceeds total value' in output or 'Could not flush serial port' in output):
        raise RuntimeError(re.sub(r'(?:\x08 \x08)+', '\n', output)[-3000:])
    return output


def check(args, tcp):
    with tempfile.TemporaryDirectory() as work:
        directory = Path(work)
        expected = prepare(directory)
        proc = subprocess.Popen([HERE / 'emulador_flashrom', '--serprog', '--w25q128',
                                 '--flash', 'old.bin'], cwd=directory, stdout=subprocess.DEVNULL)
        try:
            port = directory / 'serprog_pty'
            for _ in range(250):
                if port.exists() or proc.poll() is not None:
                    break
                time.sleep(.02)
            with port.open('r+b', buffering=0) as serial:
                # Mantener abierto el slave conserva la misma memoria entre comandos.
                tty.setraw(serial)
                result = run(args, directory, serial, tcp, '-w', 'rom.bin', '-n')
                for stage in ('ERASE', 'WRITE'):
                    values = [int(n) for n in re.findall(r'\[' + stage + r':\s*(\d+)%\]', result)]
                    if not values or values != sorted(values) or values[0] >= 100 or values[-1] != 100:
                        raise AssertionError((stage, values))
                if 'VERIFIED.' in result or 'Erase/write done from 0 to ffffff' not in result:
                    raise AssertionError('Resultado inesperado con -n')
                if 'VERIFIED.' not in run(args, directory, serial, tcp, '-v', 'rom.bin'):
                    raise AssertionError('Falta la confirmación de -v')
                run(args, directory, serial, tcp, '-r', 'read.bin')
                if (directory / 'read.bin').read_bytes() != expected:
                    raise AssertionError('La lectura difiere de la imagen')
                expected[-1] ^= 1
                (directory / 'bad.bin').write_bytes(expected)
                failure = run(args, directory, serial, tcp, '-v', 'bad.bin', mismatch=True)
                if 'FAILED at 0x00ffffff' not in failure:
                    raise AssertionError('No se detectó el byte cambiado')
                print('TCP' if tcp else 'PTY', '· ERASE 100% · WRITE 100% · VERIFIED · 16 MiB · control negativo OK')
        finally:
            proc.terminate()
            proc.wait(timeout=5)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--flashrom', type=Path, default=HERE / 'flashrom_local.sh')
    parser.add_argument('--transport', choices=['pty', 'tcp', 'both'], default='both')
    options = parser.parse_args()
    options.flashrom = options.flashrom.resolve(strict=True)
    subprocess.run(['make', '-C', HERE], check=True)
    for transport in ('pty', 'tcp'):
        if options.transport in ('both', transport):
            check(options, transport == 'tcp')
