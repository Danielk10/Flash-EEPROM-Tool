#!/bin/bash
# Compila memtool para Android (armeabi-v7a y arm64-v8a) con el NDK y las
# bibliotecas parcheadas de Flash SPI Tool (libusb_1_0.so y libftdi1_2.so).
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
ndk="${ANDROID_NDK_HOME:?Define ANDROID_NDK_HOME con la ruta del NDK}"
tools="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
prefix="${APP_PREFIX:-/data/data/com.diamon.curso/files/usr}"

python3 "$here/../catalog/generate_profiles.py"

for bits in 32 64; do
    if [[ "$bits" == 32 ]]; then
        abi=armeabi-v7a
        target=armv7a-linux-androideabi24
    else
        abi=arm64-v8a
        target=aarch64-linux-android24
    fi
    cc="$tools/$target-clang"
    destdir="$root/fake_root_${bits}_bit"
    usr="$destdir$prefix"
    jni="$root/app/src/main/jniLibs/$abi"
    usb="$jni/libusb_1_0.so"
    ftdi="$jni/libftdi1_2.so"

    if [[ ! -f "$usb" || ! -f "$ftdi" ]]; then
        echo "Faltan libusb_1_0.so o libftdi1_2.so en $jni" >&2
        exit 1
    fi
    if ! grep -aq ANDROID_USB_FD "$usb"; then
        echo "Se requiere libusb parcheada con ANDROID_USB_FD ($usb)" >&2
        exit 1
    fi

    tmp="$(mktemp -d)"
    trap 'rm -rf -- "$tmp"' EXIT

    cflags=(-fPIE -Oz -flto -std=c11 -Wall -Wextra -Werror
            -fstack-protector-strong -D_FORTIFY_SOURCE=2
            -ffunction-sections -fdata-sections
            "-I$here" "-I$usr/include" "-I$usr/include/libusb-1.0" "-I$usr/include/libftdi1")
    ldflags=(-pie -flto -Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now -Wl,--gc-sections "-L$usr/lib")
    if [[ "$abi" == armeabi-v7a ]]; then
        ldflags+=(-Wl,--allow-shlib-undefined)
    fi

    out="$tmp/memtool"
    "$cc" "${cflags[@]}" "$here/memtool.c" "${ldflags[@]}" "$ftdi" -Wl,--no-as-needed "$usb" -llog -o "$out"
    patchelf --remove-rpath "$out"

    export LC_ALL=C
    readelf -h "$out" | grep -E "Class:.*ELF$bits$"
    readelf -h "$out" | grep -E 'Machine:.*(AArch64|ARM)$'
    readelf -lW "$out" | grep -E '/system/bin/linker(64)?\]'
    readelf -lW "$out" | awk '$1 == "LOAD" {n++; if ($NF != "0x4000") bad=1} END {exit !n || bad}'
    dynamic="$(readelf -d "$out")"
    if grep -E 'RPATH|RUNPATH' <<< "$dynamic"; then
        echo "Error: RPATH/RUNPATH detectado en $out" >&2
        exit 1
    fi
    grep -Fq '[libusb-1.0.so]' <<< "$dynamic"
    grep -Fq '[libftdi1.so.2]' <<< "$dynamic"

    if [[ "${INSTALL_JNILIBS:-1}" == "1" ]]; then
        install -m 0755 "$out" "$jni/libmemtool.so"
    fi
    mkdir -p "$usr/bin"
    install -m 0755 "$out" "$usr/bin/memtool"
    echo "✅ memtool compilado para $abi -> $jni/libmemtool.so"
    rm -rf -- "$tmp"
    trap - EXIT
done
