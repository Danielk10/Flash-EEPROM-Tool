#!/bin/bash
# Desde Linux, con el NDK, reconstruir los ejecutables de las dos ABI de la app.
set -euo pipefail
cd "$(dirname "$0")"
ndk="${ANDROID_NDK_HOME:?Define ANDROID_NDK_HOME con la ruta del NDK}"
tools="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
prefix=/data/data/com.diamon.curso/files/usr
export APP_PREFIX="$prefix"
for bits in 32 64; do
    if [[ "$bits" == 32 ]]; then
        export ANDROID_ABI=armeabi-v7a
        target=armv7a-linux-androideabi24
    else
        export ANDROID_ABI=arm64-v8a
        target=aarch64-linux-android24
    fi
    export DESTDIR="$PWD/fake_root_${bits}_bit"
    export CC="$tools/$target-clang" CXX="$tools/$target-clang++"
    for name in ch341eeprom ch347eeprom ft232heeprom; do
        if [[ -n "${EEPROM_ARCHIVES:-}" ]]; then
            export EEPROM_SOURCE_ARCHIVE="$EEPROM_ARCHIVES/$name.tar.gz"
        fi
        bash tools/eeprom24/build.sh "$name"
        bin="$DESTDIR$prefix/bin/$name"
        readelf -h "$bin" | grep -E "Class:.*ELF$bits$"
        install -m 0755 "$bin" "app/src/main/jniLibs/$ANDROID_ABI/lib$name.so"
        if [[ "$bits" == 64 ]]; then
            install -m 0755 "$bin" "fake_root$prefix/bin/$name"
        fi
    done
    for header in ch341eeprom.h ch347eeprom.h ft232all.h; do
        install -m 0644 "$DESTDIR$prefix/include/$header" "app/src/main/cpp/include/$header"
        if [[ "$bits" == 64 ]]; then
            install -m 0644 "$DESTDIR$prefix/include/$header" "fake_root$prefix/include/$header"
        fi
    done
done
