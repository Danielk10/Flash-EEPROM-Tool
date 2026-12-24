#!/bin/bash
# Prueba automatizada de ch341eeprom contra el emulador CH341A.
# Valida escritura (-w), verificación (-V), lectura (-r) y borrado (-e) en los
# 11 chips 24Cxx soportados (24c01..24c1024).
#
# ch341eeprom puede devolver código de salida 0 incluso ante errores, por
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

TMP_DIR="$(mktemp -d)" || exit 1
trap 'rm -rf "$TMP_DIR"' EXIT

fail() {
    echo "❌ $*"
    exit 1
}

echo "=== VALIDANDO ch341eeprom (24Cxx I2C EEPROM) CONTRA EL EMULADOR CH341A ==="
echo "Binario: $CH341EEPROM_BIN"
echo "Emulador: $EMULATOR"
make -C "$SCRIPT_DIR" >/dev/null || fail "No se pudo compilar el emulador"

# Antes de escribir, comprobar que la libusb local lee el descriptor simulado
# y que ch341eeprom rechaza otros programadores que la app admite para SPI.
export LD_LIBRARY_PATH="$SCRIPT_DIR/local_root/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
python3 - "$CH341EEPROM_BIN" "$TMP_DIR" <<'PY' || fail "Selección de programador USB"
import os
from pathlib import Path
import struct
import subprocess
import sys
import tempfile

for name, vid, pid in [
    ("CH347T", 0x1A86, 0x55DB),
    ("CH347F", 0x1A86, 0x55DE),
    ("FT232H", 0x0403, 0x6014),
    ("FT2232H", 0x0403, 0x6010),
]:
    output = Path(sys.argv[2]) / f"{name}.bin"
    with tempfile.TemporaryFile() as usb:
        # Descriptor USB de 18 bytes, con VID y PID en little endian.
        usb.write(struct.pack("<BBHBBBBHHHBBBB", 18, 1, 0x110, 0xFF, 0, 0, 64,
                              vid, pid, 0x100, 1, 2, 0, 1))
        usb.seek(0)
        fd = usb.fileno()
        result = subprocess.run(
            [sys.argv[1], "-s", "24c256", "-r", str(output)],
            env={**os.environ, "ANDROID_USB_FD": str(fd)}, pass_fds=(fd,),
            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=10,
        )
    if (result.returncode < 0 or f"VID={vid:04x} PID={pid:04x}" not in result.stdout
            or "Couldn't open device [1a86:5512]" not in result.stdout or output.exists()):
        sys.exit(f"No se pudo confirmar el rechazo de {name}\n{result.stdout}")
    print(f"  ✅ {name} rechazado por ch341eeprom")
PY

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

# Usar bloques distintos y reproducibles para detectar lecturas del banco equivocado.
for CHIP in "${CHIPS[@]}"; do
    SIZE="${CHIP_SIZES[$CHIP]}"
    python3 - "$TMP_DIR/$CHIP.input.bin" "$SIZE" <<'PY' || fail "$CHIP: no se pudo generar la imagen"
import random
import sys
path = sys.argv[1]
size = int(sys.argv[2])
rng = random.Random(size)
data = bytes(rng.getrandbits(8) for _ in range(size))
with open(path, "wb") as f:
    f.write(data)
PY
done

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

    # 2. Verificar la EEPROM guardada durante la escritura.
    timeout 60 "$EMULATOR" --ch341a --eeprom-size "$CHIP" \
        --eeprom-file "$SAVED" "$CH341EEPROM_BIN" -s "$CHIP" -V "$IMG" \
        > "$LOG" 2>&1
    RC=$?
    [ "$RC" -eq 0 ] || fail "$CHIP verificación: emulador terminó con $RC"
    assert_no_error "$LOG" "$CHIP verificación"
    grep -Fq "Verified [$SIZE] bytes against file [$IMG]" "$LOG" \
        || fail "$CHIP verificación: falta confirmación Verified"
    echo "  ✅ Verificación OK"

    # 3. Comprobar la posición exacta del byte alterado. En la 24C1024
    # probar ambos lados del cambio de banco A16 y el último byte.
    BAD="$TMP_DIR/$CHIP.bad.bin"
    OFFSETS=("$((SIZE / 2))")
    if [ "$CHIP" = 24c1024 ]; then
        OFFSETS=(65535 65536 "$((SIZE - 1))")
    fi
    for OFFSET in "${OFFSETS[@]}"; do
        python3 - "$IMG" "$BAD" "$OFFSET" <<'PY' || fail "$CHIP: no se pudo alterar la imagen"
import sys
from pathlib import Path
data = bytearray(Path(sys.argv[1]).read_bytes())
data[int(sys.argv[3])] ^= 0x5A
Path(sys.argv[2]).write_bytes(data)
PY
        timeout 60 "$EMULATOR" --ch341a --eeprom-size "$CHIP" \
            --eeprom-file "$SAVED" "$CH341EEPROM_BIN" -s "$CHIP" -V "$BAD" \
            > "$LOG" 2>&1
        RC=$?
        [ "$RC" -eq 0 ] || fail "$CHIP verificación negativa: emulador terminó con $RC"
        grep -Fq "Verification against file [$BAD] failed at offset [$OFFSET]" "$LOG" \
            || fail "$CHIP verificación negativa: se esperaba la diferencia en $OFFSET"
        echo "  ✅ Detección de diferencia en $OFFSET OK"
    done

    # 4. Lectura (-r): el archivo leído debe coincidir con la imagen.
    rm -f "$READBACK"
    timeout 60 "$EMULATOR" --ch341a --eeprom-size "$CHIP" \
        --eeprom-file "$SAVED" "$CH341EEPROM_BIN" -s "$CHIP" -r "$READBACK" \
        > "$LOG" 2>&1
    RC=$?
    [ "$RC" -eq 0 ] || fail "$CHIP lectura: emulador terminó con $RC"
    assert_no_error "$LOG" "$CHIP lectura"
    grep -Fq "Wrote [$SIZE] bytes to file [$READBACK]" "$LOG" \
        || fail "$CHIP lectura: falta confirmación de archivo"
    assert_size "$READBACK" "$SIZE" "$CHIP lectura"
    cmp -s "$IMG" "$READBACK" || fail "$CHIP lectura: contenido distinto de la EEPROM"
    echo "  ✅ Lectura OK"

    # 5. Borrado (-e): toda la EEPROM debe quedar en 0xFF.
    rm -f "$ERASED"
    timeout 60 "$EMULATOR" --ch341a --eeprom-size "$CHIP" \
        --eeprom-file "$SAVED" --eeprom-save "$ERASED" \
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

echo ""
echo "=== ✅ ch341eeprom: TODOS LOS CHIPS 24Cxx VALIDADOS ==="
echo "Escritura, verificación (OK y fallo), lectura y borrado en ${#CHIPS[@]} chips."
exit 0
