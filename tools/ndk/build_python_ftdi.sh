#!/usr/bin/env bash
# Compila libftdipp1 (C++), CPython 3.14.11 oficial (con libffi 3.5.2 y OpenSSL 3.5.10 estáticos
# y módulos C estándar integrados en libpython3_14.so) y el enlace SWIG pyftdi1 (_ftdi1 / ftdi1.py)
# para Android (100 % alineado a 16 KiB, sin RPATH/RUNPATH) en las ABI indicadas.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$root"
export LC_ALL=C
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-${ANDROID_SDK_ROOT:-/tmp/android-sdk}/ndk/30.0.14904198}"
export NATIVE_BUILD_DIR="${NATIVE_BUILD_DIR:-/tmp/flash-ndk-$UID}"
tools="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
jobs="${JOBS:-$(nproc)}"
source "$root/tools/ndk/abi.sh"

# Localizar SWIG (sistema o /tmp/abi-deps)
if command -v swig >/dev/null 2>&1; then
    SWIG_BIN="$(command -v swig)"
elif [[ -x /tmp/abi-deps/usr/bin/swig ]]; then
    SWIG_BIN="/tmp/abi-deps/usr/bin/swig"
    export SWIG_LIB="${SWIG_LIB:-/tmp/abi-deps/usr/share/swig4.0}"
else
    echo "ERROR: swig no encontrado en PATH ni en /tmp/abi-deps/usr/bin/swig" >&2
    exit 1
fi

cache="$NATIVE_BUILD_DIR/sources"
mkdir -p "$cache"
fetch() {
    local file="$cache/$1"
    if [[ ! -f "$file" ]]; then
        curl --retry 3 -fsSL "$2" -o "$file.part"
        echo "$3  $file.part" | sha256sum -c -
        mv "$file.part" "$file"
    fi
    echo "$3  $file" | sha256sum -c -
}

fetch Python-3.14.11.tgz "https://www.python.org/ftp/python/3.14.11/Python-3.14.11.tgz" f5ef0f2eee3292c1f4bc08318f5325fa1fbb050d1f1182ec44f261492281a1c4
fetch libffi-3.5.2.tar.gz "https://github.com/libffi/libffi/releases/download/v3.5.2/libffi-3.5.2.tar.gz" f3a3082a23b37c293a4fcd1053147b371f2ff91fa7ea1b2a52e335676bac82dc
fetch openssl.tgz "https://github.com/openssl/openssl/releases/download/openssl-3.5.10/openssl-3.5.10.tar.gz" 809c73022dfbda5dc7c6c6908cb838d59cbbace61c02f4e6b5cbf0b3c456ca03
fetch ftdi.tgz "https://codeload.github.com/mcuee/libftdi/tar.gz/92d657bcb543a9622947d984d4a8e725fb680e8c" 03e4c439b902817912dd6d6e48baceae89b92c08867cb78745349c28b72fe17c

# Asegurar intérprete Python 3.14.11 de host (--with-build-python)
HOST_PY="${HOST_PYTHON314:-}"
if [[ -z "$HOST_PY" ]]; then
    if [[ -x /tmp/v220/host-py/bin/python3 ]]; then
        HOST_PY="/tmp/v220/host-py/bin/python3"
    elif [[ -x "$NATIVE_BUILD_DIR/host-py314/bin/python3" ]]; then
        HOST_PY="$NATIVE_BUILD_DIR/host-py314/bin/python3"
    else
        echo "=== Compilando host build-python 3.14.11 ==="
        hwork=$(mktemp -d "$NATIVE_BUILD_DIR/host-py314-build.XXXXXX")
        trap 'rm -rf -- "$hwork"' EXIT
        mkdir -p "$hwork/src" "$hwork/build" "$NATIVE_BUILD_DIR/host-py314"
        tar xf "$cache/Python-3.14.11.tgz" --strip-components=1 -C "$hwork/src"
        (
            cd "$hwork/build"
            "$hwork/src/configure" --prefix="$NATIVE_BUILD_DIR/host-py314" --without-ensurepip --disable-test-modules >/dev/null
            make -j"$jobs" >/dev/null
            make install >/dev/null
        )
        rm -rf "$hwork"
        trap - EXIT
        HOST_PY="$NATIVE_BUILD_DIR/host-py314/bin/python3"
    fi
fi
"$HOST_PY" --version | grep -q 'Python 3\.14\.11'

verify_elf() {
    local out="$1" is_exe="$2"
    readelf -h "$out" | grep -E "Class:.*ELF$bits$" >/dev/null
    readelf -h "$out" | grep -E "Machine:.*$machine$" >/dev/null
    if [[ "$is_exe" == "1" ]]; then
        readelf -lW "$out" | grep -E "/system/bin/linker(64)?\]" >/dev/null
    fi
    readelf -lW "$out" | awk '$1 == "LOAD" {n++; if ($NF != "0x4000") bad=1} END {exit !n || bad}'
    if readelf -d "$out" | grep -E 'RPATH|RUNPATH'; then
        echo "ERROR: RPATH/RUNPATH encontrado en $out" >&2
        exit 1
    fi
}

build_one() (
    if [[ "$1" == riscv64 ]]; then
        export JNI_OUTPUT="$NATIVE_BUILD_DIR/experimental"
    fi
    select_android_abi "$1"
    dest="$root/app/src/main/jniLibs/$abi"
    usb="$dest/libusb_1_0.so"
    ftdi="$dest/libftdi1_2.so"
    test -f "$usb" && test -f "$ftdi" || { echo "Faltan libusb_1_0.so o libftdi1_2.so en $dest" >&2; exit 1; }

    case "$abi" in
        armeabi-v7a) gnu_host=arm-linux-androideabi; ssl_target=android-arm ;;
        arm64-v8a)   gnu_host=aarch64-linux-android; ssl_target=android-arm64 ;;
        x86)         gnu_host=i686-linux-android;    ssl_target=android-x86 ;;
        x86_64)      gnu_host=x86_64-linux-android;  ssl_target=android-x86_64 ;;
        riscv64)     gnu_host=riscv64-linux-android; ssl_target=android-riscv64 ;;
    esac

    work=$(mktemp -d "$NATIVE_BUILD_DIR/pyftdi-$abi.XXXXXX")
    trap 'rm -rf -- "$work"' EXIT
    mkdir -p "$work"/{ftdi,ffi,openssl,cpython,pybuild,prefix,libs}
    tar xf "$cache/ftdi.tgz" --strip-components=1 -C "$work/ftdi"
    tar xf "$cache/libffi-3.5.2.tar.gz" --strip-components=1 -C "$work/ffi"
    tar xf "$cache/openssl.tgz" --strip-components=1 -C "$work/openssl"
    tar xf "$cache/Python-3.14.11.tgz" --strip-components=1 -C "$work/cpython"
    # CPython 3.14 Lib/sysconfig aún no mapea riscv64 en la tabla de Android ABI.
    sed -i 's/"x86_64": "x86_64",/"x86_64": "x86_64",\n            "riscv64": "riscv64",/' \
        "$work/cpython/Lib/sysconfig/__init__.py"

    ln -sf "$usb" "$work/libs/libusb-1.0.so"
    ln -sf "$ftdi" "$work/libs/libftdi1.so"
    ln -sf "$ftdi" "$work/libs/libftdi1.so.2"

    cc="$tools/$target-clang"
    cxx="$tools/$target-clang++"
    ar="$tools/llvm-ar"
    ranlib="$tools/llvm-ranlib"
    strip="$tools/llvm-strip"
    readelf_bin="$tools/llvm-readelf"
    build_triplet="$(gcc -dumpmachine)"

    common_flags="-Oz -fPIC -D__BIONIC_NO_PAGE_SIZE_MACRO -fstack-protector-strong -D_FORTIFY_SOURCE=2 -ffile-prefix-map=$work=."
    if [[ "$abi" == armeabi-v7a ]]; then
        common_flags="$common_flags -march=armv7-a -mthumb"
    fi
    common_ldflags="-Wl,--build-id=sha1 -Wl,-z,max-page-size=16384,-z,relro,-z,now"

    # ── 1. libftdipp1_3.so (wrapper C++ de libftdi1) ────────────────────
    echo "=== [$abi] 1/4 Compilando libftdipp1_3.so ==="
    ftdipp_ldflags="$common_ldflags -static-libstdc++ -Wl,--gc-sections -Wl,-soname,libftdipp1.so.3 -L$work/libs"
    if [[ "$abi" == armeabi-v7a ]]; then
        ftdipp_ldflags="$ftdipp_ldflags -Wl,--allow-shlib-undefined"
    fi
    "$cxx" $common_flags -std=c++17 -ffunction-sections -fdata-sections -shared \
        -I"$work/ftdi/src" -I"$work/ftdi/ftdipp" -I"$root/app/src/main/cpp/include/libusb-1.0" \
        "$work/ftdi/ftdipp/ftdi.cpp" $ftdipp_ldflags \
        -Wl,--no-as-needed -lftdi1 -lusb-1.0 -o "$work/libftdipp1_3.so"
    "$strip" --strip-unneeded "$work/libftdipp1_3.so"
    verify_elf "$work/libftdipp1_3.so" 0

    # ── 2. libffi 3.5.2 (estático) + OpenSSL 3.5.10 (estático, cacheado por ABI) ─
    dep_cache="$NATIVE_BUILD_DIR/pydeps/$abi"
    if [[ ! -f "$dep_cache/lib/libffi.a" || ! -f "$dep_cache/lib/libssl.a" || ! -f "$dep_cache/lib/libcrypto.a" ]]; then
        echo "=== [$abi] 2/4 Compilando libffi 3.5.2 y OpenSSL 3.5.10 estáticos ==="
        rm -rf "$dep_cache"
        mkdir -p "$dep_cache/include" "$dep_cache/lib"
        (
            cd "$work/ffi"
            CC="$cc" CXX="$cxx" AR="$ar" RANLIB="$ranlib" \
            CFLAGS="$common_flags -ffunction-sections -fdata-sections" \
            LDFLAGS="$common_ldflags" \
            ./configure --host="$gnu_host" --build="$build_triplet" \
                --prefix="$dep_cache" --disable-shared --enable-static --disable-docs >/dev/null
            make -j"$jobs" >/dev/null
            make install >/dev/null
        )
        (
            cd "$work/openssl"
            ANDROID_NDK_ROOT="$ANDROID_NDK_HOME" PATH="$tools:$PATH" \
            ./Configure "$ssl_target" "-D__ANDROID_API__=$api" \
                no-shared no-apps no-tests no-docs no-dso no-engine no-legacy \
                "--prefix=$dep_cache" --libdir=lib \
                $common_flags -ffunction-sections -fdata-sections >/dev/null
            ANDROID_NDK_ROOT="$ANDROID_NDK_HOME" PATH="$tools:$PATH" make -j"$jobs" build_generated >/dev/null
            ANDROID_NDK_ROOT="$ANDROID_NDK_HOME" PATH="$tools:$PATH" make -j"$jobs" libcrypto.a libssl.a >/dev/null
            cp -r include/openssl "$dep_cache/include/"
            cp libcrypto.a libssl.a "$dep_cache/lib/"
        )
    else
        echo "=== [$abi] 2/4 Reutilizando caché estático libffi 3.5.2 + OpenSSL 3.5.10 ==="
    fi
    cp -a "$dep_cache/." "$work/prefix/"
    if [[ -f "$work/prefix/lib/pkgconfig/libffi.pc" ]]; then
        sed -i "s|^prefix=.*|prefix=$work/prefix|" "$work/prefix/lib/pkgconfig/libffi.pc"
    fi

    # ── 3. CPython 3.14.11 (libpython3_14.so + libpython3_bin.so) ───────
    echo "=== [$abi] 3/4 Compilando CPython 3.14.11 (módulos C estáticos en libpython3_14.so) ==="
    # Desactivar únicamente módulos de pruebas, GUI/ncurses y dbm/sqlite externos inexistentes.
    cat > "$work/pybuild/config.site" <<'EOF'
ac_cv_file__dev_ptmx=yes
ac_cv_file__dev_ptc=no
ac_cv_buggy_getaddrinfo=no
ac_cv_have_long_long_format=yes
EOF
    (
        cd "$work/pybuild"
        export CONFIG_SITE="$work/pybuild/config.site"
        export CC="$cc" CXX="$cxx" AR="$ar" RANLIB="$ranlib" READELF="$readelf_bin" STRIP="$strip"
        export PKG_CONFIG="pkg-config --define-prefix"
        export PKG_CONFIG_LIBDIR="$work/prefix/lib/pkgconfig"
        export PKG_CONFIG_PATH=""
        export CFLAGS="$common_flags -I$work/prefix/include"
        export CXXFLAGS="$CFLAGS"
        export LDFLAGS="$common_ldflags -Wl,--no-undefined -Wl,--exclude-libs,libcrypto.a -Wl,--exclude-libs,libssl.a -Wl,--exclude-libs,libffi.a -L$work/prefix/lib -lm"
        export MODULE_BUILDTYPE=static
        "$work/cpython/configure" \
            --host="$gnu_host" \
            --build="$build_triplet" \
            --with-build-python="$HOST_PY" \
            --prefix=/usr \
            --enable-shared \
            --without-static-libpython \
            --without-ensurepip \
            --disable-test-modules \
            --with-openssl="$work/prefix" \
            >/dev/null

        # Usar SONAME libpython3_14.so de forma nativa en lld (evita patchelf y mantiene 16 KiB exactos)
        make -j"$jobs" INSTSONAME=libpython3_14.so libpython3.14.so python pybuilddir.txt >/dev/null
    )

    pybdir="$(cat "$work/pybuild/pybuilddir.txt")"
    mkdir -p "$NATIVE_BUILD_DIR/sysconfigdata"
    for sc in "$work/pybuild/$pybdir"/_sysconfigdata_*.py; do
        test -f "$sc" || { echo "ERROR: falta _sysconfigdata en $work/pybuild/$pybdir" >&2; exit 1; }
        sed -E "s/'LDLIBRARY': 'libpython3\\.14\\.so'/'LDLIBRARY': 'libpython3_14.so'/g" \
            "$sc" > "$NATIVE_BUILD_DIR/sysconfigdata/$(basename "$sc")"
    done

    cp "$work/pybuild/libpython3_14.so" "$work/libpython3_14.so"
    cp "$work/pybuild/python" "$work/libpython3_bin.so"
    "$strip" --strip-unneeded "$work/libpython3_14.so"
    "$strip" --strip-unneeded "$work/libpython3_bin.so"
    verify_elf "$work/libpython3_14.so" 0
    verify_elf "$work/libpython3_bin.so" 1

    # Validar que SONAME y NEEDED estén limpios
    readelf -d "$work/libpython3_14.so" | grep -q 'SONAME.*\[libpython3_14\.so\]'
    readelf -d "$work/libpython3_bin.so" | grep -q 'NEEDED.*\[libpython3_14\.so\]'

    # ── 4. Enlace SWIG pyftdi1 (libpyftdi1.so + ftdi1.py) ───────────────
    echo "=== [$abi] 4/4 Compilando enlace SWIG pyftdi1 (libpyftdi1.so + ftdi1.py) ==="
    ln -sf "$work/libpython3_14.so" "$work/libs/libpython3_14.so"
    mkdir -p "$work/pyftdi"
    cp "$work/ftdi/python/ftdi1.i" "$work/pyftdi/ftdi1.i"
    "$SWIG_BIN" -python -I"$work/ftdi/src" -I"$root/app/src/main/cpp/include/libusb-1.0" \
        -o "$work/pyftdi/ftdi1_wrap.c" -outdir "$work/pyftdi" "$work/pyftdi/ftdi1.i"

    pyftdi_ldflags="$common_ldflags -Wl,--gc-sections -L$work/libs"
    if [[ "$abi" == armeabi-v7a ]]; then
        pyftdi_ldflags="$pyftdi_ldflags -Wl,--allow-shlib-undefined"
    fi
    "$cc" $common_flags -ffunction-sections -fdata-sections -shared \
        -DPyInt_AsUnsignedLongMask=PyLong_AsUnsignedLongMask \
        -I"$work/cpython/Include" -I"$work/pybuild" \
        -I"$work/ftdi/src" -I"$root/app/src/main/cpp/include/libusb-1.0" \
        "$work/pyftdi/ftdi1_wrap.c" $pyftdi_ldflags \
        -Wl,--no-as-needed -lpython3_14 -lftdi1 -lusb-1.0 -o "$work/libpyftdi1.so"
    "$strip" --strip-unneeded "$work/libpyftdi1.so"
    verify_elf "$work/libpyftdi1.so" 0
    readelf -Ws "$work/libpyftdi1.so" | grep -q 'PyInit__ftdi1'

    install -m 0755 "$work/libftdipp1_3.so" "$dest/libftdipp1_3.so"
    install -m 0755 "$work/libpython3_14.so" "$dest/libpython3_14.so"
    install -m 0755 "$work/libpython3_bin.so" "$dest/libpython3_bin.so"
    install -m 0755 "$work/libpyftdi1.so" "$dest/libpyftdi1.so"

    # Guardar ftdi1.py compartido (idéntico en todas las ABI)
    if [[ "${INSTALL_PYTHON_ASSETS:-1}" == "1" ]]; then
        assets_dir="$root/app/src/main/assets/python"
        mkdir -p "$assets_dir/site-packages"
        install -m 0644 "$work/pyftdi/ftdi1.py" "$assets_dir/site-packages/ftdi1.py"
    fi

    ls -lh "$dest/libftdipp1_3.so" "$dest/libpython3_14.so" "$dest/libpython3_bin.so" "$dest/libpyftdi1.so"
    echo "✅ [$abi] libftdipp1_3.so, libpython3_14.so, libpython3_bin.so y libpyftdi1.so compilados (16 KiB)"
)

package_stdlib_zip() {
    local assets_dir="$root/app/src/main/assets/python"
    local sc_dir="$NATIVE_BUILD_DIR/sysconfigdata"
    mkdir -p "$assets_dir/site-packages"
    local zwork
    zwork=$(mktemp -d "$NATIVE_BUILD_DIR/pyzip.XXXXXX")
    trap 'rm -rf -- "$zwork"' RETURN
    mkdir -p "$zwork/src"
    tar xf "$cache/Python-3.14.11.tgz" --strip-components=1 -C "$zwork/src" Python-3.14.11/Lib
    sed -i 's/"x86_64": "x86_64",/"x86_64": "x86_64",\n            "riscv64": "riscv64",/' \
        "$zwork/src/Lib/sysconfig/__init__.py"
    echo "=== Empaquetando biblioteca estándar Python 3.14 + _sysconfigdata -> assets/python/python314.zip ==="
    "$HOST_PY" - "$zwork/src/Lib" "$sc_dir" "$assets_dir/python314.zip" <<'PYEOF'
import glob, os, sys, zipfile
lib_dir, sc_dir, out_zip = sys.argv[1], sys.argv[2], sys.argv[3]
exclude_top = {
    "test", "idlelib", "tkinter", "turtledemo", "ensurepip",
    "pydoc_data", "venv", "lib2to3", "__pycache__",
}
tmp_zip = out_zip + ".tmp"
with zipfile.ZipFile(tmp_zip, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
    for root_dir, dirs, files in os.walk(lib_dir):
        rel_root = os.path.relpath(root_dir, lib_dir)
        parts = [] if rel_root == "." else rel_root.split(os.sep)
        if parts and parts[0] in exclude_top:
            dirs[:] = []
            continue
        dirs[:] = sorted(d for d in dirs if d != "__pycache__" and (parts or d not in exclude_top))
        for fname in sorted(files):
            if not fname.endswith(".py"):
                continue
            full = os.path.join(root_dir, fname)
            arc = fname if not parts else "/".join(parts + [fname])
            zi = zipfile.ZipInfo(arc, date_time=(2026, 1, 1, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            with open(full, "rb") as f:
                zf.writestr(zi, f.read(), compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
    sc_files = sorted(glob.glob(os.path.join(sc_dir, "_sysconfigdata_*.py")))
    for sc in sc_files:
        arc = os.path.basename(sc)
        zi = zipfile.ZipInfo(arc, date_time=(2026, 1, 1, 0, 0, 0))
        zi.compress_type = zipfile.ZIP_DEFLATED
        with open(sc, "rb") as f:
            zf.writestr(zi, f.read(), compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
os.replace(tmp_zip, out_zip)
print(f"python314.zip listo: {os.path.getsize(out_zip) / 1024 / 1024:.2f} MiB ({len(sc_files)} _sysconfigdata)")
PYEOF
}

if (( $# == 0 )); then set -- armeabi-v7a arm64-v8a x86 x86_64 riscv64; fi
first=1
for arch in "$@"; do
    if (( first == 1 )); then
        INSTALL_PYTHON_ASSETS=1 build_one "$arch"
        first=0
    else
        INSTALL_PYTHON_ASSETS=0 build_one "$arch"
    fi
done
package_stdlib_zip
