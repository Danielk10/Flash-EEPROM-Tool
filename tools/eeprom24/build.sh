#!/bin/bash
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
APP_PREFIX="${APP_PREFIX:-/data/data/com.diamon.curso/files/usr}"
DESTDIR="${DESTDIR:-$HOME/fake_root}"
usr="$DESTDIR$APP_PREFIX"
CC="${CC:-clang}"
CXX="${CXX:-clang++}"
name="${1:-}"

# Mantener generated_profiles.h sincronizado con el catálogo común.
python3 "$here/../catalog/generate_profiles.py"

case "$name" in
    ch341eeprom)
        project=command-tab/ch341eeprom
        revision=d32916e1c5622c378d8985ef9a46426ca6119f13
        checksum=3047dac4f58804211669e2e05dd3102db9fb6f7fa7da03386fc92ac46047ca0f
        adapter=ch341
        ;;
    ch347eeprom)
        project=minkione/ch347eeprom
        revision=69070ca5c905258ce9c7b270cb9c7ee6869ff626
        checksum=97714f59c7d41394a21d89a62a2eb592269f9814d85594041e408ee90f770edd
        adapter=ch347
        ;;
    ft232heeprom)
        # Implementación MPSSE I2C directa según FTDI AN_113 usando libftdi1 del proyecto.
        project=local/an113-mpsse
        revision=v2.0.0
        checksum=""
        adapter=ft232h
        ;;
    *) echo "Uso: bash build.sh ch341eeprom|ch347eeprom|ft232heeprom" >&2; exit 2 ;;
esac

if command -v pkg >/dev/null 2>&1; then
    pkg install -y clang binutils curl tar coreutils patch patchelf
fi

# Utilizar solo las bibliotecas de Android de este proyecto.
usb="$usr/lib/libusb-1.0.so"
ftdi="$usr/lib/libftdi1.so"
if [[ -n "${ANDROID_ABI:-}" ]]; then
    jni="${JNI_OUTPUT:-$here/../../app/src/main/jniLibs}/$ANDROID_ABI"
    usb="$jni/libusb_1_0.so"
    ftdi="$jni/libftdi1_2.so"
fi
if [[ ! -f "$usb" || ! -f "$usr/include/libusb-1.0/libusb.h" ]]; then
    echo "Falta libusb en $usr. Ejecuta primero bash build_libusb_custom.sh con el mismo DESTDIR." >&2
    exit 1
fi
if [[ "$adapter" == ft232h && ( ! -f "$ftdi" || ! -f "$usr/include/libftdi1/ftdi.h" ) ]]; then
    echo "Falta libftdi en $usr. Ejecuta primero bash build_libftdi_custom.sh con el mismo DESTDIR." >&2
    exit 1
fi

if ! grep -aq ANDROID_USB_FD "$usb"; then
    echo "Se requiere la libusb parcheada para ANDROID_USB_FD." >&2
    exit 1
fi
tmp="$(mktemp -d)"
trap 'rm -rf -- "$tmp"' EXIT

cflags=(-fPIE -Oz -flto -fstack-protector-strong -D_FORTIFY_SOURCE=2
        -ffunction-sections -fdata-sections "-ffile-prefix-map=$tmp=."
        "-I$here" "-I$usr/include" "-I$usr/include/libusb-1.0" "-I$usr/include/libftdi1")
ldflags=(-pie -flto -Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now -Wl,--gc-sections "-L$usr/lib")
if [[ "${ANDROID_ABI:-}" == armeabi-v7a && "$adapter" == ft232h ]]; then ldflags+=(-Wl,--allow-shlib-undefined); fi
libs=(-Wl,--no-as-needed "$usb" -llog)

if [[ "$adapter" == ft232h ]]; then
    echo "Compilando $name (FTDI AN_113 MPSSE I2C para FT232H/FT2232H/FT4232H)"
    libs=("$ftdi" "${libs[@]}")
    for unit in cli ft232h; do
        "$CC" "${cflags[@]}" -Wall -Wextra -Werror -c "$here/$unit.c" -o "$tmp/$unit.o"
    done
    linker="$CC"
    header=""
else
    echo "Preparando $project ($revision)"
    if [[ -n "${EEPROM_SOURCE_ARCHIVE:-}" ]]; then
        cp "$EEPROM_SOURCE_ARCHIVE" "$tmp/source.tar.gz"
    else
        curl --http1.1 -fsSL --retry 3 "https://codeload.github.com/$project/tar.gz/$revision" -o "$tmp/source.tar.gz"
    fi
    (cd "$tmp" && echo "$checksum  source.tar.gz" | sha256sum -c -)
    tar -xzf "$tmp/source.tar.gz" --strip-components=1 -C "$tmp"
    src="$tmp"
    header="${name}.h"
    "$CC" "${cflags[@]}" -c "$src/${adapter}funcs.c" -o "$tmp/driver.o"
    linker="$CC"
    if [[ "$adapter" == ch341 ]]; then
        "$CC" "${cflags[@]}" -c "$src/ch341eeprom.c" -o "$tmp/cli.o"
    else
        for unit in cli "$adapter"; do
            "$CC" "${cflags[@]}" -Wall -Wextra -isystem "$src" -c "$here/$unit.c" -o "$tmp/$unit.o"
        done
    fi
fi

bin="$tmp/$name"
"$linker" "${ldflags[@]}" "$tmp"/*.o "${libs[@]}" -o "$bin"

patchelf --remove-rpath "$bin"
export LC_ALL=C
readelf -h "$bin" | grep -E "Machine:.*${ELF_MACHINE:-(AArch64|ARM)}$"
readelf -lW "$bin" | grep -E '/system/bin/linker(64)?\]'
readelf -lW "$bin" | awk '$1 == "LOAD" {n++; if ($NF != "0x4000") bad=1} END {exit !n || bad}'
dynamic="$(readelf -d "$bin")"
if grep -E 'RPATH|RUNPATH' <<< "$dynamic"; then
    echo "Error de rutas de bibliotecas de Android." >&2
    exit 1
fi
grep NEEDED <<< "$dynamic"
grep -Fq '[libusb-1.0.so]' <<< "$dynamic"
if [[ -x /system/bin/linker64 || -x /system/bin/linker ]]; then
    LD_LIBRARY_PATH="$usr/lib:${PREFIX:-/data/data/com.termux/files/usr}/lib" "$bin" -h | grep 24lc1025
fi
mkdir -p "$usr/bin" "$usr/include"
if [[ -n "$header" && -f "$src/$header" ]]; then
    sed -e 's/[[:space:]]*$//' -e '$ { /^$/d; }' "$src/$header" > "$usr/include/$header"
fi
install -m 0755 "$bin" "$usr/bin/$name"
echo "Instalado en $usr/bin/$name"
