#!/usr/bin/env bash
# Importa una revisión comprobada de MiniPro sin tocar las bibliotecas de Flash SPI Tool.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
src="${1:-$HOME/Lector-De-Memorias}/app/src/main"
dst="$here/../../app/src/main"
db="$src/assets/data/data/com.diamon.mini/files/usr/share/minipro"
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
abis=(armeabi-v7a arm64-v8a)
catalogs=(infoic.xml logicic.xml)

# Validar los cuatro originales antes de cambiar el primer archivo del proyecto.
for abi in "${abis[@]}"; do
    mkdir "$work/$abi"
    cp "$src/jniLibs/$abi/libminipro_bin.so" "$work/$abi/"
done
for catalog in "${catalogs[@]}"; do
    cp "$db/$catalog" "$work/"
done
(cd "$work" && sha256sum --check "$here/SHA256SUMS")
for catalog in "${catalogs[@]}"; do
    gzip -n -9 -c "$work/$catalog" > "$work/$catalog.gz"
done
for abi in "${abis[@]}"; do
    install -m 0755 "$work/$abi/libminipro_bin.so" "$dst/jniLibs/$abi/libminipro_bin.so"
done
for catalog in "${catalogs[@]}"; do
    install -m 0644 "$work/$catalog.gz" "$dst/assets/minipro/$catalog.gz"
done
