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
    python3 - << 'PY_PATCH_EOF'
import os

# Este parche funciona con libusb v1.0.30 y con versiones master posteriores
# a agosto de 2026. En v1.0.30 el contexto se obtiene con DEVICE_CTX(dev);
# en master renombraron la función a usbi_device_ctx() pero mantuvieron
# DEVICE_CTX como alias, así que DEVICE_CTX(dev) es el punto común.

def run_patch():
    # ----------------------------------------
    # A) PARCHE PARA CORE.C (Gestión de la conexión)
    # ----------------------------------------
    core_path = 'core.c'
    if os.path.exists(core_path):
        with open(core_path, 'r') as f:
            lines = f.readlines()

        for i, line in enumerate(lines):
            if '#include <stdio.h>' in line:
                lines.insert(i + 1, '#include <stdlib.h>\n#include <stdint.h>\n')
                break

        for i, line in enumerate(lines):
            if 'r = usbi_backend.init(_ctx);' in line:
                for j in range(i, i + 10):
                    if 'if (r) {' in lines[j] or 'if (r)' in lines[j]:
                        lines[j] = '\t\t\tif (r) { r = 0; /* HACK para Android: Ignorar fallo netlink */ }\n\t\t\tif (0)\n'
                        break
                break

        for i, line in enumerate(lines):
            if 'ssize_t API_EXPORTED libusb_get_device_list' in line:
                for j in range(i, i + 20):
                    if 'ssize_t i, len' in lines[j]:
                        lines[j+1:j+1] = [
                            '\n\tchar *f1 = getenv("ANDROID_USB_FD");\n',
                            '\tif (!f1) {\n',
                            '\t\t*list = calloc(1, sizeof(void*));\n',
                            '\t\treturn 0;\n',
                            '\t}\n',
                            '\tfprintf(stderr, "[LIBUSB-HACK] Creando dispositivo emulado en la lista\\n");\n',
                            '\tret = calloc(2, sizeof(void*));\n',
                            '\tstruct libusb_device *d = usbi_alloc_device(usbi_get_context(ctx), 0);\n',
                            '\tret[0] = d; ret[1] = NULL; *list = ret;\n',
                            '\tif (discdevs) discovered_devs_free(discdevs);\n',
                            '\treturn 1;\n'
                        ]
                        break
                break

        for i, line in enumerate(lines):
            if 'int API_EXPORTED libusb_open(' in line:
                for j in range(i, i + 20):
                    if 'int r;' in lines[j]:
                        lines[j+1:j+1] = [
                            '\n\tchar *f2 = getenv("ANDROID_USB_FD");\n',
                            '\tif (f2) {\n',
                            '\t\tfprintf(stderr, "[LIBUSB-HACK] libusb_open llamado! Envolviendo FD %s\\n", f2);\n',
                            '\t\tint fd = atoi(f2);\n',
                            '\t\treturn libusb_wrap_sys_device(ctx, (intptr_t)fd, dev_handle);\n',
                            '\t}\n'
                        ]
                        break
                break

        for i, line in enumerate(lines):
            if 'int API_EXPORTED libusb_get_configuration(' in line:
                for j in range(i, i + 10):
                    if '{' in lines[j]:
                        lines.insert(j + 1, '\tif (getenv("ANDROID_USB_FD")) {\n\t\tif (config) *config = 1;\n\t\treturn 0;\n\t}\n')
                        break
                break

        with open(core_path, 'w') as f:
            f.writelines(lines)

    desc_path = 'descriptor.c'
    if os.path.exists(desc_path):
        with open(desc_path, 'r') as f: lines = f.readlines()
        for i, line in enumerate(lines):
            if '#include <stdio.h>' in line or '#include <string.h>' in line:
                lines.insert(i + 1, '#include <stdio.h>\n#include <stdlib.h>\n#include <unistd.h>\n#include <errno.h>\n#include <string.h>\n#include <sys/ioctl.h>\n#include <linux/usbdevice_fs.h>\n')
                break

        for i, line in enumerate(lines):
            if 'int API_EXPORTED libusb_get_device_descriptor(' in line:
                for j in range(i, i + 15):
                    if '{' in lines[j]:
                        lines[j+1:j+1] = [
                            '\n\tchar *f_fd = getenv("ANDROID_USB_FD");\n',
                            '\tif (f_fd) {\n',
                            '\t\tstatic unsigned char cached_desc[18];\n',
                            '\t\tstatic int has_cached_desc = 0;\n',
                            '\t\tint fd = atoi(f_fd);\n',
                            '\t\tunsigned char buf[18];\n',
                            '\t\tif (!has_cached_desc) {\n',
                            '\t\t\tfprintf(stderr, "[LIBUSB-HACK] Obteniendo Descriptor por ioctl (FD %d)... ", fd);\n',
                            '\t\t\tstruct usbdevfs_ctrltransfer ctrl;\n',
                            '\t\t\tmemset(&ctrl, 0, sizeof(ctrl));\n',
                            '\t\t\tctrl.bRequestType = 0x80;\n',
                            '\t\t\tctrl.bRequest = 0x06;\n',
                            '\t\t\tctrl.wValue = 0x0100;\n',
                            '\t\t\tctrl.wIndex = 0;\n',
                            '\t\t\tctrl.wLength = 18;\n',
                            '\t\t\tctrl.timeout = 1000;\n',
                            '\t\t\tctrl.data = buf;\n',
                            '\t\t\tint res = ioctl(fd, USBDEVFS_CONTROL, &ctrl);\n',
                            '\t\t\tif (res == 18) {\n',
                            '\t\t\t\tmemcpy(cached_desc, buf, 18);\n',
                            '\t\t\t\thas_cached_desc = 1;\n',
                            '\t\t\t} else {\n',
                            '\t\t\t\tfprintf(stderr, "FALLO IOCTL! (res=%d, errno=%d: %s)\\n", res, errno, strerror(errno));\n',
                            '\t\t\t\treturn -1;\n',
                            '\t\t\t}\n',
                            '\t\t}\n',
                            '\t\tmemcpy(buf, cached_desc, 18);\n',
                            '\t\tdesc->bLength = buf[0];\n',
                            '\t\tdesc->bDescriptorType = buf[1];\n',
                            '\t\tdesc->bcdUSB = (buf[3] << 8) | buf[2];\n',
                            '\t\tdesc->bDeviceClass = buf[4];\n',
                            '\t\tdesc->bDeviceSubClass = buf[5];\n',
                            '\t\tdesc->bDeviceProtocol = buf[6];\n',
                            '\t\tdesc->bMaxPacketSize0 = buf[7];\n',
                            '\t\tdesc->idVendor = (buf[9] << 8) | buf[8];\n',
                            '\t\tdesc->idProduct = (buf[11] << 8) | buf[10];\n',
                            '\t\tdesc->bcdDevice = (buf[13] << 8) | buf[12];\n',
                            '\t\tdesc->iManufacturer = buf[14];\n',
                            '\t\tdesc->iProduct = buf[15];\n',
                            '\t\tdesc->iSerialNumber = buf[16];\n',
                            '\t\tdesc->bNumConfigurations = buf[17];\n',
                            '\t\tif (dev) memcpy(&dev->device_descriptor, desc, sizeof(struct libusb_device_descriptor));\n',
                            '\t\tfprintf(stderr, "[LIBUSB-HACK] EXITO (Desde Caché)! VID=%04x PID=%04x\\n", desc->idVendor, desc->idProduct);\n',
                            '\t\treturn 0;\n',
                            '\t}\n'
                        ]
                        break
                break

        for i, line in enumerate(lines):
            if 'int API_EXPORTED libusb_get_config_descriptor(' in line:
                for j in range(i, i + 10):
                    if '{' in lines[j]:
                        lines[j+1:j+1] = [
                            '\n\tchar *f_fd = getenv("ANDROID_USB_FD");\n',
                            '\tif (f_fd) {\n',
                            '\t\tstatic unsigned char cached_config[1024];\n',
                            '\t\tstatic int cached_config_len = 0;\n',
                            '\t\tint fd = atoi(f_fd);\n',
                            '\t\tif (cached_config_len == 0) {\n',
                            '\t\t\tfprintf(stderr, "[LIBUSB-HACK] Obteniendo Config Descriptor por ioctl (FD %d)... ", fd);\n',
                            '\t\t\tunsigned char header[9];\n',
                            '\t\t\tstruct usbdevfs_ctrltransfer ctrl;\n',
                            '\t\t\tmemset(&ctrl, 0, sizeof(ctrl));\n',
                            '\t\t\tctrl.bRequestType = 0x80;\n',
                            '\t\t\tctrl.bRequest = 0x06;\n',
                            '\t\t\tctrl.wValue = (uint16_t)((0x02 << 8) | config_index);\n',
                            '\t\t\tctrl.wIndex = 0;\n',
                            '\t\t\tctrl.wLength = 9;\n',
                            '\t\t\tctrl.timeout = 1000;\n',
                            '\t\t\tctrl.data = header;\n',
                            '\t\t\tint res = ioctl(fd, USBDEVFS_CONTROL, &ctrl);\n',
                            '\t\t\tif (res >= 4) {\n',
                            '\t\t\t\tuint16_t total_len = (uint16_t)(header[2] | (header[3] << 8));\n',
                            '\t\t\t\tif (total_len > sizeof(cached_config)) total_len = sizeof(cached_config);\n',
                            '\t\t\t\tctrl.wLength = total_len;\n',
                            '\t\t\t\tctrl.data = cached_config;\n',
                            '\t\t\t\tres = ioctl(fd, USBDEVFS_CONTROL, &ctrl);\n',
                            '\t\t\t\tif (res >= 9) {\n',
                            '\t\t\t\t\tcached_config_len = res;\n',
                            '\t\t\t\t\tfprintf(stderr, "EXITO! (%d bytes)\\n", res);\n',
                            '\t\t\t\t} else {\n',
                            '\t\t\t\t\tfprintf(stderr, "FALLO leyendo config completo (res=%d, errno=%d)\\n", res, errno);\n',
                            '\t\t\t\t\treturn -1;\n',
                            '\t\t\t\t}\n',
                            '\t\t\t} else {\n',
                            '\t\t\t\tfprintf(stderr, "FALLO leyendo cabecera config (res=%d, errno=%d)\\n", res, errno);\n',
                            '\t\t\t\treturn -1;\n',
                            '\t\t\t}\n',
                            '\t\t}\n',
                            '\t\tfprintf(stderr, "[LIBUSB-HACK] Config Descriptor entregado (%d bytes)\\n", cached_config_len);\n',
                            '\t\treturn raw_desc_to_config(DEVICE_CTX(dev), cached_config, cached_config_len, config);\n',
                            '\t}\n'
                        ]
                        break
                break

        for i, line in enumerate(lines):
            if 'int API_EXPORTED libusb_get_active_config_descriptor(' in line:
                for j in range(i, i + 10):
                    if '{' in lines[j]:
                        lines[j+1:j+1] = [
                            '\n\tif (getenv("ANDROID_USB_FD")) return libusb_get_config_descriptor(dev, 0, config);\n'
                        ]
                        break
                break

        for i, line in enumerate(lines):
            if 'int API_EXPORTED libusb_get_config_descriptor_by_value(' in line:
                for j in range(i, i + 10):
                    if '{' in lines[j]:
                        lines[j+1:j+1] = [
                            '\n\tif (getenv("ANDROID_USB_FD")) return libusb_get_config_descriptor(dev, 0, config);\n'
                        ]
                        break
                break

        with open(desc_path, 'w') as f:
            f.writelines(lines)

    linux_usbfs_path = 'os/linux_usbfs.c'
    if os.path.exists(linux_usbfs_path):
        with open(linux_usbfs_path, 'r') as f: lines = f.readlines()
        for i, line in enumerate(lines):
            if 'assert(init_count != 0);' in line:
                lines[i] = '\tif (init_count == 0) return;\n'
        with open(linux_usbfs_path, 'w') as f: f.writelines(lines)

if __name__ == "__main__":
    run_patch()
PY_PATCH_EOF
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
