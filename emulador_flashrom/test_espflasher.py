#!/usr/bin/env python3
"""Prueba de host para espflasher (espressif/esp-serial-flasher 2.2.0).

Verifica compilación estricta sin soporte de grabación de eFuses y valida el
comprobador nativo --validate-map: alineación a 4 KiB, solapamientos,
desbordamiento de capacidad y mapa multisegmento válido.
"""

import os
import subprocess
import sys
import tarfile
import tempfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
ESP_DIR = os.path.join(ROOT, "tools", "espflasher")
ARCHIVE = os.environ.get(
    "ESPFLASHER_SOURCE_ARCHIVE",
    "/tmp/v2_sources/esp-serial-flasher-2.2.0.tar.gz",
)


def main() -> int:
    if not os.path.isfile(ARCHIVE):
        print(f"SKIP: falta archivo fuente {ARCHIVE}", file=sys.stderr)
        return 0

    with tempfile.TemporaryDirectory() as work:
        src = os.path.join(work, "src")
        os.makedirs(src, exist_ok=True)
        with tarfile.open(ARCHIVE, "r:gz") as tf:
            for member in tf.getmembers():
                parts = member.name.split("/", 1)
                if len(parts) < 2 or not parts[1]:
                    continue
                member.name = parts[1]
                tf.extract(member, src, filter="data")

        bin_path = os.path.join(work, "espflasher_host")
        core_srcs = [
            os.path.join(src, "src", "md5_hash.c"),
            os.path.join(src, "src", "esp_loader.c"),
            os.path.join(src, "src", "esp_targets.c"),
            os.path.join(src, "src", "esp_loader_security.c"),
            os.path.join(src, "src", "protocol_serial.c"),
            os.path.join(src, "src", "protocol_uart.c"),
            os.path.join(src, "src", "slip.c"),
            os.path.join(ESP_DIR, "android_port.c"),
            os.path.join(ESP_DIR, "cli.c"),
        ]
        cmd = [
            "gcc",
            "-O2",
            "-std=c11",
            "-Wall",
            "-Wextra",
            "-ffunction-sections",
            "-fdata-sections",
            "-Wl,--gc-sections",
            f"-I{os.path.join(src, 'include')}",
            f"-I{os.path.join(src, 'private_include')}",
            "-DSERIAL_FLASHER_LOG_LEVEL=3",
            "-DSERIAL_FLASHER_RESET_HOLD_TIME_MS=100",
            "-DSERIAL_FLASHER_BOOT_HOLD_TIME_MS=50",
            "-DSERIAL_FLASHER_WRITE_BLOCK_RETRIES=3",
            "-DSERIAL_FLASHER_RESET_INVERT=false",
            "-DSERIAL_FLASHER_BOOT_INVERT=false",
            *core_srcs,
            "-o",
            bin_path,
        ]
        subprocess.run(cmd, check=True)

        # 1. --version y --help
        v = subprocess.run([bin_path, "--version"], capture_output=True, text=True, check=True)
        assert "2.2.0" in v.stdout, f"Versión inesperada: {v.stdout}"

        h = subprocess.run([bin_path, "--help"], capture_output=True, text=True, check=True)
        assert "--validate-map" in h.stdout

        # Archivos de segmentos de prueba
        boot = os.path.join(work, "bootloader.bin")
        part = os.path.join(work, "partitions.bin")
        app = os.path.join(work, "firmware.bin")
        with open(boot, "wb") as f:
            f.write(b"\xe9" + b"\x00" * (24 * 1024 - 1))
        with open(part, "wb") as f:
            f.write(b"\xaa" * 3072)
        with open(app, "wb") as f:
            f.write(b"\x55" * (256 * 1024))

        # 2. Mapa válido (ESP32 típico de 4 MiB)
        ok = subprocess.run(
            [
                bin_path,
                "--validate-map",
                "--flash-size",
                str(4 * 1024 * 1024),
                f"0x1000:{boot}",
                f"0x8000:{part}",
                f"0x10000:{app}",
            ],
            capture_output=True,
            text=True,
        )
        assert ok.returncode == 0, f"Mapa válido falló: {ok.stdout} {ok.stderr}"
        assert "MAP_VALID segments=3" in ok.stdout

        # 3. Rechazar offset no alineado a 4 KiB
        bad_align = subprocess.run(
            [bin_path, "--validate-map", f"0x1234:{boot}"],
            capture_output=True,
            text=True,
        )
        assert bad_align.returncode != 0, "Debió rechazar offset sin alinear a 4 KiB"
        assert "4 KiB" in bad_align.stderr

        # 4. Rechazar solapamiento de segmentos (0x1000 + 24 KiB = 0x7000 > 0x6000)
        overlap = subprocess.run(
            [
                bin_path,
                "--validate-map",
                f"0x1000:{boot}",
                f"0x6000:{part}",
            ],
            capture_output=True,
            text=True,
        )
        assert overlap.returncode != 0, "Debió rechazar solapamiento"
        assert "overlap" in overlap.stderr.lower()

        # 5. Rechazar desbordamiento de capacidad flash
        overflow = subprocess.run(
            [
                bin_path,
                "--validate-map",
                "--flash-size",
                str(128 * 1024),
                f"0x10000:{app}",
            ],
            capture_output=True,
            text=True,
        )
        assert overflow.returncode != 0, "Debió rechazar desbordamiento de flash"
        assert "exceeds flash capacity" in overflow.stderr

    print("✅ [ÉXITO] espflasher host CLI y validación de mapa de segmentos superados")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
