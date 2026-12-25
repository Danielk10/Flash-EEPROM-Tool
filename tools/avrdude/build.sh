#!/bin/bash
# Compila AVRDUDE v8.3 para Android (armeabi-v7a y arm64-v8a) usando el NDK
# del proyecto y la libusb parcheada con ANDROID_USB_FD + libftdi1.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
ndk="${ANDROID_NDK_HOME:?Define ANDROID_NDK_HOME con la ruta del NDK}"
for dependency in flex bison m4 patchelf readelf; do
    command -v "$dependency" >/dev/null || { echo "Falta $dependency" >&2; exit 1; }
done
cmake_bin="${CMAKE_BIN:-cmake}"
if [[ -x "/tmp/android-sdk/cmake/4.1.2/bin/cmake" ]]; then
    cmake_bin="/tmp/android-sdk/cmake/4.1.2/bin/cmake"
fi
prefix="${APP_PREFIX:-/data/data/com.diamon.curso/files/usr}"

AVRDUDE_VERSION="8.3"
AVRDUDE_SHA256="6c6fe3606f2ef331e502fb9c1d418ba09eb9705e811efbe18259025a9787ee3d"
AVRDUDE_URL="https://codeload.github.com/avrdudes/avrdude/tar.gz/refs/tags/v${AVRDUDE_VERSION}"

work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT

archive="$work/avrdude-${AVRDUDE_VERSION}.tar.gz"
if [[ -n "${AVRDUDE_SOURCE_ARCHIVE:-}" && -f "$AVRDUDE_SOURCE_ARCHIVE" ]]; then
    cp "$AVRDUDE_SOURCE_ARCHIVE" "$archive"
elif [[ -f "/tmp/v2_sources/avrdude-${AVRDUDE_VERSION}.tar.gz" ]]; then
    cp "/tmp/v2_sources/avrdude-${AVRDUDE_VERSION}.tar.gz" "$archive"
else
    curl --http1.1 -fsSL --retry 3 "$AVRDUDE_URL" -o "$archive"
fi
(cd "$work" && echo "${AVRDUDE_SHA256}  avrdude-${AVRDUDE_VERSION}.tar.gz" | sha256sum -c -)

src="$work/src"
mkdir -p "$src"
tar -xzf "$archive" --strip-components=1 -C "$src"

conf_installed=0

for bits in 32 64; do
    if [[ "$bits" == 32 ]]; then
        abi=armeabi-v7a
    else
        abi=arm64-v8a
    fi
    destdir="$root/fake_root_${bits}_bit"
    usr="$destdir$prefix"
    jni="$root/app/src/main/jniLibs/$abi"
    usb="$jni/libusb_1_0.so"
    ftdi="$jni/libftdi1_2.so"

    if [[ ! -f "$usb" || ! -f "$usr/include/libusb-1.0/libusb.h" ]]; then
        echo "Falta libusb o cabeceras en $usr / $jni" >&2
        exit 1
    fi
    if ! grep -aq ANDROID_USB_FD "$usb"; then
        echo "Se requiere libusb parcheada con ANDROID_USB_FD ($usb)" >&2
        exit 1
    fi

    # Enlaces temporales con el nombre SONAME esperado por el linker
    linkdir="$work/libs_${abi}"
    mkdir -p "$linkdir"
    ln -sf "$usb" "$linkdir/libusb-1.0.so"
    if [[ -f "$ftdi" ]]; then
        ln -sf "$ftdi" "$linkdir/libftdi1.so"
        ln -sf "$ftdi" "$linkdir/libftdi1.so.2"
    fi

    build_dir="$work/build_${abi}"
    extra_ldflags="-Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now -Wl,--no-as-needed -L${linkdir} -llog"
    if [[ "$abi" == armeabi-v7a ]]; then
        extra_ldflags="${extra_ldflags} -Wl,--allow-shlib-undefined"
    fi

    cmake_args=(
        -S "$src" -B "$build_dir" -G Ninja
        -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake"
        -DANDROID_ABI="$abi"
        -DANDROID_PLATFORM=android-24
        -DCMAKE_BUILD_TYPE=MinSizeRel
        -DCMAKE_C_FLAGS="-fPIE -I${usr}/include -I${usr}/include/libusb-1.0 -I${usr}/include/libftdi1"
        -DCMAKE_EXE_LINKER_FLAGS="-pie ${extra_ldflags}"
        -DCMAKE_FIND_ROOT_PATH="$usr;$linkdir"
        -DCMAKE_FIND_ROOT_PATH_MODE_LIBRARY=BOTH
        -DCMAKE_FIND_ROOT_PATH_MODE_INCLUDE=BOTH
        -DCMAKE_REQUIRED_INCLUDES="$usr/include"
        -DHAVE_LIBUSB_1_0="$linkdir/libusb-1.0.so"
        -DHAVE_LIBUSB_1_0_LIBUSB_H=1
        -DHAVE_LIBUSB=OFF
        -DHAVE_LIBUSB_WIN32=OFF
        -DHAVE_LIBELF=OFF
        -DHAVE_LIBHIDAPI=OFF
        -DHAVE_LIBREADLINE=OFF
        -DHAVE_LIBSERIALPORT=OFF
        -DHAVE_LIBFTDI=OFF
        -DBUILD_DOC=OFF
        -DHAVE_LINUXGPIO=OFF
        -DHAVE_LINUXSPI=OFF
        -DHAVE_PARPORT=OFF
        -DFORCE_DISABLE_PYTHON_SUPPORT=ON
        -DUSE_EXTERNAL_LIBS=OFF
        -DBUILD_SHARED_LIBS=OFF
    )
    if [[ -f "$ftdi" && -f "$usr/include/libftdi1/ftdi.h" ]]; then
        cmake_args+=(
            -DHAVE_LIBFTDI1="$linkdir/libftdi1.so"
        )
    else
        cmake_args+=(-DHAVE_LIBFTDI1=OFF)
    fi

    "$cmake_bin" "${cmake_args[@]}"
    "$cmake_bin" --build "$build_dir" --target avrdude conf -j"$(nproc)"

    bin="$build_dir/src/avrdude"
    "$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-all "$bin"
    patchelf --remove-rpath "$bin"

    export LC_ALL=C
    readelf -h "$bin" | grep -E "Class:.*ELF$bits$"
    readelf -h "$bin" | grep -E 'Machine:.*(AArch64|ARM)$'
    readelf -lW "$bin" | grep -E '/system/bin/linker(64)?\]'
    readelf -lW "$bin" | awk '$1 == "LOAD" {n++; if ($NF != "0x4000") bad=1} END {exit !n || bad}'
    dynamic="$(readelf -d "$bin")"
    if grep -E 'RPATH|RUNPATH' <<< "$dynamic"; then
        echo "Error: RPATH/RUNPATH detectado en $bin" >&2
        exit 1
    fi
    grep -Fq '[libusb-1.0.so]' <<< "$dynamic"

    if [[ "${INSTALL_JNILIBS:-1}" == "1" ]]; then
        install -m 0755 "$bin" "$jni/libavrdude_bin.so"
    fi
    mkdir -p "$usr/bin"
    install -m 0755 "$bin" "$usr/bin/avrdude"
    echo "✅ AVRDUDE ${AVRDUDE_VERSION} compilado para $abi -> $jni/libavrdude_bin.so"

    if [[ "$conf_installed" == "0" && -f "$build_dir/src/avrdude.conf" ]]; then
        mkdir -p "$root/app/src/main/assets/avrdude"
        install -m 0644 "$build_dir/src/avrdude.conf" "$root/app/src/main/assets/avrdude/avrdude.conf"
        install -m 0644 "$src/COPYING" "$root/app/src/main/assets/avrdude/COPYING"
        cat > "$root/app/src/main/assets/avrdude/NOTICE.txt" <<EOF
AVRDUDE ${AVRDUDE_VERSION} | armeabi-v7a / arm64-v8a
GNU GPL v2 or later (see COPYING).
Source: ${AVRDUDE_URL}
SHA-256: ${AVRDUDE_SHA256}
Built with Android NDK API 24 and Flash SPI Tool patched libusb-1.0.so (ANDROID_USB_FD).
Configuration file avrdude.conf matches this exact revision.
EOF
        conf_installed=1
    fi
done
