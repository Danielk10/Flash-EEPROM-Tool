#!/bin/bash
# Valida localmente las operaciones avanzadas de flashrom con layout y
# múltiples archivos de región (-l + varios -i region:file, -x, -r, -w, -v).
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
FLASHROM="$SCRIPT_DIR/flashrom_local.sh"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

echo "=== VALIDANDO OPERACIONES MULTIARCHIVO / REGIONES DE FLASHROM ==="

python3 - "$WORK" <<'PY'
import os, sys
work = sys.argv[1]
img = bytearray([0xFF]) * 1048576
for i in range(0, 65536):
    img[i] = 0x11
for i in range(65536, 131072):
    img[i] = 0x22
open(os.path.join(work, 'image.bin'), 'wb').write(img)
open(os.path.join(work, 'image_orig.bin'), 'wb').write(img)
open(os.path.join(work, 'layout.txt'), 'w').write(
    '00000000:0000ffff r1\n00010000:0001ffff r2\n')
open(os.path.join(work, 'new1.bin'), 'wb').write(bytes([0xAA]) * 65536)
open(os.path.join(work, 'new2.bin'), 'wb').write(bytes([0xBB]) * 65536)
PY

cd "$WORK"
PROG="dummy:emulate=VARIABLE_SIZE,size=1048576,image=image.bin"

echo "--- 1. Lectura multiarchivo de regiones (-r con múltiples -i) ---"
"$FLASHROM" -p "$PROG" -r -l layout.txt -i r1:out1.bin -i r2:out2.bin > read.log 2>&1
test -s out1.bin && test -s out2.bin
test "$(stat -c%s out1.bin)" = "65536"
test "$(stat -c%s out2.bin)" = "65536"
test "$(od -An -tx1 -N1 out1.bin | tr -d ' \n')" = "11"
test "$(od -An -tx1 -N1 out2.bin | tr -d ' \n')" = "22"
echo "✅ [ÉXITO] Lectura de múltiples regiones a archivos independientes."

echo "--- 2. Escritura multiarchivo de regiones (-w con múltiples -i) ---"
"$FLASHROM" -p "$PROG" -l layout.txt -i r1:new1.bin -i r2:new2.bin -w > write.log 2>&1
grep -q "VERIFIED" write.log
echo "✅ [ÉXITO] Escritura de múltiples regiones desde archivos independientes."

echo "--- 3. Verificación multiarchivo de regiones (-v con múltiples -i) ---"
"$FLASHROM" -p "$PROG" -l layout.txt -i r1:new1.bin -i r2:new2.bin -v > verify.log 2>&1
grep -q "VERIFIED" verify.log
echo "✅ [ÉXITO] Verificación de múltiples regiones contra archivos."

echo "--- 4. Extracción de regiones a archivos (-x con layout) ---"
"$FLASHROM" -p dummy:emulate=VARIABLE_SIZE,size=1048576,image=image_orig.bin -l layout.txt -x > extract.log 2>&1
test -s r1 && test -s r2
test "$(stat -c%s r1)" = "65536"
test "$(stat -c%s r2)" = "65536"
test "$(od -An -tx1 -N1 r1 | tr -d ' \n')" = "11"
test "$(od -An -tx1 -N1 r2 | tr -d ' \n')" = "22"
echo "✅ [ÉXITO] Extracción de múltiples regiones a archivos."

echo "=== FIN: OPERACIONES MULTIARCHIVO VALIDADAS ==="
