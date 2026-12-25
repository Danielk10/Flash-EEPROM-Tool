#!/bin/bash
# Orquestador reproducible de motores nativos para Android (ARM, Intel y RISC-V).
# Construye cada motor con su script dedicado, valida ELF/ABI/16KiB/RPATH y detiene
# la ejecución ante cualquier error.
set -euo pipefail

cd "$(dirname "$0")"
: "${ANDROID_NDK_HOME:?Define ANDROID_NDK_HOME con la ruta del NDK (p. ej. /tmp/android-sdk/ndk/30.0.14904198)}"

echo "=== 1/5 Regenerando perfiles sincronizados Java/C ==="
python3 tools/catalog/generate_profiles.py
cp tools/catalog/chips_catalog.json app/src/main/assets/catalog/chips_catalog.json

echo "=== 2/5 Compilando los ocho motores + OpenSSL 3.5.10 (RPMC) para las cinco ABI con NDK r30 (16 KiB) ==="
bash build_extra_abis.sh armeabi-v7a arm64-v8a x86 x86_64 riscv64

echo "=== 3/5 Compilando ftdi_eeprom (libconfuse 3.3 estático) para las cinco ABI (16 KiB) ==="
bash tools/ndk/build_ftdi_eeprom.sh armeabi-v7a arm64-v8a x86 x86_64 riscv64

echo "=== 4/5 Compilando Python 3.14.11, pyftdi1 y libftdipp1 para las cinco ABI (16 KiB) ==="
bash tools/ndk/build_python_ftdi.sh armeabi-v7a arm64-v8a x86 x86_64 riscv64

echo "=== 5/5 Verificando Firebase Crashlytics NDK riscv64 ==="
if [[ ! -f app/src/main/jniLibs/riscv64/libcrashlytics.so ]]; then
    bash tools/ndk/build_crashlytics_riscv64.sh
fi

echo "=== Verificando los motores de las cinco ABI ==="
for lib in libflashrom_bin.so libch341eeprom.so libch347eeprom.so libft232heeprom.so \
           libmemtool.so libminipro_bin.so libavrdude_bin.so libespflasher_bin.so \
           libftdi_eeprom.so libftdipp1_3.so libpython3_14.so libpython3_bin.so libpyftdi1.so; do
    for abi in armeabi-v7a arm64-v8a x86 x86_64 riscv64; do
        f="app/src/main/jniLibs/$abi/$lib"
        [[ -f "$f" ]] || { echo "❌ Falta $f" >&2; exit 1; }
    done
    echo "  ✅ $lib presente en las cinco ABI"
done
