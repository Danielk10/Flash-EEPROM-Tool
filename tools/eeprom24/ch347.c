// SPDX-License-Identifier: GPL-3.0-or-later
// Adaptador I2C para CH347T (1a86:55db) y CH347F (1a86:55de) con verificación
// de modo, interfaz y extremos bulk antes de transferir.
#include "adapter.h"
#include "ch347eeprom.h"
#include <stdio.h>
#include <string.h>
#include <unistd.h>

#define CH347T_PID 0x55db
#define CH347F_PID 0x55de
#define CH347T_I2C_IFACE 2
#define CH347F_I2C_IFACE 4

const char *programmer = "CH347T/F (1a86:55db/55de)";
static libusb_device_handle *handle;
static int claimed_interface = -1;
FILE *debugout, *verbout; // Referencias externas de ch347funcs.c
int ch347_i2c_xfer(libusb_device_handle *, struct i2c_msg *, unsigned);

static bool interface_has_ch347_endpoints(libusb_device *dev, int iface_num) {
    struct libusb_config_descriptor *cfg = NULL;
    if (libusb_get_active_config_descriptor(dev, &cfg) != 0 || !cfg) {
        // En el entorno parcheado con descriptor mínimo de Android puede no haber
        // config descriptor completo; permitir continuar si el VID/PID coincide.
        return true;
    }
    bool has_out = false;
    bool has_in = false;
    bool found_iface = false;
    for (int i = 0; i < cfg->bNumInterfaces; ++i) {
        const struct libusb_interface *itf = &cfg->interface[i];
        for (int a = 0; a < itf->num_altsetting; ++a) {
            const struct libusb_interface_descriptor *alt = &itf->altsetting[a];
            if (alt->bInterfaceNumber != iface_num) continue;
            found_iface = true;
            for (int e = 0; e < alt->bNumEndpoints; ++e) {
                uint8_t ep = alt->endpoint[e].bEndpointAddress;
                uint8_t attr = alt->endpoint[e].bmAttributes & LIBUSB_TRANSFER_TYPE_MASK;
                if (attr == LIBUSB_TRANSFER_TYPE_BULK) {
                    if (ep == BULK_WRITE_ENDPOINT) has_out = true;
                    if (ep == BULK_READ_ENDPOINT) has_in = true;
                }
            }
        }
    }
    libusb_free_config_descriptor(cfg);
    if (!found_iface) return false;
    return has_out && has_in;
}

void adapter_close(void) {
    if (handle) {
        if (claimed_interface >= 0) {
            libusb_release_interface(handle, claimed_interface);
            claimed_interface = -1;
        }
        libusb_close(handle);
        handle = NULL;
    }
    libusb_exit(NULL);
}

int adapter_open(const struct eeprom24_adapter_opts *opts) {
    debugout = verbout = stderr;
    char req_mode = opts ? opts->mode : 0;
    if (libusb_init(NULL)) return -1;

    uint16_t pid = 0;
    if (req_mode == 'T') {
        handle = libusb_open_device_with_vid_pid(NULL, USB_LOCK_VENDOR, CH347T_PID);
        pid = CH347T_PID;
    } else if (req_mode == 'F') {
        handle = libusb_open_device_with_vid_pid(NULL, USB_LOCK_VENDOR, CH347F_PID);
        pid = CH347F_PID;
    } else {
        handle = libusb_open_device_with_vid_pid(NULL, USB_LOCK_VENDOR, CH347T_PID);
        if (handle) {
            pid = CH347T_PID;
        } else {
            handle = libusb_open_device_with_vid_pid(NULL, USB_LOCK_VENDOR, CH347F_PID);
            if (handle) pid = CH347F_PID;
        }
    }

    if (!handle) {
        libusb_exit(NULL);
        return -1;
    }

    libusb_device *dev = libusb_get_device(handle);
    int iface = (pid == CH347F_PID) ? CH347F_I2C_IFACE : CH347T_I2C_IFACE;
    programmer = (pid == CH347F_PID) ? "CH347F (1a86:55de)" : "CH347T (1a86:55db)";

    if (dev && !interface_has_ch347_endpoints(dev, iface)) {
        // Fallback: comprobar la interfaz alternativa si el firmware expone modo distinto
        int alt_iface = (iface == CH347F_I2C_IFACE) ? CH347T_I2C_IFACE : CH347F_I2C_IFACE;
        if (interface_has_ch347_endpoints(dev, alt_iface)) {
            iface = alt_iface;
        } else {
            fprintf(stderr, "CH347: expected bulk endpoints 0x06/0x86 missing on interface %d\n", iface);
            adapter_close();
            return -1;
        }
    }

    if (libusb_claim_interface(handle, iface)) {
        adapter_close();
        return -1;
    }
    claimed_interface = iface;

    if (ch347setstream(handle, ch347_I2C_STANDARD_SPEED)) {
        adapter_close();
        return -1;
    }
    return 0;
}

int transfer_ex(const struct eeprom24_xfer *xfer) {
    if (!xfer || !xfer->data || xfer->length == 0 || xfer->length > MAX_BLOCK) return -1;
    unsigned width = xfer->addr_bytes;
    uint8_t packet[2 + MAX_BLOCK];
    if (width == 2) {
        packet[0] = (uint8_t)((xfer->internal_addr >> 8) & 0xFFu);
        packet[1] = (uint8_t)(xfer->internal_addr & 0xFFu);
    } else {
        packet[0] = (uint8_t)(xfer->internal_addr & 0xFFu);
    }
    if (xfer->write) memcpy(packet + width, xfer->data, xfer->length);
    struct i2c_msg msgs[] = {
        { .addr = xfer->addr7, .flags = 0, .len = (uint16_t)(width + (xfer->write ? xfer->length : 0)), .buf = packet },
        { .addr = xfer->addr7, .flags = I2C_M_RD, .len = (uint16_t)xfer->length, .buf = xfer->data }
    };
    return ch347_i2c_xfer(handle, msgs, xfer->write ? 1 : 2);
}

int adapter_wait_ready(uint8_t addr7, unsigned timeout_ms) {
    // Poll ACK (write-cycle polling) con espera mínima y plazo por perfil.
    unsigned elapsed = 0;
    unsigned step_ms = 2;
    usleep(step_ms * 1000u);
    elapsed += step_ms;
    while (elapsed <= timeout_ms) {
        if (ch347_quick_write(handle, addr7) == 0) {
            return 0;
        }
        usleep(step_ms * 1000u);
        elapsed += step_ms;
    }
    return -1;
}
