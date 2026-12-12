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
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

APP_PREFIX="${APP_PREFIX:-/data/data/com.diamon.curso/files/usr}"
DESTDIR="${DESTDIR:-$HOME/fake_root}"
FAKE_USR="$DESTDIR$APP_PREFIX"
TMX_PREFIX="${PREFIX:-/data/data/com.termux/files/usr}"

LIBJAYLINK_VERSION="${LIBJAYLINK_VERSION:-0.5.0}"
TARGET_HOST="${TARGET_HOST:-aarch64-linux-android}"
JOBS="${JOBS:-$(nproc)}"

export APP_PREFIX DESTDIR FAKE_USR
export CC="${CC:-clang}"
export CXX="${CXX:-clang++}"

# ==========================================
# 1. DEPENDENCIAS
# ==========================================
echo "Instalando dependencias de compilación de libjaylink..."
if command -v pkg >/dev/null 2>&1; then
    pkg install -y clang make git autoconf automake libtool pkg-config
fi

for tool in "$CC" make git autoconf automake libtool pkg-config; do
    if ! command -v "$tool" >/dev/null 2>&1; then
        echo "Error: falta la herramienta '$tool'." >&2
        exit 1
    fi
done

# ==========================================
# 2. DEPENDENCIA: LIBUSB
# ==========================================
if [ ! -e "$FAKE_USR/lib/libusb-1.0.so" ]; then
    echo "libusb no está instalado en $DESTDIR; compilándolo primero..."
    "$SCRIPT_DIR/build_libusb_custom.sh"
fi

# ==========================================
# 3. CÓDIGO FUENTE
# ==========================================
echo "Descargando libjaylink $LIBJAYLINK_VERSION..."
rm -rf "$HOME/libjaylink"
git clone --depth 1 --branch "$LIBJAYLINK_VERSION" \
    https://gitlab.zapb.de/libjaylink/libjaylink.git "$HOME/libjaylink"

cd "$HOME/libjaylink"

echo "Generando el script configure..."
./autogen.sh

# ==========================================
# 4. CONFIGURACIÓN
# ==========================================
echo "Configurando libjaylink..."

COMMON_CFLAGS="-fPIC -Oz -flto -fstack-protector-strong -D_FORTIFY_SOURCE=2 -ffile-prefix-map=$DESTDIR= -I$FAKE_USR/include -I$FAKE_USR/include/libusb-1.0 -I$TMX_PREFIX/include"
COMMON_LDFLAGS="-flto -Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now -L$FAKE_USR/lib -L$TMX_PREFIX/lib"

export CFLAGS="$COMMON_CFLAGS"
export CPPFLAGS="$COMMON_CFLAGS"
export LDFLAGS="$COMMON_LDFLAGS"
export PKG_CONFIG_PATH="$FAKE_USR/lib/pkgconfig:$TMX_PREFIX/lib/pkgconfig:${PKG_CONFIG_PATH:-}"

./configure \
    --prefix="$APP_PREFIX" \
    --host="$TARGET_HOST" \
    --enable-shared \
    --enable-static

# ==========================================
# 5. COMPILACIÓN E INSTALACIÓN
# ==========================================
echo "Compilando libjaylink..."
make -j"$JOBS"

echo "Instalando en $DESTDIR..."
make install DESTDIR="$DESTDIR"

# ==========================================
# 6. VERIFICACIÓN FINAL
# ==========================================
echo
echo "=== Compilación de libjaylink $LIBJAYLINK_VERSION Exitosa ==="
ls -lh "$FAKE_USR/lib"/libjaylink* || true

echo
echo "=== Dependencias de libjaylink.so ==="
readelf -d "$FAKE_USR/lib/libjaylink.so" | grep NEEDED || true

echo
echo "=== Alineación 16KB en libjaylink.so ==="
readelf -l "$FAKE_USR/lib/libjaylink.so" | grep LOAD || true
