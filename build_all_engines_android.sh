#!/bin/bash
# Orquestador reproducible de motores nativos para Android (armeabi-v7a y arm64-v8a).
# Construye cada motor con su script dedicado, valida ELF/ABI/16KiB/RPATH y detiene
# la ejecución ante cualquier error.
set -euo pipefail

cd "$(dirname "$0")"
: "${ANDROID_NDK_HOME:?Define ANDROID_NDK_HOME con la ruta del NDK (p. ej. /tmp/android-sdk/ndk/30.0.14904198)}"

echo "=== 1/5 Regenerando perfiles sincronizados Java/C ==="
python3 tools/catalog/generate_profiles.py
cp tools/catalog/chips_catalog.json app/src/main/assets/catalog/chips_catalog.json

echo "=== 2/5 EEPROM I2C 24Cxx / 24LC1025 (CH341A, CH347T/F, FTDI MPSSE) ==="
bash build_eeprom_android.sh

echo "=== 3/5 memtool (SPI EEPROM 25LC/95xxx, Microwire 93Cxx, DataFlash AT45DB, SPI NAND) ==="
bash tools/memtool/build.sh

echo "=== 4/5 AVRDUDE 8.3 (USBasp, USBtinyISP, AVRISPmkII, Arduino ISP) ==="
bash tools/avrdude/build.sh

echo "=== 5/5 ESP Serial Flasher 2.2.0 (ESP8266, ESP32, S2, C3, S3, C6) ==="
bash tools/espflasher/build.sh

bash build_extra_abis.sh x86 x86_64

echo "=== Verificando los motores de las cuatro ABI de producción ==="
for lib in libflashrom_bin.so libch341eeprom.so libch347eeprom.so libft232heeprom.so \
           libmemtool.so libminipro_bin.so libavrdude_bin.so libespflasher_bin.so; do
    for abi in armeabi-v7a arm64-v8a x86 x86_64; do
        f="app/src/main/jniLibs/$abi/$lib"
        [[ -f "$f" ]] || { echo "❌ Falta $f" >&2; exit 1; }
    done
    echo "  ✅ $lib presente en las cuatro ABI"
done
