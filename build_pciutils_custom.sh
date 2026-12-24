#!/bin/sh
# Termux no tiene /bin/bash ni /usr/bin/env; reejecutamos con bash.
if [ -z "${BASH_VERSION:-}" ]; then
    if [ -x /data/data/com.termux/files/usr/bin/bash ]; then
        exec /data/data/com.termux/files/usr/bin/bash "$0" "$@"
    fi
    exec bash "$0" "$@"
fi
set -euo pipefail

# ==========================================
# 0. RUTAS, VERSIONES Y VALORES POR DEFECTO
# ==========================================
APP_PREFIX="${APP_PREFIX:-/data/data/com.diamon.curso/files/usr}"
DESTDIR="${DESTDIR:-$HOME/fake_root}"
FAKE_USR="$DESTDIR$APP_PREFIX"

PCIUTILS_VERSION="${PCIUTILS_VERSION:-v3.15.0}"
JOBS="${JOBS:-$(nproc)}"

export APP_PREFIX DESTDIR FAKE_USR
export CC="${CC:-clang}"

# Reconstruir la biblioteca para las dos ABI con el mismo nivel mínimo que la app.
if [[ "${1:-}" == --ndk ]]; then
    : "${ANDROID_NDK_HOME:?Define ANDROID_NDK_HOME}"
    root="$(cd "$(dirname "$0")" && pwd)"
    tools="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
    tmp="$(mktemp -d)"
    trap 'rm -rf -- "$tmp"' EXIT
    if [[ -n "${PCIUTILS_ARCHIVE:-}" ]]; then
        cp "$PCIUTILS_ARCHIVE" "$tmp/pci.tar.gz"
    else
        curl --http1.1 -fsSL --retry 3 "https://codeload.github.com/pciutils/pciutils/tar.gz/refs/tags/$PCIUTILS_VERSION" -o "$tmp/pci.tar.gz"
    fi
    (cd "$tmp" && echo "06f467642057599acf396bc17340452fac3308f1e08be19e0c32587e42d7017b  pci.tar.gz" | sha256sum -c -)
    for bits in 32 64; do
        if [[ "$bits" == 32 ]]; then
            abi=armeabi-v7a arch=arm target=armv7a-linux-androideabi24
        else
            abi=arm64-v8a arch=aarch64 target=aarch64-linux-android24
        fi
        mkdir "$tmp/$abi"
        tar -xzf "$tmp/pci.tar.gz" -C "$tmp/$abi" --strip-components=1
        (
            cd "$tmp/$abi"
            patch -p0 < "$root/tools/pciutils/android-api24.patch"
            sed -i 's/-lresolv//g' lib/configure
            make -j"$JOBS" PREFIX="$APP_PREFIX" HOST="$arch-linux" CC="$tools/$target-clang" \
                CFLAGS="-fPIC -fvisibility=hidden -Oz -flto -fstack-protector-strong -D_FORTIFY_SOURCE=2" \
                LDFLAGS="-flto -Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now" \
                ZLIB=yes DNS=yes LIBRESOLV="" LIBKMOD=no HWDB=no SHARED=yes lib/libpci.so.3.15.0
            "$tools/llvm-strip" --strip-unneeded lib/libpci.so.3.15.0 -o "$tmp/$abi.so"
        )
        lib="$tmp/$abi.so"
        for name in libpci.so libpci_3.so libpci_3_15_0.so; do
            install -m 0755 "$lib" "$root/app/src/main/jniLibs/$abi/$name"
        done
        for name in libpci.so libpci.so.3 libpci.so.3.15.0; do
            install -m 0755 "$lib" "$root/fake_root_${bits}_bit$APP_PREFIX/lib/$name"
            if [[ "$bits" == 64 ]]; then
                install -m 0755 "$lib" "$root/fake_root$APP_PREFIX/lib/$name"
            fi
        done
    done
    exit 0
fi

# ==========================================
# 1. DEPENDENCIAS
# ==========================================
echo "Instalando dependencias de compilación de pciutils..."
if command -v pkg >/dev/null 2>&1; then
    pkg install -y clang make git zlib-static
fi

for tool in "$CC" make git; do
    if ! command -v "$tool" >/dev/null 2>&1; then
        echo "Error: falta la herramienta '$tool'." >&2
        exit 1
    fi
done

# ==========================================
# 2. CÓDIGO FUENTE
# ==========================================
echo "Descargando pciutils $PCIUTILS_VERSION..."
rm -rf "$HOME/pciutils"
git clone --depth 1 --branch "$PCIUTILS_VERSION" \
    https://github.com/pciutils/pciutils.git "$HOME/pciutils"

cd "$HOME/pciutils"

# Bionic expone res_query(), res_init() y __get_h_errno() desde libc,
# pero no existe una libresolv separada. pciutils agrega -lresolv en Linux;
# lo quitamos y dejamos LIBRESOLV vacío.
sed -i 's/-lresolv//g' lib/configure

# ==========================================
# 3. COMPILACIÓN
# ==========================================
echo "Compilando pciutils para Android (ZLIB y DNS)..."

# DNS=yes conserva la resolución de pci.ids vía DNS; los símbolos del
# resolver se resuelven desde libc (bionic).
# ZLIB=yes usa la zlib de Termux (también compilada para Android/arm64).
COMMON_CFLAGS="-fPIC -Oz -flto -fstack-protector-strong -D_FORTIFY_SOURCE=2 -ffile-prefix-map=$DESTDIR="
COMMON_LDFLAGS="-flto -Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now"

make clean || true

make -j"$JOBS" \
    PREFIX="$APP_PREFIX" \
    CC="$CC" \
    CFLAGS="$COMMON_CFLAGS" \
    LDFLAGS="$COMMON_LDFLAGS" \
    ZLIB=yes \
    DNS=yes \
    LIBRESOLV="" \
    SHARED=yes

# ==========================================
# 4. INSTALACIÓN Y VERIFICACIÓN
# ==========================================
echo "Instalando binarios y librerías en $DESTDIR..."

make install install-lib \
    DESTDIR="$DESTDIR" \
    PREFIX="$APP_PREFIX" \
    SHARED=yes

echo
echo "=== Compilación de pciutils $PCIUTILS_VERSION Exitosa ==="
ls -lh "$FAKE_USR/sbin/setpci"
ls -lh "$FAKE_USR/lib/libpci.so"

echo
echo "=== Dependencias dinámicas de setpci ==="
readelf -d "$FAKE_USR/sbin/setpci" | grep NEEDED || true

echo
echo "=== Dependencias dinámicas de libpci.so ==="
readelf -d "$FAKE_USR/lib/libpci.so" | grep NEEDED || true

echo
echo "=== Alineación 16KB en ejecutable setpci ==="
readelf -l "$FAKE_USR/sbin/setpci" | grep LOAD || true
