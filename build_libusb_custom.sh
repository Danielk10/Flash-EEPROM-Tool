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

# Commit de master que usa la app: sigue reportando 1.0.30 (nano 12037), pero
# incluye los commits posteriores a la etiqueta v1.0.30. El parche usa
# DEVICE_CTX(dev), que existe tanto en la etiqueta como en master (donde es
# alias de usbi_device_ctx).
LIBUSB_VERSION="${LIBUSB_VERSION:-2958bdbadeb37a5476b104d3feab9fb48db7840e}"
TARGET_HOST="${TARGET_HOST:-aarch64-linux-android}"
JOBS="${JOBS:-$(nproc)}"

export APP_PREFIX DESTDIR FAKE_USR
export CC="${CC:-clang}"
export CXX="${CXX:-clang++}"

# El mismo parche se aplica al árbol de Termux y a la compilación cruzada.
if [[ "${1:-}" == --ndk-armv7 ]]; then
    : "${ANDROID_NDK_HOME:?Define ANDROID_NDK_HOME}"
    tmp="$(mktemp -d)"
    trap 'rm -rf -- "$tmp"' EXIT
    if [[ -n "${LIBUSB_SOURCE_ARCHIVE:-}" ]]; then
        cp "$LIBUSB_SOURCE_ARCHIVE" "$tmp/source.tar.gz"
    else
        curl --http1.1 -fsSL --retry 3 "https://codeload.github.com/libusb/libusb/tar.gz/$LIBUSB_VERSION" -o "$tmp/source.tar.gz"
    fi
    (cd "$tmp" && echo "1fdcbd06c5e302880b37644ce95e6dc89fa35ef41433413813121bfb33f08855  source.tar.gz" | sha256sum -c -)
    tar -xzf "$tmp/source.tar.gz" --strip-components=1 -C "$tmp"
    source_dir="$tmp"
else
    # ==========================================
    # 1. DEPENDENCIAS
    # ==========================================
    echo "Instalando dependencias de compilación de libusb..."
    if command -v pkg >/dev/null 2>&1; then
        pkg install -y clang make git autoconf automake libtool pkg-config
    fi

    for tool in "$CC" make git autoconf automake libtool pkg-config python3; do
        if ! command -v "$tool" >/dev/null 2>&1; then
            echo "Error: falta la herramienta '$tool'." >&2
            exit 1
        fi
    done

    # ==========================================
    # 2. CÓDIGO FUENTE
    # ==========================================
    echo "Descargando libusb master ($LIBUSB_VERSION)..."
    rm -rf "$HOME/libusb"
    git clone --depth 1 https://github.com/libusb/libusb.git "$HOME/libusb"
    git -C "$HOME/libusb" fetch --depth 1 origin "$LIBUSB_VERSION"
    git -C "$HOME/libusb" checkout --detach FETCH_HEAD
    source_dir="$HOME/libusb"
fi

echo "Aplicando parche USB para Android..."
(
    cd "$source_dir/libusb"
    python3 "$SCRIPT_DIR/tools/ndk/patch_libusb.py"
)

if [[ "${1:-}" == --ndk-armv7 ]]; then
    # USBDEVFS_CONTROL se codifica con sizeof(struct usbdevfs_ctrltransfer) del destino.
    (cd "$source_dir/android" && "$ANDROID_NDK_HOME/ndk-build" -j"$JOBS" USE_PC_NAME=1 \
        APP_ABI=armeabi-v7a APP_PLATFORM=android-24 APP_MODULES=usb-1.0 \
        APP_BUILD_SCRIPT=jni/libusb.mk APP_LDFLAGS=-Wl,-z,max-page-size=16384)
    lib="$source_dir/android/libs/armeabi-v7a/libusb-1.0.so"
    grep -aq 'ANDROID_USB_FD' "$lib"
    readelf -d "$lib" | grep 'SONAME.*libusb-1.0.so'
    install -m 0755 "$lib" "$SCRIPT_DIR/fake_root_32_bit$APP_PREFIX/lib/libusb-1.0.so"
    install -m 0755 "$lib" "$SCRIPT_DIR/app/src/main/jniLibs/armeabi-v7a/libusb_1_0.so"
    exit 0
fi

# ==========================================
# 3. CONFIGURACIÓN Y COMPILACIÓN
# ==========================================
echo "Configurando y compilando libusb..."
cd "$HOME/libusb"

COMMON_CFLAGS="-fPIC -Oz -flto -fstack-protector-strong -D_FORTIFY_SOURCE=2 -ffile-prefix-map=$DESTDIR="
COMMON_LDFLAGS="-flto -Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now"

NOCONFIGURE=1 ./autogen.sh
./configure \
    --prefix="$APP_PREFIX" \
    --host="$TARGET_HOST" \
    --disable-udev \
    --enable-shared \
    --enable-static \
    --enable-system-log \
    CC="$CC" \
    CFLAGS="$COMMON_CFLAGS" \
    LDFLAGS="$COMMON_LDFLAGS"

make -j"$JOBS"

# ==========================================
# 4. INSTALACIÓN Y VERIFICACIÓN
# ==========================================
echo "Instalando en $DESTDIR..."
make install DESTDIR="$DESTDIR"

LIBUSB_SO="$FAKE_USR/lib/libusb-1.0.so"

echo
echo "=== Compilación de libusb $LIBUSB_VERSION Exitosa ==="
ls -lh "$LIBUSB_SO"

echo
echo "=== Dependencias dinámicas ==="
readelf -d "$LIBUSB_SO" | grep NEEDED || true

echo
echo "=== Alineación 16KB ==="
readelf -l "$LIBUSB_SO" | grep LOAD || true

echo
echo "=== Verificación del parche USB ==="
if grep -aq 'LIBUSB-HACK' "$LIBUSB_SO"; then
    echo "Parche USB presente."
else
    echo "Error: el parche USB no está en la librería." >&2
    exit 1
fi
