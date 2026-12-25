#!/usr/bin/env bash
# Compila las 4 bibliotecas nativas de firebase-crashlytics-ndk (21.1.1) para riscv64 con NDK r30.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
ndk="${ANDROID_NDK_HOME:-${ANDROID_SDK_ROOT:-/tmp/android-sdk}/ndk/30.0.14904198}"
work="${NATIVE_BUILD_DIR:-/tmp/flash-ndk-$UID}/crashlytics-ndk-riscv64"
jobs="${JOBS:-4}"

mkdir -p "$work"
cd "$work"
if [[ ! -d firebase-android-sdk ]]; then
    git clone --depth 1 --filter=blob:none --sparse https://github.com/firebase/firebase-android-sdk.git
    git -C firebase-android-sdk sparse-checkout set firebase-crashlytics-ndk
fi
cd firebase-android-sdk
tp=firebase-crashlytics-ndk/src/third_party
mkdir -p "$tp"
clone_pin() {
    local dir="$tp/$1" url="$2" sha="$3"
    if [[ ! -d "$dir/.git" ]]; then
        rm -rf "$dir"
        git init -q "$dir"
        git -C "$dir" remote add origin "$url"
        git -C "$dir" fetch --depth 1 origin "$sha"
        git -C "$dir" checkout -q FETCH_HEAD
    fi
}
clone_pin crashpad https://chromium.googlesource.com/crashpad/crashpad.git 21a20ef8adf3949de8dd65758a16f83aab344b3c
clone_pin mini_chromium https://chromium.googlesource.com/chromium/mini_chromium 7477036e238e54f220bed206f71036db8064dd34
clone_pin lss https://chromium.googlesource.com/linux-syscall-support.git ed31caa60f20a4f6569883b2d752ef7522de51e0

python3 - <<'PY'
from pathlib import Path
abi_h = Path("firebase-crashlytics-ndk/src/main/jni/libcrashlytics-common/include/crashlytics/detail/abi.h")
src = abi_h.read_text()
if '"riscv64"' not in src:
    src = src.replace(
        '#elif defined(__aarch64__)\n#define CURRENT_ABI "arm64-v8a"\n',
        '#elif defined(__aarch64__)\n#define CURRENT_ABI "arm64-v8a"\n#elif defined(__riscv) && (__riscv_xlen == 64)\n#define CURRENT_ABI "riscv64"\n',
    )
    src = src.replace(
        '#if defined(ARCH_CPU_64_BITS)',
        '#if defined(ARCH_CPU_64_BITS) || (defined(__riscv) && (__riscv_xlen == 64))',
    )
    abi_h.write_text(src)
PY

"$ndk/ndk-build" -C firebase-crashlytics-ndk/src/main/jni \
    NDK_PROJECT_PATH="$work/out" \
    APP_BUILD_SCRIPT="$(pwd)/firebase-crashlytics-ndk/src/main/jni/Android.mk" \
    NDK_APPLICATION_MK="$(pwd)/firebase-crashlytics-ndk/src/main/jni/Application.mk" \
    APP_ABI=riscv64 \
    APP_PLATFORM=android-36 \
    -j"$jobs"

dest="$root/app/src/main/jniLibs/riscv64"
mkdir -p "$dest"
install -m 0755 "$work/out/libs/riscv64/libcrashlytics-common.so" "$dest/"
install -m 0755 "$work/out/libs/riscv64/libcrashlytics-handler.so" "$dest/"
install -m 0755 "$work/out/libs/riscv64/libcrashlytics.so" "$dest/"
install -m 0755 "$work/out/libs/riscv64/crashlytics-trampoline" "$dest/libcrashlytics-trampoline.so"
echo "✅ firebase-crashlytics-ndk riscv64 instalado en $dest"
