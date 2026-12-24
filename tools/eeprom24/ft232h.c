// SPDX-License-Identifier: GPL-3.0-or-later
#include "adapter.h"
#include "ft232all.h"

const char *programmer = "FT232H (0403:6014)";

int adapter_open(void) {
    if (initFt232h()) return -1;
    if (ft232hSetSpeedI2C(100)) {
        closeFt232h();
        return -1;
    }
    return 0;
}

void adapter_close(void) {
    closeFt232h();
}

int transfer(bool write, uint8_t *data, unsigned offset, unsigned length, unsigned capacity) {
    // IMSProg codifica máscara de banco y número de bytes de dirección en dos nibbles.
    uint8_t algorithm = capacity <= 2048 ? 0x71 : 0x12;
    if (write) return ft232I2cBlockWrite(data, offset, length, length, algorithm);
    return ft232I2cBlockRead(data, offset, length, algorithm);
}
