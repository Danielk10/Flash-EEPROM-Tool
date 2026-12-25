#!/usr/bin/env python3
"""Comprueba que cada motor encuentra sus bibliotecas en la misma ABI."""
import argparse
import re
import subprocess
import tempfile
import zipfile
from pathlib import Path

MACHINES = {
    "armeabi-v7a": (32, "ARM"), "arm64-v8a": (64, "AArch64"),
    "x86": (32, "Intel 80386"), "x86_64": (64, "Advanced Micro Devices X86-64"),
    "riscv64": (64, "RISC-V"),
}
ENGINES = "flashrom_bin minipro_bin avrdude_bin espflasher_bin ch341eeprom ch347eeprom ft232heeprom memtool ftdi_eeprom python3_bin".split()
SYSTEM = set("libc.so libdl.so liblog.so libandroid.so libm.so libz.so".split())


def inspect(directory, abi, archive_mode=False):
    bits, machine = MACHINES[abi]
    available = {f.name for f in directory.glob("*.so")}
    required = {"lib" + engine + ".so" for engine in ENGINES}
    required.update(("libcurso.so", "libusb_1_0.so", "libftdi1_2.so", "libftdipp1_3.so",
                     "libpython3_14.so", "libpyftdi1.so"))
    if abi == "riscv64":
        required.add("libdatastore_shared_counter.so")
    if missing := required - available:
        raise ValueError(f"{abi}: faltan {missing}")
    if b"ANDROID_USB_FD" not in (directory / "libusb_1_0.so").read_bytes():
        raise ValueError(f"{abi}: libusb sin parche")
    to_check = set(available)
    visited = set()
    while to_check:
        name = to_check.pop()
        if name in visited:
            continue
        visited.add(name)
        info = subprocess.check_output(["readelf", "-Whld", str(directory / name)],
                                       env={"LC_ALL": "C"}, text=True)
        if not re.search(r"Machine:\s+" + re.escape(machine) + r"\s*$", info, re.M) or not re.search(
                rf"Class:\s+ELF{bits}\b", info):
            raise ValueError(f"{abi}/{name}: ABI incorrecta")
        loads = [int(line.split()[-1], 16) for line in info.splitlines() if line.strip().startswith("LOAD ")]
        if not loads or min(loads) < 16384 or re.search(r"\((RUNPATH|RPATH)\)", info):
            raise ValueError(f"{abi}/{name}: alineación o ruta incorrecta")
        if name in {"lib" + engine + ".so" for engine in ENGINES}:
            linker = "/system/bin/linker" + ("64" if bits == 64 else "")
            if linker + "]" not in info:
                raise ValueError(f"{abi}/{name}: falta el intérprete {linker}")
        for dependency in re.findall(r"\(NEEDED\).*?\[(.+?)\]", info):
            if dependency in SYSTEM:
                continue
            candidate = re.sub(r"\.so\.(.+)", lambda m: "_" + m[1].replace(".", "_") + ".so", dependency)
            if dependency == "libusb-1.0.so":
                candidate = "libusb_1_0.so"
            if candidate not in available:
                raise ValueError(f"{abi}/{name}: falta {dependency}")
            to_check.add(candidate)
    print(f"{abi}: {len(ENGINES)} motores, JNI y {len(available)} bibliotecas 16 KiB correctos")
    return available


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("path", type=Path, help="APK, AAB o directorio experimental riscv64")
    parser.add_argument("--without-riscv", action="store_true", help="Validar el paquete de cuatro ABI")
    options = parser.parse_args()
    path = options.path
    if path.is_dir():
        inspect(path, path.name)
        return
    with zipfile.ZipFile(path) as archive, tempfile.TemporaryDirectory() as temp:
        prefix = "base/lib/" if path.suffix == ".aab" else "lib/"
        abis = set()
        for item in archive.namelist():
            if item.startswith(prefix) and item.endswith(".so"):
                abis.add(item[len(prefix):].split("/")[0])
                archive.extract(item, temp)
        expected = set(MACHINES) - ({"riscv64"} if options.without_riscv else set())
        if abis != expected:
            raise ValueError(f"ABI en {path}: {abis}, esperadas {expected}")
        per_abi = {}
        for abi in sorted(abis):
            per_abi[abi] = inspect(Path(temp) / prefix / abi, abi, archive_mode=True)
        reference = next(iter(per_abi.values()))
        for abi, libs in per_abi.items():
            if libs != reference:
                raise ValueError(f"Paridad ABI rota en {abi}: faltan {reference - libs}, sobran {libs - reference}")


if __name__ == "__main__":
    main()
