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
FAKE_INC="$FAKE_USR/include"
TMX_PREFIX="${PREFIX:-/data/data/com.termux/files/usr}"

# Commit de master que usa la app (VERSION = v2.0.0-devel).
FLASHROM_VERSION="${FLASHROM_VERSION:-430e63871e330b4e1be9f381c15d9e8c1f50c1ca}"
MESON_VERSION="${MESON_VERSION:-1.12.1}"
MESON_VENV="${MESON_VENV:-$HOME/.cache/flashrom-build/venv}"
JOBS="${JOBS:-$(nproc)}"

# El clang de Termux compila de forma nativa para Android/arm64.
# Para armeabi-v7a hace falta un toolchain NDK ARMv7 aparte.
ABI="${ABI:-64}"
if [ "$ABI" != "64" ]; then
    echo "Error: este script compila arm64-v8a con el clang nativo de Termux." >&2
    echo "Para ABI=32 necesitas un toolchain NDK ARMv7 (o compilar en una PC x86_64)." >&2
    echo "No se generará un binario de 32 bits silenciosamente." >&2
    exit 1
fi

export APP_PREFIX DESTDIR FAKE_USR
export CC="${CC:-clang}"
export CXX="${CXX:-clang++}"

# ==========================================
# 1. DEPENDENCIAS
# ==========================================
echo "Instalando dependencias de compilación de flashrom..."
if command -v pkg >/dev/null 2>&1; then
    pkg install -y clang make git pkg-config python ninja openssl
fi

for tool in "$CC" make git pkg-config python3 ninja; do
    if ! command -v "$tool" >/dev/null 2>&1; then
        echo "Error: falta la herramienta '$tool'." >&2
        exit 1
    fi
done

# Meson reciente en un venv aislado para no depender de la versión de Termux.
if [ ! -x "$MESON_VENV/bin/meson" ]; then
    echo "Creando entorno de Meson $MESON_VERSION..."
    python3 -m venv "$MESON_VENV"
    "$MESON_VENV/bin/pip" install --upgrade pip
    "$MESON_VENV/bin/pip" install "meson==$MESON_VERSION"
elif ! "$MESON_VENV/bin/meson" --version | grep -qx "$MESON_VERSION"; then
    echo "Actualizando Meson a $MESON_VERSION..."
    "$MESON_VENV/bin/pip" install --force-reinstall "meson==$MESON_VERSION"
fi

export PATH="$MESON_VENV/bin:$PATH"

# ==========================================
# 2. DEPENDENCIAS NATIVAS EN FAKE_ROOT
# ==========================================
ensure_dep() {
    local rel="$1"
    local script="$2"

    if [ ! -e "$FAKE_USR/$rel" ]; then
        echo "Dependencia ausente: $FAKE_USR/$rel"
        echo "Ejecutando $script..."
        "$SCRIPT_DIR/$script"
    fi
}

ensure_dep "lib/libusb-1.0.so" "build_libusb_custom.sh"
ensure_dep "lib/libftdi1.so" "build_libftdi_custom.sh"
ensure_dep "lib/libjaylink.so" "build_libjaylink_custom.sh"
ensure_dep "lib/libpci.so" "build_pciutils_custom.sh"

# ==========================================
# 3. CÓDIGO FUENTE
# ==========================================
echo "Descargando flashrom master ($FLASHROM_VERSION)..."
rm -rf "$HOME/flashrom"
git clone --depth 1 https://github.com/flashrom/flashrom.git "$HOME/flashrom"
git -C "$HOME/flashrom" fetch --depth 1 origin "$FLASHROM_VERSION"
git -C "$HOME/flashrom" checkout --detach FETCH_HEAD

cd "$HOME/flashrom"
rm -rf builddir

# ==========================================
# 4. PARCHEO DE MESON PARA ANDROID
# ==========================================
echo "Aplicando parches para habilitar todos los programadores en Android..."

python3 - << 'EOF'
import os
import re

meson_path = "meson.build"
if not os.path.exists(meson_path):
    print("Error: meson.build no encontrado.")
    raise SystemExit(1)

with open(meson_path, "r", encoding="utf-8") as f:
    content = f.read()

# 1. Sistemas serie en Android
content = re.sub(
    r"(systems_serial\s*=\s*\[)([^\]]+)(\])",
    lambda m: m.group(1) + m.group(2) + (", 'android'" if "'android'" not in m.group(2) else "") + m.group(3),
    content
)

# 2. Acceso a hardware y PCI en Android
content = re.sub(
    r"(systems_hwaccess\s*=\s*\[)([^\]]+)(\])",
    lambda m: m.group(1) + m.group(2) + (", 'android'" if "'android'" not in m.group(2) else "") + m.group(3),
    content
)

# 3. custom_baud_linux y familias de CPU para Android
content = re.sub(
    r"host_machine\.system\(\)\s*==\s*'linux'",
    "host_machine.system() in ['linux', 'android']",
    content
)

# 4. Controladores exclusivos de Linux (linux_spi, linux_mtd, i2c, etc.)
content = re.sub(
    r"('systems'\s*:\s*\[\s*'linux'\s*\])",
    r"'systems' : [ 'linux', 'android' ]",
    content
)

with open(meson_path, "w", encoding="utf-8") as f:
    f.write(content)

print("[PATCH] meson.build preparado para Android.")

# 5. Helper I2C: Meson detecta Termux como "android", pero platform/meson.build
#    solo habilitaba i2c_linux.c para "linux". Sin este cambio quedan fuera
#    mediatek_i2c_spi, mstarddc_spi, realtek_mst_i2c_spi y parade_lspcon.
platform_path = os.path.join("platform", "meson.build")
if not os.path.exists(platform_path):
    print("Error: platform/meson.build no encontrado.")
    raise SystemExit(1)

with open(platform_path, "r", encoding="utf-8") as f:
    platform = f.read()

platform, count = re.subn(
    r"target_machine\.system\(\)\s*==\s*'linux'",
    "target_machine.system() in ['linux', 'android']",
    platform,
)
if count == 0:
    print("Error: no se encontró la comprobación I2C en platform/meson.build.")
    raise SystemExit(1)

with open(platform_path, "w", encoding="utf-8") as f:
    f.write(platform)

print(f"[PATCH] platform/meson.build: helper I2C habilitado para Android ({count} cambio).")
EOF

# Upstream eliminó satasii, drkaiser, gfxnvidia e it8212 después de v1.8.0.
# Los restauramos desde la copia adaptada que vive en este repositorio.
echo "Restaurando programadores PCI eliminados después de v1.8.0..."
python3 "$SCRIPT_DIR/patch_flashrom_legacy.py" "$HOME/flashrom"

# ==========================================
# 5. CONFIGURACIÓN CON MESON
# ==========================================
echo "Configurando flashrom con Meson..."

export PKG_CONFIG_PATH="$FAKE_USR/lib/pkgconfig:$TMX_PREFIX/lib/pkgconfig:${PKG_CONFIG_PATH:-}"

COMMON_CFLAGS="-Oz -flto -fPIC -fstack-protector-strong -D_FORTIFY_SOURCE=2 -ffile-prefix-map=$DESTDIR= -I$FAKE_INC -I$FAKE_INC/libusb-1.0 -I$FAKE_INC/libftdi1 -I$TMX_PREFIX/include"
COMMON_LDFLAGS="-flto -Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now -L$FAKE_USR/lib -L$TMX_PREFIX/lib -llog"

export CFLAGS="$COMMON_CFLAGS"
export CPPFLAGS="$COMMON_CFLAGS"
export LDFLAGS="$COMMON_LDFLAGS"

meson setup builddir \
    --prefix="$APP_PREFIX" \
    --buildtype=plain \
    -Dtests=disabled \
    -Dwerror=false \
    -Duse_git_version=disabled \
    -Dprogrammer=all

# ==========================================
# 6. COMPILACIÓN E INSTALACIÓN
# ==========================================
echo "Compilando flashrom con Ninja..."
meson compile -C builddir

echo "Instalando en $DESTDIR..."
DESTDIR="$DESTDIR" meson install -C builddir

# ==========================================
# 7. VERIFICACIÓN FINAL
# ==========================================
echo
echo "=== Compilación de flashrom v2.0.0-devel Exitosa ==="
echo "Commit: $FLASHROM_VERSION"

FLASHROM_BIN=""
if [ -f "$FAKE_USR/sbin/flashrom" ]; then
    FLASHROM_BIN="$FAKE_USR/sbin/flashrom"
elif [ -f "$FAKE_USR/bin/flashrom" ]; then
    FLASHROM_BIN="$FAKE_USR/bin/flashrom"
fi

LIBFLASHROM="$FAKE_USR/lib/libflashrom.so"

if [ -z "$FLASHROM_BIN" ]; then
    echo "Error: no se encontró el binario de flashrom instalado." >&2
    exit 1
fi

ls -lh "$FLASHROM_BIN"
[ -f "$LIBFLASHROM" ] && ls -lh "$LIBFLASHROM"

echo
echo "=== Dependencias dinámicas de flashrom ==="
readelf -d "$FLASHROM_BIN" 2>/dev/null | grep NEEDED || true

echo
echo "=== Alineación 16KB en ejecutable y librería ==="
echo "[$FLASHROM_BIN]:"
readelf -l "$FLASHROM_BIN" 2>/dev/null | grep LOAD || true
if [ -f "$LIBFLASHROM" ]; then
    echo "[$LIBFLASHROM]:"
    readelf -l "$LIBFLASHROM" 2>/dev/null | grep LOAD || true
fi

echo
echo "=== Verificación de programadores soportados ==="
# internal no aplica a ARM64: flashrom lo limita a x86/x86_64.
# Los cuatro últimos se restauran desde v1.8.0; upstream los eliminó en master.
PROG_LIST="ch341a_spi ch347_spi ft2232_spi usbblaster_spi serprog buspirate_spi spidriver dirtyjtag_spi stlinkv3_spi jlink_spi pickit2_spi dediprog digilent_spi raiden_debug_spi pony_spi nv_sma_spi asm106x atavia linux_mtd linux_spi mediatek_i2c_spi mstarddc_spi parade_lspcon nicintel nicintel_eeprom nicintel_spi ogp_spi realtek_mst_i2c_spi satasii drkaiser gfxnvidia it8212"

CLI_PROGS=$(LD_LIBRARY_PATH="$FAKE_USR/lib:$TMX_PREFIX/lib" "$FLASHROM_BIN" -p __list_probe__ 2>&1 || true)

# La verificación usa grep -q; con pipefail, grep puede cerrar el pipe antes
# de que el productor termine y devolver 141. Aquí no es un error real.
set +o pipefail
for prog in $PROG_LIST; do
    if echo "$CLI_PROGS" | grep -qw "$prog" 2>/dev/null; then
        echo "  [OK] $prog: incluido (runtime)"
    elif [ -f "$LIBFLASHROM" ] && readelf -s "$LIBFLASHROM" 2>/dev/null | grep -Eq "programmer_$prog\b|devs_$prog\b"; then
        echo "  [OK] $prog: incluido (símbolo en libflashrom)"
    elif readelf -s "$FLASHROM_BIN" 2>/dev/null | grep -Eq "programmer_$prog\b|devs_$prog\b"; then
        echo "  [OK] $prog: incluido (símbolo en flashrom)"
    elif strings "$LIBFLASHROM" "$FLASHROM_BIN" 2>/dev/null | grep -q "$prog"; then
        echo "  [OK] $prog: incluido (cadena detectada)"
    else
        echo "  [AVISO] $prog: no detectado"
    fi
done
set -o pipefail
