// SPDX-License-Identifier: GPL-3.0-or-later
#include "adapter.h"
#include "ch347eeprom.h"
#include <stdio.h>
#include <string.h>

const char *programmer = "CH347T (1a86:55db)";
static libusb_device_handle *handle;
FILE *debugout, *verbout; // Referencias externas de ch347funcs.c
int ch347_i2c_xfer(libusb_device_handle *, struct i2c_msg *, unsigned);

void adapter_close(void) {
    libusb_release_interface(handle, DEFAULT_INTERFACE);
    libusb_close(handle);
    libusb_exit(NULL);
}

int adapter_open(void) {
    debugout = verbout = stderr;
    if (libusb_init(NULL)) return -1;
    // ch347configure también intenta abrir el CH341A. Usar solo el CH347T.
    handle = libusb_open_device_with_vid_pid(NULL, USB_LOCK_VENDOR, USB_LOCK_PRODUCT2);
    if (!handle || libusb_claim_interface(handle, DEFAULT_INTERFACE)) {
        if (handle) libusb_close(handle);
        libusb_exit(NULL);
        return -1;
    }
    if (ch347setstream(handle, ch347_I2C_STANDARD_SPEED)) {
        adapter_close();
        return -1;
    }
    return 0;
}

int transfer(bool write, uint8_t *data, unsigned offset, unsigned length, unsigned capacity) {
    unsigned width = capacity <= 2048 ? 1 : 2;
    uint16_t addr = EEPROM_I2C_BUS_ADDRESS | (offset >> (8 * width));
    uint8_t packet[2 + MAX_BLOCK];
    if (width == 2) packet[0] = offset >> 8;
    packet[width - 1] = offset;
    if (write) memcpy(packet + width, data, length);
    struct i2c_msg msgs[] = {
        { .addr = addr, .len = width + (write ? length : 0), .buf = packet },
        { .addr = addr, .flags = I2C_M_RD, .len = length, .buf = data }
    };
    return ch347_i2c_xfer(handle, msgs, write ? 1 : 2);
}
