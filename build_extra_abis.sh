#!/usr/bin/env bash
# Compilación cruzada limpia de los 8 motores Android con NDK r30 (16 KiB en las 5 ABI).
set -euo pipefail
root="$(cd "$(dirname "$0")" && pwd)"
cd "$root"
export LC_ALL=C
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-${ANDROID_SDK_ROOT:-/tmp/android-sdk}/ndk/30.0.14904198}"
export NATIVE_BUILD_DIR="${NATIVE_BUILD_DIR:-/tmp/flash-ndk-$UID}"
export APP_PREFIX=/data/data/com.diamon.curso/files/usr
tools="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
source "$root/tools/ndk/abi.sh"
jobs=${JOBS:-4}
flashrom_only=0
if [[ ${1:-} == --flashrom-only ]]; then
    flashrom_only=1
    shift
fi
cache="$NATIVE_BUILD_DIR/sources"
mkdir -p "$cache"
required_tools=("$tools/clang" meson ninja pkg-config patchelf make patch perl)
if (( ! flashrom_only )); then required_tools+=(git flex bison m4); fi
for tool in "${required_tools[@]}"; do
    command -v "$tool" >/dev/null || { echo "Falta $tool" >&2; exit 1; }
done

fetch() {
    local file="$cache/$1.tgz"
    if [[ ! -f "$file" ]]; then
        curl --retry 3 -fsSL "$2" -o "$file.part"
        echo "$3  $file.part" | sha256sum -c -
        mv "$file.part" "$file"
    fi
    echo "$3  $file" | sha256sum -c -
}
github=https://codeload.github.com
fetch usb "$github/libusb/libusb/tar.gz/2958bdbadeb37a5476b104d3feab9fb48db7840e" 1fdcbd06c5e302880b37644ce95e6dc89fa35ef41433413813121bfb33f08855
fetch ftdi "$github/mcuee/libftdi/tar.gz/92d657bcb543a9622947d984d4a8e725fb680e8c" 03e4c439b902817912dd6d6e48baceae89b92c08867cb78745349c28b72fe17c
fetch jay https://gitlab.zapb.de/libjaylink/libjaylink/-/archive/0.5.0/libjaylink-0.5.0.tar.gz 235b12d161b29d813026704f335536a6a916646ea2058302e4ca45ca2cd81325
fetch flash "$github/flashrom/flashrom/tar.gz/430e63871e330b4e1be9f381c15d9e8c1f50c1ca" 94307bb779e34558d1d8325ed3c05c8468723129035d98a30dcb0cc943db9707
fetch openssl "https://github.com/openssl/openssl/releases/download/openssl-3.5.10/openssl-3.5.10.tar.gz" 809c73022dfbda5dc7c6c6908cb838d59cbbace61c02f4e6b5cbf0b3c456ca03
fetch pci "$github/pciutils/pciutils/tar.gz/refs/tags/v3.15.0" 06f467642057599acf396bc17340452fac3308f1e08be19e0c32587e42d7017b
if (( ! flashrom_only )); then
    fetch ch341 "$github/command-tab/ch341eeprom/tar.gz/d32916e1c5622c378d8985ef9a46426ca6119f13" 3047dac4f58804211669e2e05dd3102db9fb6f7fa7da03386fc92ac46047ca0f
    fetch ch347 "$github/minkione/ch347eeprom/tar.gz/69070ca5c905258ce9c7b270cb9c7ee6869ff626" 97714f59c7d41394a21d89a62a2eb592269f9814d85594041e408ee90f770edd
    fetch avr "$github/avrdudes/avrdude/tar.gz/refs/tags/v8.3" 6c6fe3606f2ef331e502fb9c1d418ba09eb9705e811efbe18259025a9787ee3d
    fetch esp "$github/espressif/esp-serial-flasher/tar.gz/refs/tags/v2.2.0" a09913c27a6b2e3ff96026d64b1e96ed78065ddc81a240a3ee43280ddaebd38d
    mini=${MINIPRO_SRC:-$HOME/minipro_native}
    rev=3e2f4911fa86f72a57ae0ace777342e75da5e7cc
    if ! git -C "$mini" cat-file -e "$rev^{commit}" 2>/dev/null; then
        mini="$cache/minipro"
        git init -q "$mini"
        git -C "$mini" fetch --depth 1 https://gitlab.com/DavidGriffith/minipro.git "$rev"
    fi
fi

pc_file() {
    cat > "$lib/pkgconfig/$1.pc" <<EOF
Name: $1
Description: $1 Android $abi
Version: $2
Libs: -L$lib -l$3
Cflags: -I$inc/$1
EOF
}

build_abi() (
    select_android_abi "$1"
    work=$(mktemp -d "$NATIVE_BUILD_DIR/$abi.XXXXXX")
    trap 'rm -rf -- "$work"' EXIT
    export JNI_OUTPUT="$work/out" ANDROID_ABIS="$abi" INSTALL_ASSETS=0
    out="$JNI_OUTPUT/$abi"
    inc="$destdir$APP_PREFIX/include"
    lib="$destdir$APP_PREFIX/lib"
    mkdir -p "$inc"/{pci,libusb-1.0,libftdi1} "$lib/pkgconfig" "$out" "$work/mini"
    for dep in usb ftdi jay flash pci openssl; do
        mkdir "$work/$dep"
        tar xf "$cache/$dep.tgz" --strip-components=1 -C "$work/$dep"
    done
    if (( ! flashrom_only )); then
        git -C "$mini" archive "$rev" | tar xf - -C "$work/mini"
    fi
    cc="$tools/$target-clang"
    cflags="-Oz -fPIC -fstack-protector-strong -D_FORTIFY_SOURCE=2 -ffile-prefix-map=$work=. -I$inc -I$inc/libusb-1.0 -I$inc/libftdi1"
    ldflags="-L$lib -Wl,-z,max-page-size=16384,-z,relro,-z,now -Wl,--build-id=sha1"
    export PKG_CONFIG_LIBDIR="$lib/pkgconfig" PKG_CONFIG_PATH=
    cat > "$work/android.ini" <<EOF
[binaries]
c = '$cc'
ar = '$tools/llvm-ar'
strip = '$tools/llvm-strip'
pkg-config = 'pkg-config'
[properties]
needs_exe_wrapper = true
[host_machine]
system = 'android'
cpu_family = '$cpu'
cpu = '$cpu'
endian = 'little'
EOF
    (
        cd "$work/usb/libusb"
        python3 "$root/tools/ndk/patch_libusb.py"
        sh ../build-aux/gen-describe.sh .. version_describe.h
        cp libusb.h "$inc/libusb-1.0"
        "$cc" $cflags -fvisibility=hidden -pthread -shared -I../android -I. -Ios \
            core.c descriptor.c hotplug.c io.c sync.c strerror.c \
            os/{linux_usbfs,events_posix,threads_posix,linux_netlink}.c \
            $ldflags -llog -Wl,-soname,libusb-1.0.so -o "$lib/libusb-1.0.so"
    )
    grep -aq ANDROID_USB_FD "$lib/libusb-1.0.so"
    cp "$lib/libusb-1.0.so" "$out/libusb_1_0.so"
    pc_file libusb-1.0 1.0.30 usb-1.0
    pc_file zlib 1.2.11 z
    (
        cd "$work/ftdi/src"
        sed -e 's/@MAJOR_VERSION@/1/g;s/@MINOR_VERSION@/6/g;s/@VERSION_STRING@/1.6rc1/g;s/@SNAPSHOT_VERSION@/92d657b/g' \
            ftdi_version_i.h.in > ftdi_version_i.h
        cp ftdi.h "$inc/libftdi1"
        "$cc" $cflags -shared ftdi.c ftdi_stream.c $ldflags -lusb-1.0 -Wl,-soname,libftdi1.so.2 -o "$lib/libftdi1.so"
    )
    cp "$lib/libftdi1.so" "$out/libftdi1_2.so"
    ln -sf libftdi1.so "$lib/libftdi1.so.2"
    pc_file libftdi1 1.6 ftdi1
    (
        cd "$work/pci"
        patch -p0 < "$root/tools/pciutils/android-api24.patch"
        # El NDK no proporciona acceso directo a los puertos de configuración PCI.
        sed -i 's/-lresolv//g;s/i?86|x86_64)/no_android_port_io)/g' lib/configure
        make -j"$jobs" PREFIX="$APP_PREFIX" HOST="$cpu-linux" CC="$cc" CFLAGS="$cflags -fvisibility=hidden" \
            LDFLAGS="$ldflags" ZLIB=yes DNS=yes LIBRESOLV="" LIBKMOD=no HWDB=no SHARED=yes lspci setpci pcilmr
        cp lib/*.h "$inc/pci"
        cp lib/libpci.so.3.15.0 "$lib/libpci.so"
        cp "$lib/libpci.so" "$out/libpci_3.so"
        for bin in lspci setpci pcilmr; do cp "$bin" "$out/lib$bin.so"; done
    )
    pc_file libpci 3.15.0 pci
    case "$abi" in
        armeabi-v7a) ssl_target=android-arm ;;
        arm64-v8a) ssl_target=android-arm64 ;;
        x86) ssl_target=android-x86 ;;
        x86_64) ssl_target=android-x86_64 ;;
        riscv64) ssl_target=android-riscv64 ;;
    esac
    (
        cd "$work/openssl"
        ANDROID_NDK_ROOT="$ANDROID_NDK_HOME" PATH="$tools:$PATH" \
            ./Configure "$ssl_target" "-D__ANDROID_API__=$api" \
                no-shared no-apps no-tests no-docs no-dso no-engine no-legacy \
                "--prefix=$destdir$APP_PREFIX" --libdir=lib \
                -Oz -fPIC -ffunction-sections -fdata-sections -fstack-protector-strong -D_FORTIFY_SOURCE=2
        ANDROID_NDK_ROOT="$ANDROID_NDK_HOME" PATH="$tools:$PATH" make -j"$jobs" build_generated
        ANDROID_NDK_ROOT="$ANDROID_NDK_HOME" PATH="$tools:$PATH" make -j"$jobs" libcrypto.a
        cp -r include/openssl "$inc/"
        cp libcrypto.a "$lib/libcrypto.a"
    )
    cat > "$lib/pkgconfig/libcrypto.pc" <<EOF
Name: OpenSSL-libcrypto
Description: OpenSSL 3.5.10 libcrypto Android $abi
Version: 3.5.10
Libs: -L$lib -lcrypto -ldl
Cflags: -I$inc
EOF
    (
        export CFLAGS="$cflags -ffunction-sections -fdata-sections" LDFLAGS="$ldflags -Wl,--gc-sections"
        cd "$work/jay"
        meson setup build --cross-file "$work/android.ini" --prefix="$destdir$APP_PREFIX" --libdir=lib -Dwerror=false
        meson install -C build
        cp "$lib/libjaylink.so" "$out/libjaylink.so"
        cd "$work/flash"
        patch --batch --fuzz=0 -p1 < "$root/tools/ndk/flashrom-serprog-progress.patch"
        python3 "$root/tools/ndk/patch_flashrom.py"
        python3 "$root/patch_flashrom_legacy.py" "$PWD"
        meson setup build --cross-file "$work/android.ini" --prefix="$APP_PREFIX" --libdir=lib \
            -Dtests=disabled -Dwerror=false -Duse_git_version=disabled -Dprogrammer=all -Drpmc=enabled
        meson compile -j "$jobs" -C build
        cp build/flashrom "$out/libflashrom_bin.so"
        cp build/libflashrom.so "$out/libflashrom_1.so"
        if (( flashrom_only )); then exit 0; fi
        cd "$work/mini"
        make -j"$jobs" minipro PREFIX="$APP_PREFIX" DESTDIR= CC="$cc" GIT_HASH="$rev"
        cp minipro "$out/libminipro_bin.so"
    )
    if (( flashrom_only )); then
        # Las dependencias se usan para enlazar. Conserva las ya empaquetadas y
        # todos los demás motores aun cuando el destino sea el directorio JNI.
        mkdir -p "$work/flashrom-only"
        mv "$out/libflashrom_bin.so" "$out/libflashrom_1.so" "$work/flashrom-only/"
        out="$work/flashrom-only"
    elif [[ "$abi" == riscv64 ]]; then
        cmake_bin="${CMAKE_BIN:-${ANDROID_SDK_ROOT:-/tmp/android-sdk}/cmake/4.1.2/bin/cmake}"
        "$cmake_bin" -S app/src/main/cpp -B "$work/jni" -G Ninja \
            -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
            -DANDROID_ABI="$abi" -DANDROID_PLATFORM="android-$api" -DCMAKE_BUILD_TYPE=MinSizeRel
        "$cmake_bin" --build "$work/jni" -j "$jobs"
        cp "$work/jni/libcurso.so" "$work/jni/libdatastore_shared_counter.so" "$out/"
    fi
    for binary in "$out"/*.so; do
        "$tools/llvm-strip" --strip-unneeded "$binary"
        patchelf --remove-rpath "$binary"
    done
    if (( ! flashrom_only )); then
        for adapter in ch341 ch347 ft232h; do
            ANDROID_ABI="$abi" DESTDIR="$destdir" CC="$cc" CXX="$tools/$target-clang++" ELF_MACHINE="$machine" \
                EEPROM_SOURCE_ARCHIVE="$cache/$adapter.tgz" bash tools/eeprom24/build.sh "${adapter}eeprom"
            cp "$destdir$APP_PREFIX/bin/${adapter}eeprom" "$out/lib${adapter}eeprom.so"
        done
        bash tools/memtool/build.sh
        ESPFLASHER_SOURCE_ARCHIVE="$cache/esp.tgz" bash tools/espflasher/build.sh
        AVRDUDE_SOURCE_ARCHIVE="$cache/avr.tgz" bash tools/avrdude/build.sh
    fi
    for binary in "$out"/*.so; do
        readelf -h "$binary" | grep -E "Machine:.*$machine$"
        readelf -lW "$binary" | awk '$1 == "LOAD" {n++; if ($NF != "0x4000") bad=1} END {exit !n || bad}'
        if readelf -d "$binary" | grep -E 'RPATH|RUNPATH'; then exit 1; fi
    done
    if [[ "$abi" == riscv64 && $flashrom_only == 0 ]]; then python3 tools/ndk/check_elf.py "$out"; fi
    mkdir -p "$jni"
    if [[ "$abi" != riscv64 && $flashrom_only == 0 ]]; then
        rm -f "$jni"/*.so
    fi
    install -m 0755 "$out"/*.so "$jni/"
    echo "$abi -> $jni"
)

if (( $# == 0 )); then set -- armeabi-v7a arm64-v8a x86 x86_64; fi
for arch in "$@"; do
    case "$arch" in
        armeabi-v7a|arm64-v8a|x86|x86_64) build_abi "$arch" ;;
        riscv64)
            staging="$NATIVE_BUILD_DIR/experimental"
            if (( flashrom_only )); then staging="$NATIVE_BUILD_DIR/flashrom-only"; fi
            JNI_OUTPUT="$staging" build_abi "$arch"
            # Gradle reconstruye las dos bibliotecas JNI del proyecto.
            abiDir="${JNI_OUTPUT:-$root/app/src/main/jniLibs}/riscv64"
            mkdir -p "$abiDir"
            for binary in "$staging/riscv64/"*.so; do
                case "${binary##*/}" in libcurso.so|libdatastore_shared_counter.so) continue ;; esac
                install -m 0755 "$binary" "$abiDir/"
            done
            ;;
        *) echo 'Uso: bash build_extra_abis.sh [--flashrom-only] [armeabi-v7a arm64-v8a x86 x86_64 riscv64]' >&2; exit 2 ;;
    esac
done
