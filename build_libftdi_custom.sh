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

# Producción usa libftdi 1.6rc1 (libftdi1.so.2.6.0). No existe una etiqueta
# estable v1.6. El tag v1.6rc1 no incluye Ftdi::Context::set_module_detach_mode(),
# que sí exporta la librería de producción; el commit 92d657b (un día posterior)
# lo añade y mantiene la misma cadena de versión. Se fija el SHA para que la
# compilación sea reproducible.
#
# LIBFTDI_COMMIT acepta cualquier ref de git (SHA, tag o rama). Si se cambia,
# LIBFTDI_VERSION debe indicar la versión que imprimirá la librería.
LIBFTDI_COMMIT="${LIBFTDI_COMMIT:-92d657bcb543a9622947d984d4a8e725fb680e8c}"
LIBFTDI_VERSION="${LIBFTDI_VERSION:-1.6rc1}"
JOBS="${JOBS:-$(nproc)}"

export APP_PREFIX DESTDIR FAKE_USR
export CC="${CC:-clang}"
export CXX="${CXX:-clang++}"

# ==========================================
# 1. DEPENDENCIAS
# ==========================================
echo "Instalando dependencias de compilación de libftdi..."
if command -v pkg >/dev/null 2>&1; then
    pkg install -y clang make cmake git pkg-config libconfuse python swig doxygen
fi

for tool in "$CC" "$CXX" make cmake git pkg-config python3 doxygen; do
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
echo "Descargando libftdi $LIBFTDI_VERSION ($LIBFTDI_COMMIT)..."
rm -rf "$HOME/libftdi"
git init -q "$HOME/libftdi"
git -C "$HOME/libftdi" remote add origin https://github.com/mcuee/libftdi.git
git -C "$HOME/libftdi" fetch -q --depth 1 origin "$LIBFTDI_COMMIT"
git -C "$HOME/libftdi" checkout -q FETCH_HEAD

# SWIG 4.5 cambió SWIG_Python_AppendOutput() para recibir un tercer argumento.
# libftdi 1.5 usa la firma antigua; v1.6rc1 ya usa SWIG_AppendOutput().
SWIG_VERSION="$(swig -version 2>/dev/null | awk '/^SWIG Version/{print $3; exit}')"
case "$SWIG_VERSION" in
    4.5.*|4.[6-9].*|5.*) ;;
    *)
        echo "Error: se requiere SWIG >= 4.5 para las bindings de Python (instalado: ${SWIG_VERSION:-desconocido})." >&2
        exit 1
        ;;
esac

if grep -q 'SWIG_Python_AppendOutput' "$HOME/libftdi/python/ftdi1.i"; then
    echo "Adaptando bindings de Python a SWIG $SWIG_VERSION..."
    python3 - "$HOME/libftdi/python/ftdi1.i" << 'PY'
import re
import sys

path = sys.argv[1]
with open(path, "r", encoding="utf-8") as f:
    content = f.read()

content, count = re.subn(
    r"SWIG_Python_AppendOutput\(([^;]+)\)",
    lambda m: "SWIG_Python_AppendOutput(" + m.group(1) + ", 0)",
    content,
)

if count == 0:
    print("Error: no se encontraron llamadas a SWIG_Python_AppendOutput.", file=sys.stderr)
    raise SystemExit(1)

with open(path, "w", encoding="utf-8") as f:
    f.write(content)

print(f"  {count} llamadas adaptadas.")
PY
else
    echo "Las bindings de Python de $LIBFTDI_VERSION ya son compatibles con SWIG $SWIG_VERSION."
fi

mkdir -p "$HOME/libftdi/build"
cd "$HOME/libftdi/build"

# ==========================================
# 4. CONFIGURACIÓN CON CMAKE
# ==========================================
echo "Configurando libftdi..."

COMMON_CFLAGS="-fPIC -Oz -flto -fstack-protector-strong -D_FORTIFY_SOURCE=2 -ffile-prefix-map=$DESTDIR= -I$FAKE_USR/include -I$TMX_PREFIX/include -DPyInt_AsLong=PyLong_AsLong -DPyInt_AsUnsignedLongMask=PyLong_AsUnsignedLongMask -DPyInt_FromLong=PyLong_FromLong"
COMMON_CXXFLAGS="$COMMON_CFLAGS"
BASE_LDFLAGS="-flto -Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now -L$FAKE_USR/lib -L$TMX_PREFIX/lib -llog"
EXE_LDFLAGS="-pie $BASE_LDFLAGS"
SHARED_LDFLAGS="$BASE_LDFLAGS"

cmake .. \
    -Wno-dev \
    -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
    -DCMAKE_INSTALL_PREFIX="$APP_PREFIX" \
    -DCMAKE_C_COMPILER="$CC" \
    -DCMAKE_CXX_COMPILER="$CXX" \
    -DCMAKE_C_FLAGS="$COMMON_CFLAGS" \
    -DCMAKE_CXX_FLAGS="$COMMON_CXXFLAGS" \
    -DCMAKE_EXE_LINKER_FLAGS="$EXE_LDFLAGS" \
    -DCMAKE_SHARED_LINKER_FLAGS="$SHARED_LDFLAGS" \
    -DCMAKE_MODULE_LINKER_FLAGS="$SHARED_LDFLAGS" \
    -DCMAKE_PREFIX_PATH="$FAKE_USR;$TMX_PREFIX" \
    -DCMAKE_FIND_ROOT_PATH="$TMX_PREFIX;$FAKE_USR" \
    -DLIBUSB_INCLUDE_DIR="$FAKE_USR/include/libusb-1.0" \
    -DLIBUSB_LIBRARIES="$FAKE_USR/lib/libusb-1.0.so" \
    -DCONFUSE_INCLUDE_DIR="$TMX_PREFIX/include" \
    -DCONFUSE_LIBRARY="$TMX_PREFIX/lib/libconfuse.so" \
    -DBUILD_SHARED_LIBS=ON \
    -DFTDIPP=ON \
    -DPYTHON_BINDINGS=ON \
    -DDOCUMENTATION=ON \
    -DFTDI_EEPROM=ON \
    -DEXAMPLES=ON \
    -DBUILD_TESTS=OFF

# ==========================================
# 5. COMPILACIÓN E INSTALACIÓN
# ==========================================
echo "Compilando libftdi..."
make -j"$JOBS"

# Al cambiar de versión (por ejemplo v1.5 -> v1.6rc1), evita dejar la librería
# anterior y symlinks apuntando a ella.
echo "Limpiando instalación anterior de libftdi en $DESTDIR..."
rm -f "$FAKE_USR"/lib/libftdi1.so* "$FAKE_USR"/lib/libftdipp1.so* \
      "$FAKE_USR"/lib/libftdi1.a "$FAKE_USR"/lib/libftdipp1.a \
      "$FAKE_USR"/lib/pkgconfig/libftdi1.pc "$FAKE_USR"/lib/pkgconfig/libftdipp1.pc \
      "$FAKE_USR"/lib/python3.14/site-packages/*ftdi1* \
      "$FAKE_USR"/bin/ftdi_eeprom "$FAKE_USR"/bin/libftdi1-config
rm -rf "$FAKE_USR/include/libftdi1" "$FAKE_USR/include/libftdipp1" \
       "$FAKE_USR/share/doc/libftdi1" "$FAKE_USR/share/doc/libftdipp1" \
       "$FAKE_USR/lib/cmake/libftdi1"

echo "Instalando en $DESTDIR..."
make install DESTDIR="$DESTDIR"

# ==========================================
# 6. VERIFICACIÓN FINAL
# ==========================================
echo
echo "=== Compilación de libftdi $LIBFTDI_VERSION Exitosa ==="
ls -lh "$FAKE_USR/lib/"libftdi1* || true
ls -lh "$FAKE_USR/lib/"libftdipp1* || true
ls -lh "$FAKE_USR/lib/python3.14/site-packages/"*ftdi1* || true
ls -lh "$FAKE_USR/bin/ftdi_eeprom" || true

echo
echo "=== Versión instalada ==="
INSTALLED_VERSION="$(strings "$FAKE_USR/lib/libftdi1.so" | grep -E '^1\.[0-9]+(rc[0-9]+)?$' | head -1 || true)"
echo "${INSTALLED_VERSION:-desconocida}"
readelf -d "$FAKE_USR/lib/libftdi1.so" | grep SONAME || true
if [ "$INSTALLED_VERSION" != "$LIBFTDI_VERSION" ]; then
    echo "Error: se esperaba libftdi $LIBFTDI_VERSION y se instaló ${INSTALLED_VERSION:-una versión desconocida}." >&2
    exit 1
fi

echo
echo "=== API C++ requerida ==="
# Sin tubería directa a grep -q: con pipefail, nm puede morir por SIGPIPE (141)
# al cerrar grep la entrada antes de terminar de escribir.
FTDIPP_SYMS="$(nm -D --defined-only "$FAKE_USR/lib/libftdipp1.so")"
if grep -q 'set_module_detach_mode' <<< "$FTDIPP_SYMS"; then
    echo "Ftdi::Context::set_module_detach_mode presente"
else
    echo "Error: libftdipp1 no exporta Ftdi::Context::set_module_detach_mode." >&2
    exit 1
fi

echo
echo "=== Dependencias de libftdi1.so ==="
readelf -d "$FAKE_USR/lib/libftdi1.so" | grep NEEDED || true

echo
echo "=== Alineación 16KB en librerías y binario ==="
readelf -l "$FAKE_USR/lib/libftdi1.so" | grep LOAD || true
readelf -l "$FAKE_USR/lib/libftdipp1.so" | grep LOAD || true
readelf -l "$FAKE_USR/bin/ftdi_eeprom" | grep LOAD || true
