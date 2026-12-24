#!/bin/bash
# Compila espflasher (basado en espressif/esp-serial-flasher v2.2.0) para
# Android (armeabi-v7a y arm64-v8a) y sin soporte de grabación de eFuses.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
ndk="${ANDROID_NDK_HOME:?Define ANDROID_NDK_HOME con la ruta del NDK}"
tools="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
prefix="${APP_PREFIX:-/data/data/com.diamon.curso/files/usr}"

ESP_VER="2.2.0"
ESP_SHA256="a09913c27a6b2e3ff96026d64b1e96ed78065ddc81a240a3ee43280ddaebd38d"
ESP_URL="https://codeload.github.com/espressif/esp-serial-flasher/tar.gz/refs/tags/v${ESP_VER}"

work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT

archive="$work/esp-serial-flasher-${ESP_VER}.tar.gz"
if [[ -n "${ESPFLASHER_SOURCE_ARCHIVE:-}" && -f "$ESPFLASHER_SOURCE_ARCHIVE" ]]; then
    cp "$ESPFLASHER_SOURCE_ARCHIVE" "$archive"
elif [[ -f "/tmp/v2_sources/esp-serial-flasher-${ESP_VER}.tar.gz" ]]; then
    cp "/tmp/v2_sources/esp-serial-flasher-${ESP_VER}.tar.gz" "$archive"
else
    curl --http1.1 -fsSL --retry 3 "$ESP_URL" -o "$archive"
fi
(cd "$work" && echo "${ESP_SHA256}  esp-serial-flasher-${ESP_VER}.tar.gz" | sha256sum -c -)

src="$work/src"
mkdir -p "$src"
tar -xzf "$archive" --strip-components=1 -C "$src"

# Solo fuentes de protocolo serie/UART + MD5 + seguridad de solo lectura (SIN eFuse burn).
core_srcs=(
    "$src/src/md5_hash.c"
    "$src/src/esp_loader.c"
    "$src/src/esp_targets.c"
    "$src/src/esp_loader_security.c"
    "$src/src/protocol_serial.c"
    "$src/src/protocol_uart.c"
    "$src/src/slip.c"
    "$here/android_port.c"
    "$here/cli.c"
)

defs=(
    -DSERIAL_FLASHER_LOG_LEVEL=3
    -DSERIAL_FLASHER_RESET_HOLD_TIME_MS=100
    -DSERIAL_FLASHER_BOOT_HOLD_TIME_MS=50
    -DSERIAL_FLASHER_WRITE_BLOCK_RETRIES=3
    -DSERIAL_FLASHER_RESET_INVERT=false
    -DSERIAL_FLASHER_BOOT_INVERT=false
)

for bits in 32 64; do
    if [[ "$bits" == 32 ]]; then
        abi=armeabi-v7a
        target=armv7a-linux-androideabi24
    else
        abi=arm64-v8a
        target=aarch64-linux-android24
    fi
    cc="$tools/$target-clang"
    destdir="$root/fake_root_${bits}_bit"
    usr="$destdir$prefix"
    jni="$root/app/src/main/jniLibs/$abi"

    out="$work/espflasher_${abi}"
    "$cc" -fPIE -Oz -flto -std=c11 -fstack-protector-strong -D_FORTIFY_SOURCE=2 \
        -ffunction-sections -fdata-sections \
        -I"$src/include" -I"$src/private_include" "${defs[@]}" \
        "${core_srcs[@]}" \
        -pie -flto -Wl,-z,max-page-size=16384 -Wl,-z,relro,-z,now -Wl,--gc-sections \
        -o "$out"

    patchelf --remove-rpath "$out"
    export LC_ALL=C
    readelf -h "$out" | grep -E "Class:.*ELF$bits$"
    readelf -h "$out" | grep -E 'Machine:.*(AArch64|ARM)$'
    readelf -lW "$out" | grep -E '/system/bin/linker(64)?\]'
    readelf -lW "$out" | awk '$1 == "LOAD" {n++; if ($NF != "0x4000") bad=1} END {exit !n || bad}'
    dynamic="$(readelf -d "$out")"
    if grep -E 'RPATH|RUNPATH' <<< "$dynamic"; then
        echo "Error: RPATH/RUNPATH detectado en $out" >&2
        exit 1
    fi

    if [[ "${INSTALL_JNILIBS:-1}" == "1" ]]; then
        install -m 0755 "$out" "$jni/libespflasher_bin.so"
    fi
    mkdir -p "$usr/bin"
    install -m 0755 "$out" "$usr/bin/espflasher"
    echo "✅ espflasher ${ESP_VER} compilado para $abi -> $jni/libespflasher_bin.so"
done

mkdir -p "$root/app/src/main/assets/espflasher"
install -m 0644 "$src/LICENSE" "$root/app/src/main/assets/espflasher/LICENSE"
cat > "$root/app/src/main/assets/espflasher/NOTICE.txt" <<EOF
esp-serial-flasher ${ESP_VER} | armeabi-v7a / arm64-v8a
Espressif Systems (Shanghai) CO LTD — Apache License 2.0 (see LICENSE).
Source: ${ESP_URL}
SHA-256: ${ESP_SHA256}
Built with Android NDK API 24 and POSIX/Android UART adapter (eFuse burn excluded).
EOF
