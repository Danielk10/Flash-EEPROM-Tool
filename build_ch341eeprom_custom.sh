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

# Commit de master fijado para que la compilación sea reproducible.
# (command-tab/ch341eeprom reporta la versión 0.5 en su código).
CH341EEPROM_VERSION="${CH341EEPROM_VERSION:-d32916e1c5622c378d8985ef9a46426ca6119f13}"
JOBS="${JOBS:-$(nproc)}"

export APP_PREFIX DESTDIR FAKE_USR
export CC="${CC:-clang}"
export CXX="${CXX:-clang++}"

# ==========================================
# 1. DEPENDENCIAS
# ==========================================
echo "Instalando dependencias de compilación de ch341eeprom..."
if command -v pkg >/dev/null 2>&1; then
    pkg install -y clang make git pkg-config patchelf
fi

for tool in "$CC" make git patchelf; do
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
echo "Descargando ch341eeprom ($CH341EEPROM_VERSION)..."
rm -rf "$HOME/ch341eeprom"
git init -q "$HOME/ch341eeprom"
git -C "$HOME/ch341eeprom" remote add origin https://github.com/command-tab/ch341eeprom.git
git -C "$HOME/ch341eeprom" fetch -q --depth 1 origin "$CH341EEPROM_VERSION"
git -C "$HOME/ch341eeprom" checkout -q FETCH_HEAD

cd "$HOME/ch341eeprom"

# ==========================================
# 4. COMPILACIÓN
# ==========================================
echo "Compilando ch341eeprom para Android..."

COMMON_CFLAGS="-fPIE -Oz -flto -fstack-protector-strong -D_FORTIFY_SOURCE=2 -ffile-prefix-map=$DESTDIR= -I$FAKE_USR/include -I$FAKE_USR/include/libusb-1.0 -I$TMX_PREFIX/include"
COMMON_LDFLAGS="-pie -flto -Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now -L$FAKE_USR/lib -L$TMX_PREFIX/lib -llog"

# shellcheck disable=SC2086
"$CC" $COMMON_CFLAGS -Wall \
    -o ch341eeprom ch341eeprom.c ch341funcs.c \
    $COMMON_LDFLAGS -lusb-1.0

# ==========================================
# 5. INSTALACIÓN
# ==========================================
echo "Instalando en $DESTDIR..."
mkdir -p "$FAKE_USR/bin" "$FAKE_USR/include"
install -m 0755 ch341eeprom "$FAKE_USR/bin/ch341eeprom"
install -m 0644 ch341eeprom.h "$FAKE_USR/include/ch341eeprom.h"

# Eliminar RUNPATH/RPATH embebido (/data/data/com.termux/...) para que el
# enlazador dinámico de Android resuelva libusb-1.0.so desde el runtime de la app.
patchelf --remove-rpath "$FAKE_USR/bin/ch341eeprom"

# ==========================================
# 6. VERIFICACIÓN FINAL
# ==========================================
CH341EEPROM_BIN="$FAKE_USR/bin/ch341eeprom"

echo
echo "=== Compilación de ch341eeprom Exitosa ==="
echo "Commit: $CH341EEPROM_VERSION"
ls -lh "$CH341EEPROM_BIN"

echo
echo "=== Cabecera ELF ==="
readelf -h "$CH341EEPROM_BIN" | grep -E 'Class:|Type:|Machine:' || true

echo
echo "=== Dependencias dinámicas ==="
readelf -d "$CH341EEPROM_BIN" | grep NEEDED || true

echo
echo "=== Verificación de RPATH/RUNPATH ==="
if readelf -d "$CH341EEPROM_BIN" | grep -E 'RPATH|RUNPATH' >/dev/null; then
    echo "Error: ch341eeprom conserva RPATH/RUNPATH embebido." >&2
    readelf -d "$CH341EEPROM_BIN" | grep -E 'RPATH|RUNPATH' >&2
    exit 1
fi
echo "Sin RPATH/RUNPATH embebido."

echo
echo "=== Alineación 16KB ==="
readelf -l "$CH341EEPROM_BIN" | grep LOAD || true

echo
echo "=== Verificación de identidad del binario ==="
# Evitamos 'strings | grep -q' directo: con pipefail el productor puede morir
# por SIGPIPE (141) al cerrar grep antes de tiempo.
CH341EEPROM_STRINGS="$(strings "$CH341EEPROM_BIN")"
if grep -q 'ch341eeprom - an i2c EEPROM programming tool' <<< "$CH341EEPROM_STRINGS"; then
    echo "Identidad ch341eeprom presente."
else
    echo "Error: no se encontró la cadena de identidad de ch341eeprom." >&2
    exit 1
fi

echo
echo "=== Prueba de ejecución (--help) ==="
CH341EEPROM_HELP="$(LD_LIBRARY_PATH="$FAKE_USR/lib:$TMX_PREFIX/lib" "$CH341EEPROM_BIN" -h 2>/dev/null || true)"
if grep -q '24c1024' <<< "$CH341EEPROM_HELP"; then
    echo "Ejecución correcta: ayuda mostrada."
else
    echo "Error: ch341eeprom no pudo ejecutarse con --help." >&2
    exit 1
fi
