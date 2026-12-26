#!/usr/bin/env bash
# Mismo código fuente y parche que el motor de Android. Solo para Linux x86_64.
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
prefix="$root/emulador_flashrom/local_root"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
archive=${FLASHROM_ARCHIVE:-$work/flashrom.tgz}
rev=430e63871e330b4e1be9f381c15d9e8c1f50c1ca
if [[ -z ${FLASHROM_ARCHIVE:-} ]]; then
    curl -fsSL --retry 3 "https://codeload.github.com/flashrom/flashrom/tar.gz/$rev" -o "$archive"
fi
echo "94307bb779e34558d1d8325ed3c05c8468723129035d98a30dcb0cc943db9707  $archive" | sha256sum -c -
mkdir "$work/src"
tar -xf "$archive" --strip-components=1 -C "$work/src"
patch --batch --fuzz=0 -d "$work/src" -p1 < "$root/tools/ndk/flashrom-serprog-progress.patch"

# Las bibliotecas que usa el emulador ya están en el repositorio. Resuelve sus
# rutas en cada máquina sin depender del prefijo absoluto de la instalación.
sed "s|^prefix=.*|prefix=$prefix|" "$prefix/lib/pkgconfig/libusb-1.0.pc" > "$work/libusb-1.0.pc"
ln -s "$prefix/lib/libftdi1.so.2" "$work/libftdi1.so"
cat > "$work/libftdi1.pc" <<EOF
Name: libftdi1
Description: FTDI emulator dependency
Version: 1.5
Libs: -L$work -lftdi1
Cflags: -I$root/app/src/main/cpp/include/libftdi1
EOF
export PKG_CONFIG_PATH="$work:${PKG_CONFIG_PATH:-}"
meson setup "$work/build" "$work/src" --prefix="$prefix" --buildtype=release \
    -Dtests=disabled -Dwerror=false -Duse_git_version=disabled -Drpmc=enabled \
    -Dprogrammer=group_serial,group_usb,group_ftdi,dummy,linux_spi,linux_mtd
meson compile -j "${JOBS:-4}" -C "$work/build"
install -m 755 "$work/build/flashrom" "$prefix/sbin/"
install -m 755 "$work/build/libflashrom.so.1.0.0" "$prefix/lib/x86_64-linux-gnu/"
install -m 644 "$work/build/libflashrom.a" "$prefix/lib/x86_64-linux-gnu/"
install -m 644 "$work/src/include/libflashrom.h" "$prefix/include/"
