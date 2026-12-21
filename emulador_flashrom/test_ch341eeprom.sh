#!/bin/bash
# Prueba automatizada de ch341eeprom contra el emulador CH341A.
# Valida escritura (-w), verificación (-V), lectura (-r) y borrado (-e) en los
# 11 chips 24Cxx soportados (24c01..24c1024).
#
# ch341eeprom devuelve siempre código de salida 0 (incluso ante errores), por
# lo que este script comprueba las salidas, el tamaño y el contenido de los
# archivos generados.
#
# Uso:
#   ./test_ch341eeprom.sh
#   CH341EEPROM_BIN=/ruta/a/ch341eeprom ./test_ch341eeprom.sh
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
EMULATOR="$SCRIPT_DIR/emulador_flashrom"

# Localizar el binario local de ch341eeprom (compilado para el host con la
# libusb parcheada de local_root).
if [ -z "${CH341EEPROM_BIN:-}" ]; then
    for CANDIDATE in \
        "$SCRIPT_DIR/ch341eeprom_local" \
        "$SCRIPT_DIR/local_root/bin/ch341eeprom" \
        "$HOME/ch341eeprom/ch341eeprom" \
        "$HOME/ch341eeprom_local"; do
        if [ -x "$CANDIDATE" ]; then
            CH341EEPROM_BIN="$CANDIDATE"
            break
        fi
    done
fi

if [ -z "${CH341EEPROM_BIN:-}" ] || [ ! -x "$CH341EEPROM_BIN" ]; then
    echo "❌ No se encontró el binario ch341eeprom para el host." >&2
    echo "Compílalo con la libusb parcheada y define CH341EEPROM_BIN, por ejemplo:" >&2
    echo "  CH341EEPROM_BIN=./ch341eeprom_local ./test_ch341eeprom.sh" >&2
    exit 1
fi

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

fail() {
    echo "❌ $*"
    exit 1
}

echo "=== VALIDANDO ch341eeprom (24Cxx I2C EEPROM) CONTRA EL EMULADOR CH341A ==="
echo "Binario: $CH341EEPROM_BIN"
echo "Emulador: $EMULATOR"
make -C "$SCRIPT_DIR" >/dev/null || fail "No se pudo compilar el emulador"

# Chip: tamaño en bytes. Imagen determinista distinta para cada chip.
declare -A CHIP_SIZES=(
    ["24c01"]=128
    ["24c02"]=256
    ["24c04"]=512
    ["24c08"]=1024
    ["24c16"]=2048
    ["24c32"]=4096
    ["24c64"]=8192
    ["24c128"]=16384
    ["24c256"]=32768
    ["24c512"]=65536
    ["24c1024"]=131072
)

# Orden estable y creciente de los chips.
CHIPS=(24c01 24c02 24c04 24c08 24c16 24c32 24c64 24c128 24c256 24c512 24c1024)

# Comprueba que el log no contenga errores fatales de ch341eeprom.
assert_no_error() {
    local log_file="$1"
    local label="$2"
    if grep -Eq "Couldnt|Couldn't|Failed|Error reading file|Error writing file|Verification .* failed|Invalid EEPROM size|Conflicting command" "$log_file"; then
        echo "--- Log con error ($label) ---" >&2
        cat "$log_file" >&2
        fail "$label reportó un error en ch341eeprom"
    fi
}

# Comprueba que un archivo existe y mide exactamente expected_size.
assert_size() {
    local file="$1"
    local expected_size="$2"
    local label="$3"
    [ -f "$file" ] || fail "$label: no se generó $file"
    local actual
    actual=$(stat -c%s "$file")
    [ "$actual" -eq "$expected_size" ] \
        || fail "$label: tamaño $actual, esperado $expected_size"
}

# Genera las imágenes de prueba.
for CHIP in "${CHIPS[@]}"; do
    SIZE="${CHIP_SIZES[$CHIP]}"
    python3 - "$TMP_DIR/$CHIP.input.bin" "$SIZE" <<'PY'
import sys
path = sys.argv[1]
size = int(sys.argv[2])
data = bytes(((i * 29 + 7) ^ (i >> 3)) & 0xFF for i in range(size))
with open(path, "wb") as f:
    f.write(data)
PY
done

FAILED=0
for CHIP in "${CHIPS[@]}"; do
    SIZE="${CHIP_SIZES[$CHIP]}"
    IMG="$TMP_DIR/$CHIP.input.bin"
    SAVED="$TMP_DIR/$CHIP.written.bin"
    READBACK="$TMP_DIR/$CHIP.read.bin"
    ERASED="$TMP_DIR/$CHIP.erased.bin"
    LOG="$TMP_DIR/$CHIP.log"

    echo "--- $CHIP (${SIZE} bytes) ---"

    # 1. Escritura (-w): la EEPROM emulada debe guardar exactamente la imagen.
    rm -f "$SAVED"
    timeout 60 "$EMULATOR" --ch341a --eeprom-size "$CHIP" \
        --eeprom-save "$SAVED" "$CH341EEPROM_BIN" -s "$CHIP" -w "$IMG" \
        > "$LOG" 2>&1
    RC=$?
    [ "$RC" -eq 0 ] || fail "$CHIP escritura: emulador terminó con $RC"
    assert_no_error "$LOG" "$CHIP escritura"
    grep -q "Wrote \[$SIZE\] bytes to \[$CHIP\] EEPROM" "$LOG" \
        || fail "$CHIP escritura: falta confirmación de escritura"
    assert_size "$SAVED" "$SIZE" "$CHIP escritura"
    cmp -s "$IMG" "$SAVED" || fail "$CHIP escritura: contenido distinto de la imagen"
    echo "  ✅ Escritura OK"

    # 2. Verificación correcta (-V): la imagen coincide con la EEPROM.
    timeout 60 "$EMULATOR" --ch341a --eeprom-size "$CHIP" \
        --eeprom-file "$IMG" "$CH341EEPROM_BIN" -s "$CHIP" -V "$IMG" \
        > "$LOG" 2>&1
    RC=$?
    [ "$RC" -eq 0 ] || fail "$CHIP verificación: emulador terminó con $RC"
    assert_no_error "$LOG" "$CHIP verificación"
    grep -q "Verified \[$SIZE\] bytes against file \[$IMG\]" "$LOG" \
        || fail "$CHIP verificación: falta confirmación Verified"
    echo "  ✅ Verificación OK"

    # 3. Verificación fallida (-V): un byte distinto debe reportarse.
    BAD="$TMP_DIR/$CHIP.bad.bin"
    python3 - "$IMG" "$BAD" <<'PY'
import sys
data = bytearray(open(sys.argv[1], "rb").read())
data[len(data) // 2] ^= 0x5A
open(sys.argv[2], "wb").write(data)
PY
    timeout 60 "$EMULATOR" --ch341a --eeprom-size "$CHIP" \
        --eeprom-file "$IMG" "$CH341EEPROM_BIN" -s "$CHIP" -V "$BAD" \
        > "$LOG" 2>&1
    RC=$?
    [ "$RC" -eq 0 ] || fail "$CHIP verificación negativa: emulador terminó con $RC"
    grep -q "Verification against file \[$BAD\] failed" "$LOG" \
        || fail "$CHIP verificación negativa: no se detectó la diferencia"
    echo "  ✅ Detección de diferencia OK"

    # 4. Lectura (-r): el archivo leído debe coincidir con la imagen.
    rm -f "$READBACK"
    timeout 60 "$EMULATOR" --ch341a --eeprom-size "$CHIP" \
        --eeprom-file "$IMG" "$CH341EEPROM_BIN" -s "$CHIP" -r "$READBACK" \
        > "$LOG" 2>&1
    RC=$?
    [ "$RC" -eq 0 ] || fail "$CHIP lectura: emulador terminó con $RC"
    assert_no_error "$LOG" "$CHIP lectura"
    grep -q "Wrote \[$SIZE\] bytes to file \[$READBACK\]" "$LOG" \
        || fail "$CHIP lectura: falta confirmación de archivo"
    assert_size "$READBACK" "$SIZE" "$CHIP lectura"
    cmp -s "$IMG" "$READBACK" || fail "$CHIP lectura: contenido distinto de la EEPROM"
    echo "  ✅ Lectura OK"

    # 5. Borrado (-e): toda la EEPROM debe quedar en 0xFF.
    rm -f "$ERASED"
    timeout 60 "$EMULATOR" --ch341a --eeprom-size "$CHIP" \
        --eeprom-file "$IMG" --eeprom-save "$ERASED" \
        "$CH341EEPROM_BIN" -s "$CHIP" -e > "$LOG" 2>&1
    RC=$?
    [ "$RC" -eq 0 ] || fail "$CHIP borrado: emulador terminó con $RC"
    assert_no_error "$LOG" "$CHIP borrado"
    grep -q "Erased \[$SIZE\] bytes of \[$CHIP\] EEPROM" "$LOG" \
        || fail "$CHIP borrado: falta confirmación de borrado"
    assert_size "$ERASED" "$SIZE" "$CHIP borrado"
    python3 - "$ERASED" "$SIZE" <<'PY' || fail "$CHIP borrado: no quedó todo en 0xFF"
import sys
data = open(sys.argv[1], "rb").read()
size = int(sys.argv[2])
if len(data) != size or any(b != 0xFF for b in data):
    sys.exit(1)
PY
    echo "  ✅ Borrado OK"
done

[ "$FAILED" -eq 0 ] || exit 1

echo ""
echo "=== ✅ ch341eeprom: TODOS LOS CHIPS 24Cxx VALIDADOS ==="
echo "Escritura, verificación (OK y fallo), lectura y borrado en ${#CHIPS[@]} chips."
exit 0
