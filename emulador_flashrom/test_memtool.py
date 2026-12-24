#!/usr/bin/env python3
"""Prueba unitaria/protocolo de memtool sobre silicio simulado:
- SPI EEPROM 25LC040A (A8 en opcode), 25LC256 (límites de página), protección SR
- Microwire 93C46 x8 y x16 (orden little-endian, exclusión de CH347)
- DataFlash AT45DB041E en modo 256 B y modo 264 B (rechazo de imagen de modo equivocado)
- SPI NAND W25N01GV (volcado datos vs raw+OOB, bloques defectuosos de fábrica,
  errores ECC corregibles e irrecuperables, bloqueo de escritura sin estrategia)
"""
import os
import random
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MEMTOOL_DIR = ROOT / "tools" / "memtool"


def run_cmd(exe, *args, status=0, env_extra=None):
    env = dict(os.environ)
    if env_extra:
        env.update(env_extra)
    res = subprocess.run([str(exe), *args], capture_output=True, text=True, timeout=15, env=env)
    assert res.returncode == status, (args, res.returncode, res.stdout, res.stderr)
    return res


def main():
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        exe = root / "memtool_host"
        subprocess.run(
            ["cc", "-std=c11", "-Wall", "-Wextra", "-Werror", "-DMEMTOOL_SIM_ONLY",
             "-I", str(MEMTOOL_DIR), str(MEMTOOL_DIR / "memtool.c"), "-o", str(exe)],
            check=True,
        )

        # 1. SPI EEPROM 25LC040A (512 B, página 16 B, A8 en opcode) y 25LC256 (32 KiB, página 64 B)
        for chip, size in [("25lc040a", 512), ("25lc256", 32768)]:
            sim = root / f"{chip}.sim"
            inp = root / f"{chip}.in"
            out = root / f"{chip}.out"
            data = random.Random(size).randbytes(size)
            inp.write_bytes(data)
            # Rechazar escritura en chip protegido sin cambiar SR automáticamente
            run_cmd(exe, "--family", "spi_eeprom", "--chip", chip, "--transport", f"sim:{sim}",
                    "-w", str(inp), status=1, env_extra={"SIM_WRITE_PROTECT": "1"})
            # Escribir + verificar con patrones en límites de página
            res = run_cmd(exe, "--family", "spi_eeprom", "--chip", chip, "--transport", f"sim:{sim}",
                          "-w", str(inp), "--events")
            assert "@@EVT phase=done" in res.stdout
            run_cmd(exe, "--family", "spi_eeprom", "--chip", chip, "--transport", f"sim:{sim}",
                    "-r", str(out))
            assert out.read_bytes() == data
            bad = bytearray(data)
            bad[63] ^= 0xFF
            bad_path = root / f"{chip}.bad"
            bad_path.write_bytes(bad)
            res_bad = run_cmd(exe, "--family", "spi_eeprom", "--chip", chip, "--transport", f"sim:{sim}",
                              "-V", str(bad_path), status=1)
            assert "63" in res_bad.stderr
            print(f"SPI EEPROM {chip} OK")

        # 2. Microwire 93C46 x8 y x16 + rechazo en CH347
        run_cmd(exe, "--family", "microwire", "--chip", "93c46_x16", "--transport", "ch347",
                "-r", str(root / "never.bin"), status=1)
        for chip, size in [("93c46_x8", 128), ("93c46_x16", 128)]:
            sim = root / f"{chip}.sim"
            inp = root / f"{chip}.in"
            out = root / f"{chip}.out"
            data = random.Random(size + (16 if "16" in chip else 8)).randbytes(size)
            inp.write_bytes(data)
            run_cmd(exe, "--family", "microwire", "--chip", chip, "--transport", f"sim:{sim}",
                    "-w", str(inp))
            run_cmd(exe, "--family", "microwire", "--chip", chip, "--transport", f"sim:{sim}",
                    "-r", str(out))
            assert out.read_bytes() == data
            print(f"Microwire {chip} OK")

        # 3. DataFlash AT45DB041E: modo 256B (524288 B) y modo 264B (540672 B)
        for mode_name, size, env_extra, wrong_size in [
            ("256B", 524288, {}, 540672),
            ("264B", 540672, {"SIM_DF_264": "1"}, 524288),
        ]:
            sim = root / f"at45_{mode_name}.sim"
            inp = root / f"at45_{mode_name}.in"
            wrong = root / f"at45_{mode_name}.wrong"
            out = root / f"at45_{mode_name}.out"
            data = random.Random(size).randbytes(size)
            inp.write_bytes(data)
            wrong.write_bytes(bytes(wrong_size))
            # Debe rechazar imagen del modo equivocado
            run_cmd(exe, "--family", "dataflash", "--chip", "at45db041e", "--transport", f"sim:{sim}",
                    "-w", str(wrong), status=1, env_extra=env_extra)
            run_cmd(exe, "--family", "dataflash", "--chip", "at45db041e", "--transport", f"sim:{sim}",
                    "-w", str(inp), env_extra=env_extra)
            run_cmd(exe, "--family", "dataflash", "--chip", "at45db041e", "--transport", f"sim:{sim}",
                    "-r", str(out), env_extra=env_extra)
            assert out.read_bytes() == data
            print(f"DataFlash AT45DB041E ({mode_name}) OK")

        # 4. SPI NAND W25N01GV: datos vs raw+OOB, bad block de fábrica, ECC corregible e irrecuperable, bloqueo escritura
        blocks = 4
        page_sz, oob_sz, ppb = 2048, 64, 64
        raw_page = page_sz + oob_sz
        sim_nand = root / "w25n.sim"
        rng = random.Random(2026)
        raw_bytes = bytearray(blocks * ppb * raw_page)
        for p in range(blocks * ppb):
            off = p * raw_page
            raw_bytes[off:off + page_sz] = rng.randbytes(page_sz)
            raw_bytes[off + page_sz:off + raw_page] = b"\xff" * oob_sz
        sim_nand.write_bytes(raw_bytes)

        data_dump = root / "nand_data.bin"
        raw_dump = root / "nand_raw.bin"
        # Volcado solo datos con 1 bloque defectuoso (bloque 2) + 1 error ECC corregible (página 5)
        res_nand = run_cmd(
            exe, "--family", "spi_nand", "--chip", "w25n01gv", "--transport", f"sim:{sim_nand}",
            "--blocks", str(blocks), "-r", str(data_dump),
            env_extra={"SIM_NAND_BAD_BLOCK": "2", "SIM_NAND_ECC_CORR_PAGE": "5"},
        )
        assert "bad_blocks=1" in res_nand.stdout
        assert "ecc_corrected=1" in res_nand.stdout
        assert "ecc_uncorrectable=0" in res_nand.stdout
        assert data_dump.stat().st_size == blocks * ppb * page_sz

        # Volcado físico con OOB (preservando marca 0x00 de bloque defectuoso en bloque 2)
        run_cmd(
            exe, "--family", "spi_nand", "--chip", "w25n01gv", "--transport", f"sim:{sim_nand}",
            "--blocks", str(blocks), "--raw-oob", "-r", str(raw_dump),
            env_extra={"SIM_NAND_BAD_BLOCK": "2"},
        )
        assert raw_dump.stat().st_size == blocks * ppb * raw_page
        raw_read = raw_dump.read_bytes()
        assert raw_read[2 * ppb * raw_page + page_sz] == 0x00

        # Error ECC irrecuperable -> código de salida 3
        run_cmd(
            exe, "--family", "spi_nand", "--chip", "w25n01gv", "--transport", f"sim:{sim_nand}",
            "--blocks", str(blocks), "-r", str(root / "nand_err.bin"),
            status=3, env_extra={"SIM_NAND_ECC_UNCORR_PAGE": "7"},
        )

        # Escritura NAND bloqueada por seguridad
        run_cmd(
            exe, "--family", "spi_nand", "--chip", "w25n01gv", "--transport", f"sim:{sim_nand}",
            "--blocks", str(blocks), "-w", str(data_dump), status=1,
        )
        print("SPI NAND W25N01GV (data, raw+OOB, bad block, ECC, write gate) OK")

        # 5. FTDI channel rejection (C/D)
        run_cmd(exe, "--family", "spi_eeprom", "--chip", "25lc256", "--transport", "ftdi",
                "--channel", "C", "-r", str(root / "no.bin"), status=1)
        print("FTDI channel C rejection OK")


if __name__ == "__main__":
    main()
