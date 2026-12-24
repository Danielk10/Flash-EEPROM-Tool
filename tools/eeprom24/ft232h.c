// SPDX-License-Identifier: GPL-3.0-or-later
// Adaptador I2C MPSSE siguiendo FTDI AN_113 para FT232H (0403:6014),
// FT2232H (0403:6010, canales A/B) y FT4232H (0403:6011, canales A/B).
// Rechaza canales C y D porque no disponen de motor MPSSE.
#include "adapter.h"
#include <ftdi.h>
#include <stdio.h>
#include <string.h>
#include <strings.h>
#include <unistd.h>

#define FTDI_VID 0x0403
#define FT232H_PID 0x6014
#define FT2232H_PID 0x6010
#define FT4232H_PID 0x6011

// Pines MPSSE (AN_113): AD0 = SCL, AD1 = SDA_OUT, AD2 = SDA_IN (puenteado a AD1)
#define PIN_SCL 0x01u
#define PIN_SDA_OUT 0x02u

const char *programmer = "FTDI MPSSE I2C (0403:6014/6010/6011)";
static struct ftdi_context ftdi;
static bool ftdi_opened = false;

static int mpsse_write(const uint8_t *buf, int len) {
    return ftdi_write_data(&ftdi, (unsigned char *)buf, len) == len ? 0 : -1;
}

static int mpsse_read_exact(uint8_t *buf, int len) {
    int total = 0;
    for (int tries = 0; tries < 50 && total < len; ++tries) {
        int r = ftdi_read_data(&ftdi, buf + total, len - total);
        if (r < 0) return -1;
        if (r == 0) {
            usleep(1000);
            continue;
        }
        total += r;
    }
    return total == len ? 0 : -1;
}

// Emulación open-drain compatible con FT232H, FT2232H y FT4232H:
// bit en 1 -> dirección entrada (High-Z, pull-up externo a HIGH)
// bit en 0 -> dirección salida con valor 0 (LOW)
static int append_bus_state(uint8_t *buf, int idx, bool scl_high, bool sda_high) {
    uint8_t dir = 0;
    if (!scl_high) dir |= PIN_SCL;
    if (!sda_high) dir |= PIN_SDA_OUT;
    buf[idx++] = 0x80; // SET_BITS_LOW
    buf[idx++] = 0x00; // value = 0 cuando es salida
    buf[idx++] = dir;
    return idx;
}

static int i2c_start(void) {
    uint8_t cmd[48];
    int n = 0;
    // Idle: SCL=1, SDA=1
    for (int i = 0; i < 4; ++i) n = append_bus_state(cmd, n, true, true);
    // START: SDA baja con SCL alto
    for (int i = 0; i < 4; ++i) n = append_bus_state(cmd, n, true, false);
    // SCL baja manteniendo SDA bajo
    for (int i = 0; i < 4; ++i) n = append_bus_state(cmd, n, false, false);
    return mpsse_write(cmd, n);
}

static int i2c_stop(void) {
    uint8_t cmd[48];
    int n = 0;
    for (int i = 0; i < 4; ++i) n = append_bus_state(cmd, n, false, false);
    for (int i = 0; i < 4; ++i) n = append_bus_state(cmd, n, true, false);
    for (int i = 0; i < 4; ++i) n = append_bus_state(cmd, n, true, true);
    return mpsse_write(cmd, n);
}

static int i2c_write_byte_check_ack(uint8_t value) {
    uint8_t cmd[32];
    int n = 0;
    // Conducir SCL y SDA como salidas para transmitir 8 bits (MSB primero, flanco bajada)
    cmd[n++] = 0x80; cmd[n++] = 0x00; cmd[n++] = PIN_SCL | PIN_SDA_OUT;
    cmd[n++] = 0x11; cmd[n++] = 0x00; cmd[n++] = 0x00; cmd[n++] = value;
    // Liberar SDA (input) y mantener SCL bajo antes de leer ACK en flanco subida
    cmd[n++] = 0x80; cmd[n++] = 0x00; cmd[n++] = PIN_SCL;
    cmd[n++] = 0x22; cmd[n++] = 0x00; // Clock Data Bits In (1 bit)
    cmd[n++] = 0x87;                  // SEND_IMMEDIATE
    if (mpsse_write(cmd, n)) return -1;
    uint8_t ack = 0xFF;
    if (mpsse_read_exact(&ack, 1)) return -1;
    return (ack & 0x01u) == 0 ? 0 : -1;
}

static int i2c_read_byte(uint8_t *out, bool send_ack) {
    uint8_t cmd[32];
    int n = 0;
    // Liberar SDA para leer 8 bits del esclavo
    cmd[n++] = 0x80; cmd[n++] = 0x00; cmd[n++] = PIN_SCL;
    cmd[n++] = 0x20; cmd[n++] = 0x00; cmd[n++] = 0x00; // Read 1 byte
    // Enviar bit ACK (0) o NACK (1)
    cmd[n++] = 0x80; cmd[n++] = 0x00; cmd[n++] = PIN_SCL | PIN_SDA_OUT;
    cmd[n++] = 0x13; cmd[n++] = 0x00; cmd[n++] = send_ack ? 0x00u : 0xFFu;
    cmd[n++] = 0x80; cmd[n++] = 0x00; cmd[n++] = PIN_SCL;
    cmd[n++] = 0x87; // SEND_IMMEDIATE
    if (mpsse_write(cmd, n)) return -1;
    return mpsse_read_exact(out, 1);
}

void adapter_close(void) {
    if (!ftdi_opened) return;
    // Liberar todos los pines GPIO en alta impedancia antes de cerrar.
    uint8_t release[3] = { 0x80, 0x00, 0x00 };
    (void)ftdi_write_data(&ftdi, release, sizeof(release));
    (void)ftdi_set_bitmode(&ftdi, 0x00, BITMODE_RESET);
    ftdi_usb_close(&ftdi);
    ftdi_deinit(&ftdi);
    ftdi_opened = false;
}

static int try_open_pid(uint16_t pid, enum ftdi_interface iface) {
    if (ftdi_set_interface(&ftdi, iface) < 0) return -1;
    return ftdi_usb_open(&ftdi, FTDI_VID, pid) == 0 ? 0 : -1;
}

int adapter_open(const struct eeprom24_adapter_opts *opts) {
    char ch = opts ? opts->channel : 0;
    const char *model = opts ? opts->ftdi_model : NULL;

    enum ftdi_interface iface = INTERFACE_A;
    if (ch == 'B') {
        iface = INTERFACE_B;
    } else if (ch != 0 && ch != 'A') {
        // FT4232H canales C y D no tienen MPSSE.
        fprintf(stderr, "FTDI MPSSE: channel '%c' unsupported (only A and B)\n", ch);
        return -1;
    }

    if (ftdi_init(&ftdi) < 0) return -1;

    int rc = -1;
    if (model && !strcasecmp(model, "232H")) {
        if (ch == 'B') {
            fprintf(stderr, "FT232H only has channel A\n");
            ftdi_deinit(&ftdi);
            return -1;
        }
        rc = try_open_pid(FT232H_PID, INTERFACE_A);
        programmer = "FT232H (0403:6014)";
    } else if (model && !strcasecmp(model, "2232H")) {
        rc = try_open_pid(FT2232H_PID, iface);
        programmer = (iface == INTERFACE_B) ? "FT2232H ch B (0403:6010)" : "FT2232H ch A (0403:6010)";
    } else if (model && !strcasecmp(model, "4232H")) {
        rc = try_open_pid(FT4232H_PID, iface);
        programmer = (iface == INTERFACE_B) ? "FT4232H ch B (0403:6011)" : "FT4232H ch A (0403:6011)";
    } else {
        if (ch != 'B' && try_open_pid(FT232H_PID, INTERFACE_A) == 0) {
            rc = 0;
            programmer = "FT232H (0403:6014)";
        } else if (try_open_pid(FT2232H_PID, iface) == 0) {
            rc = 0;
            programmer = (iface == INTERFACE_B) ? "FT2232H ch B (0403:6010)" : "FT2232H ch A (0403:6010)";
        } else if (try_open_pid(FT4232H_PID, iface) == 0) {
            rc = 0;
            programmer = (iface == INTERFACE_B) ? "FT4232H ch B (0403:6011)" : "FT4232H ch A (0403:6011)";
        }
    }

    if (rc != 0) {
        ftdi_deinit(&ftdi);
        return -1;
    }
    ftdi_opened = true;

    if (ftdi_usb_reset(&ftdi) || ftdi_set_latency_timer(&ftdi, 2) ||
        ftdi_set_bitmode(&ftdi, 0x00, BITMODE_RESET) ||
        ftdi_set_bitmode(&ftdi, 0x00, BITMODE_MPSSE) ||
        ftdi_tcioflush(&ftdi)) {
        adapter_close();
        return -1;
    }

    // Configurar reloj MPSSE a ~100 kHz con 3-phase clocking (AN_113):
    // 60 MHz / ((1 + 199) * 2 * 1.5) = 100 kHz -> divisor = 0x00C7.
    uint8_t init_cmds[] = {
        0x8A,                   // Disable clock divide by 5 (60 MHz master)
        0x97,                   // Turn off adaptive clocking
        0x8C,                   // Enable 3-phase data clocking for I2C
        0x86, 0xC7, 0x00,       // TCK divisor = 199 -> ~100 kHz
        0x85,                   // Disable loopback
        0x80, 0x00, 0x00        // Bus idle: High-Z (pull-ups mantienen SCL/SDA en 1)
    };
    if (mpsse_write(init_cmds, (int)sizeof(init_cmds))) {
        adapter_close();
        return -1;
    }
    return 0;
}

int transfer_ex(const struct eeprom24_xfer *xfer) {
    if (!xfer || !xfer->data || xfer->length == 0 || xfer->length > MAX_BLOCK) return -1;
    uint8_t waddr = (uint8_t)(xfer->addr7 << 1);
    uint8_t raddr = (uint8_t)(waddr | 1u);

    if (i2c_start()) goto fail;
    if (i2c_write_byte_check_ack(waddr)) goto fail;
    if (xfer->addr_bytes == 2) {
        if (i2c_write_byte_check_ack((uint8_t)((xfer->internal_addr >> 8) & 0xFFu))) goto fail;
    }
    if (i2c_write_byte_check_ack((uint8_t)(xfer->internal_addr & 0xFFu))) goto fail;

    if (xfer->write) {
        for (unsigned i = 0; i < xfer->length; ++i) {
            if (i2c_write_byte_check_ack(xfer->data[i])) goto fail;
        }
        return i2c_stop();
    }

    // Repeated START para lectura secuencial
    if (i2c_start()) goto fail;
    if (i2c_write_byte_check_ack(raddr)) goto fail;
    for (unsigned i = 0; i < xfer->length; ++i) {
        bool send_ack = (i + 1 < xfer->length);
        if (i2c_read_byte(&xfer->data[i], send_ack)) goto fail;
    }
    return i2c_stop();

fail:
    (void)i2c_stop();
    return -1;
}

int adapter_wait_ready(uint8_t addr7, unsigned timeout_ms) {
    uint8_t waddr = (uint8_t)(addr7 << 1);
    unsigned elapsed = 0;
    unsigned step_ms = 2;
    usleep(step_ms * 1000u);
    elapsed += step_ms;
    while (elapsed <= timeout_ms) {
        int rc = i2c_start();
        if (rc == 0) {
            rc = i2c_write_byte_check_ack(waddr);
            (void)i2c_stop();
            if (rc == 0) return 0;
        }
        usleep(step_ms * 1000u);
        elapsed += step_ms;
    }
    return -1;
}
