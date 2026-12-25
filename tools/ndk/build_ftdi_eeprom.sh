#!/usr/bin/env bash
# Compila ftdi_eeprom (libftdi 1.6rc1 + libconfuse 3.3 estático) para Android (16 KiB) en las ABI indicadas.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$root"
export LC_ALL=C
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-${ANDROID_SDK_ROOT:-/tmp/android-sdk}/ndk/30.0.14904198}"
export NATIVE_BUILD_DIR="${NATIVE_BUILD_DIR:-/tmp/flash-ndk-$UID}"
tools="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
source "$root/tools/ndk/abi.sh"

cache="$NATIVE_BUILD_DIR/sources"
mkdir -p "$cache"
fetch() {
    local file="$cache/$1.tgz"
    if [[ ! -f "$file" ]]; then
        curl --retry 3 -fsSL "$2" -o "$file.part"
        echo "$3  $file.part" | sha256sum -c -
        mv "$file.part" "$file"
    fi
    echo "$3  $file" | sha256sum -c -
}
fetch ftdi "https://codeload.github.com/mcuee/libftdi/tar.gz/92d657bcb543a9622947d984d4a8e725fb680e8c" 03e4c439b902817912dd6d6e48baceae89b92c08867cb78745349c28b72fe17c
fetch confuse "https://github.com/libconfuse/libconfuse/releases/download/v3.3/confuse-3.3.tar.gz" 3a59ded20bc652eaa8e6261ab46f7e483bc13dad79263c15af42ecbb329707b8

build_one() (
    if [[ "$1" == riscv64 ]]; then
        export JNI_OUTPUT="$NATIVE_BUILD_DIR/experimental"
    fi
    select_android_abi "$1"
    dest="$root/app/src/main/jniLibs/$abi"
    usb="$dest/libusb_1_0.so"
    ftdi="$dest/libftdi1_2.so"
    test -f "$usb" && test -f "$ftdi" || { echo "Faltan libusb_1_0.so o libftdi1_2.so en $dest" >&2; exit 1; }

    work=$(mktemp -d "$NATIVE_BUILD_DIR/ftdi-eeprom-$abi.XXXXXX")
    trap 'rm -rf -- "$work"' EXIT
    mkdir -p "$work/ftdi" "$work/confuse" "$work/libs"
    tar xf "$cache/ftdi.tgz" --strip-components=1 -C "$work/ftdi"
    tar xf "$cache/confuse.tgz" --strip-components=1 -C "$work/confuse"
    ln -sf "$usb" "$work/libs/libusb-1.0.so"
    ln -sf "$ftdi" "$work/libs/libftdi1.so"
    ln -sf "$ftdi" "$work/libs/libftdi1.so.2"

    cat > "$work/confuse/src/config.h" <<'EOF'
#define HAVE_UNISTD_H 1
#define HAVE_STRING_H 1
#define HAVE_STRINGS_H 1
#define HAVE_SYS_STAT_H 1
#define HAVE_STRCASECMP 1
#define HAVE_STRDUP 1
#define HAVE_STRNDUP 1
#define HAVE_FMEMOPEN 1
#define PACKAGE "confuse"
#define PACKAGE_VERSION "3.3"
#define PACKAGE_STRING "confuse 3.3"
EOF
    cat > "$work/ftdi/ftdi_eeprom/ftdi_eeprom_version.h" <<'EOF'
#ifndef _FTDI_EEPROM_VERSION_H
#define _FTDI_EEPROM_VERSION_H
#define EEPROM_MAJOR_VERSION 0
#define EEPROM_MINOR_VERSION 17
#define EEPROM_VERSION_STRING "0.17"
#endif
EOF

    cc="$tools/$target-clang"
    cflags="-Oz -fPIE -fstack-protector-strong -D_FORTIFY_SOURCE=2 -ffunction-sections -fdata-sections -ffile-prefix-map=$work=."
    ldflags="-pie -Wl,-z,max-page-size=16384,-z,relro,-z,now -Wl,--gc-sections -Wl,--build-id=sha1 -L$work/libs"
    if [[ "$abi" == armeabi-v7a ]]; then
        ldflags="$ldflags -Wl,--allow-shlib-undefined"
    fi

    "$cc" $cflags -DHAVE_CONFIG_H -I"$work/confuse/src" -c "$work/confuse/src/confuse.c" -o "$work/confuse.o"
    "$cc" $cflags -DHAVE_CONFIG_H -I"$work/confuse/src" -c "$work/confuse/src/lexer.c" -o "$work/lexer.o"
    "$cc" $cflags -DHAVE_CONFIG_H -I"$work/confuse/src" -c "$work/confuse/src/reallocarray.c" -o "$work/reallocarray.o"
    "$cc" $cflags -I"$work/confuse/src" -I"$work/ftdi/src" -I"$work/ftdi/ftdi_eeprom" \
        -I"$root/app/src/main/cpp/include/libusb-1.0" \
        -c "$work/ftdi/ftdi_eeprom/main.c" -o "$work/main.o"

    out="$work/libftdi_eeprom.so"
    "$cc" $ldflags "$work/main.o" "$work/confuse.o" "$work/lexer.o" "$work/reallocarray.o" \
        -Wl,--no-as-needed -lftdi1 -lusb-1.0 -o "$out"
    "$tools/llvm-strip" --strip-unneeded "$out"
    patchelf --remove-rpath "$out"

    readelf -h "$out" | grep -E "Class:.*ELF$bits$"
    readelf -h "$out" | grep -E "Machine:.*$machine$"
    readelf -lW "$out" | grep -E '/system/bin/linker(64)?\]'
    readelf -lW "$out" | awk '$1 == "LOAD" {n++; if ($NF != "0x4000") bad=1} END {exit !n || bad}'
    if readelf -d "$out" | grep -E 'RPATH|RUNPATH'; then exit 1; fi
    install -m 0755 "$out" "$dest/libftdi_eeprom.so"
    echo "✅ ftdi_eeprom compilado para $abi -> $dest/libftdi_eeprom.so"
)

if (( $# == 0 )); then set -- armeabi-v7a arm64-v8a x86 x86_64 riscv64; fi
for arch in "$@"; do
    build_one "$arch"
done
