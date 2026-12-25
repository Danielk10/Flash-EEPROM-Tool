#!/usr/bin/env bash
# Ejecuta los binarios Android con las bibliotecas Android de una imagen de sistema.
set -euo pipefail
# Bionic 32 bits (Android 7.0 API 24) usa 16 bits para TID en pthread_mutex_t (<=65535).
if (( $$ > 60000 )) && [[ -z "${FLASH_TEST_PIDNS:-}" ]] && command -v unshare >/dev/null 2>&1; then
    if unshare -r -p -f --mount-proc true 2>/dev/null; then
        exec env FLASH_TEST_PIDNS=1 unshare -r -p -f --mount-proc bash "$0" "$@"
    fi
fi
root=$(realpath "${1:?Uso: test_android_engines.sh RAIZ_ANDROID [APK_O_AAB]}")
main=$(realpath "$(dirname "$0")/../app/src/main")
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT
mkdir -p "$temp/reference/minipro"
for catalog in infoic logicic; do
    gzip -dc "$main/assets/minipro/$catalog.xml.gz" > "$temp/reference/minipro/$catalog.xml"
done
db="$temp/reference/minipro"
if [[ -n "${2:-}" ]]; then
    archive=$(realpath "$2")
    prefix=
    if [[ "$archive" == *.aab ]]; then prefix=base/; fi
    unzip -q "$archive" "${prefix}lib/*" "${prefix}assets/minipro/*.xml" "${prefix}assets/avrdude/avrdude.conf" -d "$temp"
    packaged="$temp/$prefix"
    for file in infoic.xml logicic.xml; do
        cmp "$db/$file" "${packaged}assets/minipro/$file"
    done
    db="${packaged}assets/minipro"
    cmp "$main/assets/avrdude/avrdude.conf" "${packaged}assets/avrdude/avrdude.conf"
fi
unset ANDROID_USB_FD
for abi in ${ANDROID_ABIS:-armeabi-v7a arm64-v8a}; do
    case "$abi" in
        armeabi-v7a) arch=arm; suffix= ;;
        arm64-v8a) arch=aarch64; suffix=64 ;;
        x86) arch=i386; suffix= ;;
        x86_64) arch=x86_64; suffix=64 ;;
        riscv64) arch=riscv64; suffix=64 ;;
        *) echo "ABI desconocida: $abi" >&2; exit 2 ;;
    esac
    test -f "$root/system/bin/linker$suffix" || { echo "Falta linker para $abi" >&2; exit 1; }
    work="$temp/$abi"
    mkdir -p "$work"
    cd "$work"
    libs="${JNI_OUTPUT:-$main/jniLibs}/$abi"
    if [[ -n "${packaged:-}" ]]; then
        libs="${packaged}lib/$abi"
        # unzip restaura 0644. QEMU exige el permiso que Android asigna al instalar las bibliotecas.
        chmod u+x "$libs"/lib*.so
        for engine in flashrom_bin minipro_bin avrdude_bin espflasher_bin memtool ch341eeprom ch347eeprom ft232heeprom usb_1_0 ftdi1_2; do
            cmp "$main/jniLibs/$abi/lib$engine.so" "$libs/lib$engine.so"
        done
    fi
    # Los mismos SONAME que publica AssetHelper en files/usr/lib.
    for link in usb_1_0.so:usb-1.0.so ftdi1_2.so:ftdi1.so.2 flashrom_1.so:flashrom.so.1 pci_3.so:pci.so.3; do
        ln -s "$libs/lib${link%:*}" "lib${link#*:}"
    done
    run_engine() {
        local engine=$1
        shift
        timeout 90 "qemu-$arch" -L "$root" -E "LD_LIBRARY_PATH=$libs:$work:$root/system/lib$suffix" \
            "$libs/lib$engine.so" "$@" </dev/null
    }
    echo "== $abi =="
    for engine in ch341eeprom ch347eeprom ft232heeprom; do
        run_engine "$engine" -h >help.txt
        grep -qi 24c256 help.txt
    done
    run_engine ftdi_eeprom --help >ftdi_eeprom_help.txt 2>&1 || true
    grep -qi 'ftdi_eeprom' ftdi_eeprom_help.txt
    xml=(--infoic "$db/infoic.xml" --logicic "$db/logicic.xml")
    run_engine minipro_bin "${xml[@]}" -Q >programmers.txt 2>&1
    grep -qi t48 programmers.txt
    run_engine minipro_bin "${xml[@]}" -q TL866II -L AT24C02C >catalog.txt
    grep -qx AT24C02C catalog.txt
    run_engine minipro_bin "${xml[@]}" -q T48 -d AT24C02C >info.txt 2>&1
    conf="$main/assets/avrdude/avrdude.conf"
    run_engine avrdude_bin -C "$conf" -c dryrun -p m328p -U eeprom:r:avr.bin:r
    test "$(wc -c < avr.bin)" -eq 1024
    run_engine avrdude_bin -C "$conf" -c dryrun -p m328p -U eeprom:w:avr.bin:r -U eeprom:v:avr.bin:r
    run_engine flashrom_bin -L >supported.txt
    grep -qi ch341a_spi supported.txt
    run_engine flashrom_bin --help >flashrom_help.txt
    grep -qi rpmc flashrom_help.txt
    run_engine flashrom_bin -p dummy:emulate=W25Q128FV -r test.bin
    test "$(wc -c < test.bin)" -eq 16777216
    head -c 1048576 /dev/urandom > source.bin
    cp source.bin chip.bin
    prog="dummy:emulate=VARIABLE_SIZE,size=1048576,image=$work/chip.bin"
    run_engine flashrom_bin -p "$prog" -E
    run_engine flashrom_bin -p "$prog" -w source.bin
    run_engine flashrom_bin -p "$prog" -v source.bin
    run_engine flashrom_bin -p "$prog" -r read.bin
    cmp source.bin read.bin
    run_engine memtool --family microwire --transport sim:93.sim --chip 93c46_x16 -r dump.bin
    run_engine memtool --family microwire --transport sim:93.sim --chip 93c46_x16 -V dump.bin
    for profile in 'spi_eeprom 25lc256 32768' 'dataflash at45db041e 540672'; do
        read -r family chip size <<< "$profile"
        head -c "$size" /dev/urandom > "$chip.img"
        export SIM_DF_264=1
        run_engine memtool --family "$family" --chip "$chip" --transport "sim:$chip.sim" -w "$chip.img"
        run_engine memtool --family "$family" --chip "$chip" --transport "sim:$chip.sim" -r "$chip.bin"
        cmp "$chip.img" "$chip.bin"
    done
    run_engine espflasher_bin --validate-map 0x1000:dump.bin >map.txt
    grep -q MAP_VALID map.txt
    if run_engine espflasher_bin --validate-map 0x1000:25lc256.img 0x2000:25lc256.img >overlap.txt 2>&1; then exit 1; fi
    grep -qi overlap overlap.txt
    for engine in ch347eeprom ft232heeprom; do
        if run_engine "$engine" -s 24lc1025 -w dump.bin >size.txt 2>&1; then exit 1; fi
        grep -q 131072 size.txt
    done
    echo "$abi OK"
done
