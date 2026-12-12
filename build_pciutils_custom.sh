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
