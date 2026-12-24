// SPDX-License-Identifier: GPL-3.0-or-later
// memtool: motor nativo unificado para EEPROM SPI (25LC/95xxx),
// Microwire (93Cxx x8/x16), DataFlash (AT45DB 256/264B) y SPI NAND (W25N-GV).
// Soporta CH341A, CH347T/F, FT232H/FT2232H/FT4232H (canales A/B) y transporte sim:.

#define _DEFAULT_SOURCE
#define _POSIX_C_SOURCE 200809L
#include "generated_memtool_profiles.h"

#include <ctype.h>
#include <errno.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <time.h>
#include <unistd.h>

static void delay_us(unsigned us) {
    struct timespec ts;
    ts.tv_sec = (time_t)(us / 1000000u);
    ts.tv_nsec = (long)((us % 1000000u) * 1000u);
    nanosleep(&ts, NULL);
}

#ifndef MEMTOOL_SIM_ONLY
#include <libusb-1.0/libusb.h>
#include <ftdi.h>
#endif

// ── Eventos estructurados ────────────────────────────────────────────────
static bool g_events = false;

static void emit_evt(const char *phase, uint64_t done, uint64_t total, const char *code) {
    if (!g_events) return;
    printf("@@EVT phase=%s done=%llu total=%llu code=%s\n",
           phase, (unsigned long long)done, (unsigned long long)total, code);
    fflush(stdout);
}

#ifndef MEMTOOL_SIM_ONLY
// ── Bit reversal para CH341A SPI (LSB-first en el cable USB) ─────────────
static uint8_t bitrev8(uint8_t b) {
    b = (uint8_t)(((b & 0xF0u) >> 4) | ((b & 0x0Fu) << 4));
    b = (uint8_t)(((b & 0xCCu) >> 2) | ((b & 0x33u) << 2));
    b = (uint8_t)(((b & 0xAAu) >> 1) | ((b & 0x55u) << 1));
    return b;
}
#endif

// ── Capa de transporte SPI + Microwire ───────────────────────────────────
enum transport_kind {
    TR_NONE = 0,
    TR_CH341A,
    TR_CH347,
    TR_FTDI,
    TR_SIM
};

// Estado de silicio simulado para pruebas deterministas sin USB.
struct sim_state {
    char path[512];
    char family[32];
    uint8_t *buf;
    size_t buf_len;
    bool write_protected;
    bool df_binary_mode;      // true = 256/512B, false = 264/528B
    uint32_t nand_page_bytes;
    uint32_t nand_oob_bytes;
    uint32_t nand_ppb;
    uint32_t nand_blocks;
    uint32_t nand_bad_block;  // bloque defectuoso de fábrica simulado (UINT32_MAX = ninguno)
    uint32_t nand_corr_page;  // página con error ECC corregible
    uint32_t nand_uncorr_page;// página con error ECC irrecuperable
};

struct hw_transport {
    enum transport_kind kind;
    char channel;      // 'A' o 'B' para FTDI
    char ch347_mode;   // 'T', 'F' o 0 (auto)
    struct sim_state sim;
#ifndef MEMTOOL_SIM_ONLY
    libusb_context *usb_ctx;
    libusb_device_handle *usb_dev;
    int usb_iface;
    uint8_t ep_out;
    uint8_t ep_in;
    struct ftdi_context ftdi;
    bool ftdi_open;
#endif
};

static struct hw_transport g_tr;

#ifndef MEMTOOL_SIM_ONLY
#define CH341_VID 0x1a86
#define CH341_PID 0x5512
#define CH341_EP_OUT 0x02
#define CH341_EP_IN  0x82
#define CH341_CMD_UIO_STREAM 0xAB
#define CH341_CMD_SPI_STREAM 0xA8
#define CH341_UIO_OUT  0x80
#define CH341_UIO_DIR  0x40
#define CH341_UIO_END  0x20
#define CH341_UIO_IN   0x00

#define CH347T_PID 0x55db
#define CH347F_PID 0x55de
#define CH347_EP_OUT 0x06
#define CH347_EP_IN  0x86
#define CH347_CMD_SPI_SET_CFG 0xC0
#define CH347_CMD_SPI_CS_CTRL 0xC1
#define CH347_CMD_SPI_OUT_IN  0xC2

static int ch341_xfer_bulk(const uint8_t *tx, int tx_len, uint8_t *rx, int rx_len) {
    int actual = 0;
    if (tx && tx_len > 0) {
        if (libusb_bulk_transfer(g_tr.usb_dev, CH341_EP_OUT, (unsigned char *)tx, tx_len, &actual, 2000) != 0 || actual != tx_len) {
            return -1;
        }
    }
    if (rx && rx_len > 0) {
        if (libusb_bulk_transfer(g_tr.usb_dev, CH341_EP_IN, rx, rx_len, &actual, 2000) != 0 || actual != rx_len) {
            return -1;
        }
    }
    return 0;
}

static int ch341_set_cs(bool assert_low) {
    uint8_t pkt[4] = {
        CH341_CMD_UIO_STREAM,
        (uint8_t)(CH341_UIO_OUT | (assert_low ? 0x36u : 0x37u)),
        (uint8_t)(CH341_UIO_DIR | 0x3Fu),
        CH341_UIO_END
    };
    return ch341_xfer_bulk(pkt, (int)sizeof(pkt), NULL, 0);
}

static int ch341_spi_txrx(const uint8_t *tx, uint8_t *rx, size_t len) {
    size_t off = 0;
    while (off < len) {
        size_t chunk = (len - off > 31u) ? 31u : (len - off);
        uint8_t out[32];
        uint8_t in[32];
        out[0] = CH341_CMD_SPI_STREAM;
        for (size_t i = 0; i < chunk; ++i) {
            out[1 + i] = bitrev8(tx ? tx[off + i] : 0xFFu);
        }
        if (ch341_xfer_bulk(out, (int)(chunk + 1u), in, (int)chunk) != 0) return -1;
        if (rx) {
            for (size_t i = 0; i < chunk; ++i) rx[off + i] = bitrev8(in[i]);
        }
        off += chunk;
    }
    return 0;
}

// Bit-bang Microwire sobre UIO_STREAM del CH341A (CS activo en ALTO en D0, CLK D3, MOSI D5, MISO D7)
static int ch341_mw_set_pins(bool cs_high, bool clk_high, bool di_high) {
    uint8_t val = 0;
    if (cs_high) val |= 0x01u;
    if (clk_high) val |= 0x08u;
    if (di_high) val |= 0x20u;
    uint8_t pkt[4] = {
        CH341_CMD_UIO_STREAM,
        (uint8_t)(CH341_UIO_OUT | val),
        (uint8_t)(CH341_UIO_DIR | 0x29u), // D0, D3, D5 salidas; D7 entrada
        CH341_UIO_END
    };
    return ch341_xfer_bulk(pkt, (int)sizeof(pkt), NULL, 0);
}

static int ch341_mw_clock_bit(bool cs_high, bool di_high, int *do_out) {
    uint8_t lo = (uint8_t)((cs_high ? 0x01u : 0x00u) | (di_high ? 0x20u : 0x00u));
    uint8_t hi = (uint8_t)(lo | 0x08u);
    uint8_t pkt[6] = {
        CH341_CMD_UIO_STREAM,
        (uint8_t)(CH341_UIO_OUT | lo),
        (uint8_t)(CH341_UIO_OUT | hi),
        CH341_UIO_IN,
        (uint8_t)(CH341_UIO_OUT | lo),
        CH341_UIO_END
    };
    uint8_t st = 0;
    if (ch341_xfer_bulk(pkt, (int)sizeof(pkt), &st, 1) != 0) return -1;
    if (do_out) *do_out = (st & 0x80u) ? 1 : 0;
    return 0;
}

static int ch347_spi_cs(bool assert_low) {
    uint8_t pkt[13];
    memset(pkt, 0, sizeof(pkt));
    pkt[0] = CH347_CMD_SPI_CS_CTRL;
    pkt[1] = 10;
    pkt[2] = 0;
    pkt[3] = assert_low ? 0x80u : 0xC0u; // CS1 enable + active low / deassert
    int actual = 0;
    return (libusb_bulk_transfer(g_tr.usb_dev, CH347_EP_OUT, pkt, (int)sizeof(pkt), &actual, 2000) == 0 && actual == (int)sizeof(pkt)) ? 0 : -1;
}

static int ch347_spi_txrx(const uint8_t *tx, uint8_t *rx, size_t len) {
    size_t off = 0;
    while (off < len) {
        size_t chunk = (len - off > 500u) ? 500u : (len - off);
        uint8_t pkt[512];
        uint8_t rbuf[512];
        pkt[0] = CH347_CMD_SPI_OUT_IN;
        pkt[1] = (uint8_t)(chunk & 0xFFu);
        pkt[2] = (uint8_t)((chunk >> 8) & 0xFFu);
        for (size_t i = 0; i < chunk; ++i) pkt[3 + i] = tx ? tx[off + i] : 0xFFu;
        int actual = 0;
        if (libusb_bulk_transfer(g_tr.usb_dev, CH347_EP_OUT, pkt, (int)(chunk + 3u), &actual, 2000) != 0) return -1;
        if (libusb_bulk_transfer(g_tr.usb_dev, CH347_EP_IN, rbuf, (int)(chunk + 3u), &actual, 2000) != 0 || actual < (int)(chunk + 3u)) return -1;
        if (rx) memcpy(rx + off, rbuf + 3, chunk);
        off += chunk;
    }
    return 0;
}

static int ftdi_spi_cs(bool assert_low) {
    // AD0=SCK(out), AD1=MOSI(out), AD2=MISO(in), AD3=CS(out)
    uint8_t cmd[3] = { 0x80, (uint8_t)(assert_low ? 0x00u : 0x08u), 0x0Bu };
    return ftdi_write_data(&g_tr.ftdi, cmd, 3) == 3 ? 0 : -1;
}

static int ftdi_spi_txrx(const uint8_t *tx, uint8_t *rx, size_t len) {
    size_t off = 0;
    while (off < len) {
        size_t chunk = (len - off > 256u) ? 256u : (len - off);
        uint8_t cmd[264];
        cmd[0] = 0x31; // MPSSE_DO_WRITE | MPSSE_DO_READ | MPSSE_WRITE_NEG
        cmd[1] = (uint8_t)((chunk - 1u) & 0xFFu);
        cmd[2] = (uint8_t)(((chunk - 1u) >> 8) & 0xFFu);
        for (size_t i = 0; i < chunk; ++i) cmd[3 + i] = tx ? tx[off + i] : 0xFFu;
        cmd[3 + chunk] = 0x87; // SEND_IMMEDIATE
        if (ftdi_write_data(&g_tr.ftdi, cmd, (int)(chunk + 4u)) != (int)(chunk + 4u)) return -1;
        uint8_t rbuf[256];
        size_t got = 0;
        for (int tries = 0; tries < 50 && got < chunk; ++tries) {
            int r = ftdi_read_data(&g_tr.ftdi, rbuf + got, (int)(chunk - got));
            if (r < 0) return -1;
            if (r == 0) { delay_us(1000); continue; }
            got += (size_t)r;
        }
        if (got != chunk) return -1;
        if (rx) memcpy(rx + off, rbuf, chunk);
        off += chunk;
    }
    return 0;
}

static int ftdi_mw_set_pins(bool cs_high, bool clk_high, bool di_high) {
    uint8_t val = (uint8_t)((clk_high ? 0x01u : 0x00u) | (di_high ? 0x02u : 0x00u) | (cs_high ? 0x08u : 0x00u));
    uint8_t cmd[3] = { 0x80, val, 0x0Bu };
    return ftdi_write_data(&g_tr.ftdi, cmd, 3) == 3 ? 0 : -1;
}

static int ftdi_mw_clock_bit(bool cs_high, bool di_high, int *do_out) {
    uint8_t lo = (uint8_t)((di_high ? 0x02u : 0x00u) | (cs_high ? 0x08u : 0x00u));
    uint8_t hi = (uint8_t)(lo | 0x01u);
    uint8_t cmd[11] = {
        0x80, lo, 0x0Bu,
        0x80, hi, 0x0Bu,
        0x81, // GET_BITS_LOW
        0x80, lo, 0x0Bu,
        0x87
    };
    if (ftdi_write_data(&g_tr.ftdi, cmd, (int)sizeof(cmd)) != (int)sizeof(cmd)) return -1;
    uint8_t st = 0;
    for (int tries = 0; tries < 50; ++tries) {
        int r = ftdi_read_data(&g_tr.ftdi, &st, 1);
        if (r < 0) return -1;
        if (r == 1) {
            if (do_out) *do_out = (st & 0x04u) ? 1 : 0; // AD2 = MISO/DO
            return 0;
        }
        delay_us(1000);
    }
    return -1;
}
#endif

static int spi_transaction(const uint8_t *tx, uint8_t *rx, size_t len) {
#ifndef MEMTOOL_SIM_ONLY
    if (g_tr.kind == TR_CH341A) {
        if (ch341_set_cs(true) != 0) return -1;
        int rc = ch341_spi_txrx(tx, rx, len);
        (void)ch341_set_cs(false);
        return rc;
    }
    if (g_tr.kind == TR_CH347) {
        if (ch347_spi_cs(true) != 0) return -1;
        int rc = ch347_spi_txrx(tx, rx, len);
        (void)ch347_spi_cs(false);
        return rc;
    }
    if (g_tr.kind == TR_FTDI) {
        if (ftdi_spi_cs(true) != 0) return -1;
        int rc = ftdi_spi_txrx(tx, rx, len);
        (void)ftdi_spi_cs(false);
        return rc;
    }
#endif
    (void)tx; (void)rx; (void)len;
    return -1;
}

static int transport_open(const char *transport_arg, char channel, char ch347_mode, const char *family) {
    memset(&g_tr, 0, sizeof(g_tr));
    g_tr.channel = channel;
    g_tr.ch347_mode = ch347_mode;

    if (!transport_arg || !strcmp(transport_arg, "ch341a")) {
        g_tr.kind = TR_CH341A;
    } else if (!strcmp(transport_arg, "ch347") || !strcmp(transport_arg, "ch347t") || !strcmp(transport_arg, "ch347f")) {
        if (family && !strcasecmp(family, "microwire")) {
            fprintf(stderr, "Error: Microwire (93Cxx) is excluded from CH347 profile (no compatible controller)\n");
            return -1;
        }
        g_tr.kind = TR_CH347;
        if (!strcmp(transport_arg, "ch347t")) g_tr.ch347_mode = 'T';
        if (!strcmp(transport_arg, "ch347f")) g_tr.ch347_mode = 'F';
    } else if (!strcmp(transport_arg, "ftdi") || !strcmp(transport_arg, "ft232h") ||
               !strcmp(transport_arg, "ft2232h") || !strcmp(transport_arg, "ft4232h")) {
        if (channel != 0 && channel != 'A' && channel != 'B') {
            fprintf(stderr, "Error: FTDI MPSSE supports channels A and B only (rejected '%c')\n", channel);
            return -1;
        }
        g_tr.kind = TR_FTDI;
    } else if (!strncmp(transport_arg, "sim:", 4)) {
        g_tr.kind = TR_SIM;
        snprintf(g_tr.sim.path, sizeof(g_tr.sim.path), "%s", transport_arg + 4);
        snprintf(g_tr.sim.family, sizeof(g_tr.sim.family), "%s", family ? family : "");
        g_tr.sim.write_protected = getenv("SIM_WRITE_PROTECT") != NULL;
        g_tr.sim.df_binary_mode = getenv("SIM_DF_264") == NULL;
        g_tr.sim.nand_bad_block = getenv("SIM_NAND_BAD_BLOCK") ? (uint32_t)strtoul(getenv("SIM_NAND_BAD_BLOCK"), NULL, 0) : UINT32_MAX;
        g_tr.sim.nand_corr_page = getenv("SIM_NAND_ECC_CORR_PAGE") ? (uint32_t)strtoul(getenv("SIM_NAND_ECC_CORR_PAGE"), NULL, 0) : UINT32_MAX;
        g_tr.sim.nand_uncorr_page = getenv("SIM_NAND_ECC_UNCORR_PAGE") ? (uint32_t)strtoul(getenv("SIM_NAND_ECC_UNCORR_PAGE"), NULL, 0) : UINT32_MAX;
        return 0;
    } else {
        fprintf(stderr, "Error: unknown transport '%s'\n", transport_arg);
        return -1;
    }

#ifdef MEMTOOL_SIM_ONLY
    fprintf(stderr, "Error: host sim-only build does not support USB transport '%s'\n", transport_arg);
    return -1;
#else
    if (g_tr.kind == TR_CH341A) {
        if (libusb_init(&g_tr.usb_ctx) != 0) return -1;
        g_tr.usb_dev = libusb_open_device_with_vid_pid(g_tr.usb_ctx, CH341_VID, CH341_PID);
        if (!g_tr.usb_dev || libusb_claim_interface(g_tr.usb_dev, 0) != 0) {
            if (g_tr.usb_dev) libusb_close(g_tr.usb_dev);
            libusb_exit(g_tr.usb_ctx);
            return -1;
        }
        g_tr.usb_iface = 0;
        return 0;
    }

    if (g_tr.kind == TR_CH347) {
        if (libusb_init(&g_tr.usb_ctx) != 0) return -1;
        uint16_t pid = 0;
        if (g_tr.ch347_mode == 'T') {
            g_tr.usb_dev = libusb_open_device_with_vid_pid(g_tr.usb_ctx, CH341_VID, CH347T_PID);
            pid = CH347T_PID;
        } else if (g_tr.ch347_mode == 'F') {
            g_tr.usb_dev = libusb_open_device_with_vid_pid(g_tr.usb_ctx, CH341_VID, CH347F_PID);
            pid = CH347F_PID;
        } else {
            g_tr.usb_dev = libusb_open_device_with_vid_pid(g_tr.usb_ctx, CH341_VID, CH347T_PID);
            if (g_tr.usb_dev) pid = CH347T_PID;
            else {
                g_tr.usb_dev = libusb_open_device_with_vid_pid(g_tr.usb_ctx, CH341_VID, CH347F_PID);
                if (g_tr.usb_dev) pid = CH347F_PID;
            }
        }
        int iface = (pid == CH347F_PID) ? 4 : 2;
        if (!g_tr.usb_dev || libusb_claim_interface(g_tr.usb_dev, iface) != 0) {
            if (g_tr.usb_dev) libusb_close(g_tr.usb_dev);
            libusb_exit(g_tr.usb_ctx);
            return -1;
        }
        g_tr.usb_iface = iface;
        // Configurar SPI modo 0, ~1.875 MHz (prescaler 5)
        uint8_t cfg[29];
        memset(cfg, 0, sizeof(cfg));
        cfg[0] = CH347_CMD_SPI_SET_CFG;
        cfg[1] = 26;
        cfg[2] = 0;
        cfg[3] = 0x00; // Mode 0
        cfg[14] = 5;   // Clock divisor
        int actual = 0;
        (void)libusb_bulk_transfer(g_tr.usb_dev, CH347_EP_OUT, cfg, (int)sizeof(cfg), &actual, 2000);
        uint8_t resp[32];
        (void)libusb_bulk_transfer(g_tr.usb_dev, CH347_EP_IN, resp, (int)sizeof(resp), &actual, 500);
        return 0;
    }

    if (g_tr.kind == TR_FTDI) {
        if (ftdi_init(&g_tr.ftdi) < 0) return -1;
        enum ftdi_interface iface = (g_tr.channel == 'B') ? INTERFACE_B : INTERFACE_A;
        if (ftdi_set_interface(&g_tr.ftdi, iface) < 0) { ftdi_deinit(&g_tr.ftdi); return -1; }
        int rc = -1;
        if (g_tr.channel != 'B' && ftdi_usb_open(&g_tr.ftdi, 0x0403, 0x6014) == 0) rc = 0;
        else if (ftdi_usb_open(&g_tr.ftdi, 0x0403, 0x6010) == 0) rc = 0;
        else if (ftdi_usb_open(&g_tr.ftdi, 0x0403, 0x6011) == 0) rc = 0;
        if (rc != 0) { ftdi_deinit(&g_tr.ftdi); return -1; }
        g_tr.ftdi_open = true;
        if (ftdi_usb_reset(&g_tr.ftdi) || ftdi_set_latency_timer(&g_tr.ftdi, 2) ||
            ftdi_set_bitmode(&g_tr.ftdi, 0, BITMODE_RESET) ||
            ftdi_set_bitmode(&g_tr.ftdi, 0, BITMODE_MPSSE) ||
            ftdi_tcioflush(&g_tr.ftdi)) {
            return -1;
        }
        uint8_t init_cmds[] = { 0x8A, 0x97, 0x8D, 0x85, 0x86, 0x0E, 0x00, 0x80, 0x08, 0x0B };
        if (ftdi_write_data(&g_tr.ftdi, init_cmds, (int)sizeof(init_cmds)) != (int)sizeof(init_cmds)) return -1;
        return 0;
    }
    return -1;
#endif
}

static void transport_close(void) {
    if (g_tr.sim.buf) {
        free(g_tr.sim.buf);
        g_tr.sim.buf = NULL;
    }
#ifndef MEMTOOL_SIM_ONLY
    if (g_tr.ftdi_open) {
        uint8_t rel[3] = { 0x80, 0x00, 0x00 };
        (void)ftdi_write_data(&g_tr.ftdi, rel, 3);
        (void)ftdi_set_bitmode(&g_tr.ftdi, 0, BITMODE_RESET);
        ftdi_usb_close(&g_tr.ftdi);
        ftdi_deinit(&g_tr.ftdi);
        g_tr.ftdi_open = false;
    }
    if (g_tr.usb_dev) {
        libusb_release_interface(g_tr.usb_dev, g_tr.usb_iface);
        libusb_close(g_tr.usb_dev);
        g_tr.usb_dev = NULL;
    }
    if (g_tr.usb_ctx) {
        libusb_exit(g_tr.usb_ctx);
        g_tr.usb_ctx = NULL;
    }
#endif
}

// ── Utilidades de archivos (64-bit) ──────────────────────────────────────
static bool load_exact_file(const char *path, uint8_t *buf, size_t expected) {
    FILE *fp = fopen(path, "rb");
    if (!fp) { perror(path); return false; }
    size_t r = fread(buf, 1, expected, fp);
    int extra = fgetc(fp);
    bool err = ferror(fp) != 0;
    fclose(fp);
    if (r != expected || extra != EOF || err) {
        fprintf(stderr, "Error: image size mismatch (expected exactly %zu bytes)\n", expected);
        return false;
    }
    return true;
}

static bool save_atomic_file(const char *path, const uint8_t *buf, size_t len) {
    FILE *fp = fopen(path, "wb");
    if (!fp) { perror(path); return false; }
    bool ok = fwrite(buf, 1, len, fp) == len && fflush(fp) == 0;
    if (fclose(fp) != 0 || !ok) {
        perror(path);
        remove(path);
        return false;
    }
    return true;
}

static bool sim_load_backing(size_t size) {
    g_tr.sim.buf = (uint8_t *)malloc(size);
    if (!g_tr.sim.buf) return false;
    g_tr.sim.buf_len = size;
    memset(g_tr.sim.buf, 0xFF, size);
    FILE *fp = fopen(g_tr.sim.path, "rb");
    if (fp) {
        size_t r = fread(g_tr.sim.buf, 1, size, fp);
        (void)r;
        fclose(fp);
    }
    return true;
}

static bool sim_flush_backing(void) {
    return save_atomic_file(g_tr.sim.path, g_tr.sim.buf, g_tr.sim.buf_len);
}

// ════════════════════════════════════════════════════════════════════════
// 1. SPI EEPROM (25LC / 95xxx)
// ════════════════════════════════════════════════════════════════════════
static const struct spi_eeprom_profile *find_spi_eeprom(const char *name) {
    for (unsigned i = 0; i < SPI_EEPROM_PROFILE_COUNT; ++i) {
        if (!strcasecmp(name, SPI_EEPROM_PROFILES[i].name)) return &SPI_EEPROM_PROFILES[i];
    }
    return NULL;
}

static int spi_eeprom_rdsr(uint8_t *sr) {
    if (g_tr.kind == TR_SIM) {
        *sr = g_tr.sim.write_protected ? 0x0Cu : 0x00u; // BP1|BP0 si protegido
        return 0;
    }
    uint8_t tx[2] = { 0x05, 0xFF };
    uint8_t rx[2] = { 0, 0 };
    if (spi_transaction(tx, rx, 2) != 0) return -1;
    *sr = rx[1];
    return 0;
}

static int spi_eeprom_wren(void) {
    if (g_tr.kind == TR_SIM) return 0;
    uint8_t tx[1] = { 0x06 };
    return spi_transaction(tx, NULL, 1);
}

static int spi_eeprom_wait_wip(uint16_t cycle_ms) {
    if (g_tr.kind == TR_SIM) return 0;
    unsigned timeout = (unsigned)cycle_ms * 10u + 20u;
    for (unsigned elapsed = 0; elapsed <= timeout; elapsed += 2u) {
        uint8_t sr = 0xFF;
        if (spi_eeprom_rdsr(&sr) != 0) return -1;
        if ((sr & 0x01u) == 0) return 0;
        delay_us(2000);
    }
    return -1;
}

static int spi_eeprom_read_chunk(const struct spi_eeprom_profile *p, uint32_t addr, uint8_t *out, uint32_t len) {
    if (g_tr.kind == TR_SIM) {
        if (addr + len > g_tr.sim.buf_len) return -1;
        memcpy(out, g_tr.sim.buf + addr, len);
        return 0;
    }
    uint8_t tx[4 + 256];
    uint8_t rx[4 + 256];
    if (len > 256u) return -1;
    uint8_t op = 0x03u;
    if (p->a8_in_opcode && (addr & 0x100u)) op |= 0x08u;
    size_t hdr = 1u + p->address_bytes;
    tx[0] = op;
    if (p->address_bytes == 1) {
        tx[1] = (uint8_t)(addr & 0xFFu);
    } else if (p->address_bytes == 2) {
        tx[1] = (uint8_t)((addr >> 8) & 0xFFu);
        tx[2] = (uint8_t)(addr & 0xFFu);
    } else {
        tx[1] = (uint8_t)((addr >> 16) & 0xFFu);
        tx[2] = (uint8_t)((addr >> 8) & 0xFFu);
        tx[3] = (uint8_t)(addr & 0xFFu);
    }
    memset(tx + hdr, 0xFF, len);
    if (spi_transaction(tx, rx, hdr + len) != 0) return -1;
    memcpy(out, rx + hdr, len);
    return 0;
}

static int spi_eeprom_write_page(const struct spi_eeprom_profile *p, uint32_t addr, const uint8_t *data, uint32_t len) {
    if (len == 0 || (addr % p->page_bytes) + len > p->page_bytes) return -1;
    if (g_tr.kind == TR_SIM) {
        if (g_tr.sim.write_protected) return -1;
        if (addr + len > g_tr.sim.buf_len) return -1;
        memcpy(g_tr.sim.buf + addr, data, len);
        return 0;
    }
    if (spi_eeprom_wren() != 0) return -1;
    uint8_t tx[4 + 256];
    if (len > 256u) return -1;
    uint8_t op = 0x02u;
    if (p->a8_in_opcode && (addr & 0x100u)) op |= 0x08u;
    size_t hdr = 1u + p->address_bytes;
    tx[0] = op;
    if (p->address_bytes == 1) {
        tx[1] = (uint8_t)(addr & 0xFFu);
    } else if (p->address_bytes == 2) {
        tx[1] = (uint8_t)((addr >> 8) & 0xFFu);
        tx[2] = (uint8_t)(addr & 0xFFu);
    } else {
        tx[1] = (uint8_t)((addr >> 16) & 0xFFu);
        tx[2] = (uint8_t)((addr >> 8) & 0xFFu);
        tx[3] = (uint8_t)(addr & 0xFFu);
    }
    memcpy(tx + hdr, data, len);
    if (spi_transaction(tx, NULL, hdr + len) != 0) return -1;
    return spi_eeprom_wait_wip(p->write_cycle_ms);
}

static int run_spi_eeprom(const struct spi_eeprom_profile *p, char action, const char *file_path) {
    if (g_tr.kind == TR_SIM && !sim_load_backing(p->capacity_bytes)) return 1;
    uint8_t *img = (uint8_t *)malloc(p->capacity_bytes);
    uint8_t *ver = (uint8_t *)malloc(p->capacity_bytes);
    if (!img || !ver) { free(img); free(ver); return 1; }

    uint8_t sr = 0;
    if (spi_eeprom_rdsr(&sr) != 0) {
        fprintf(stderr, "Error: failed reading SPI EEPROM status register\n");
        free(img); free(ver); return 1;
    }
    printf("SPI EEPROM %s (%u B, page %u B, addr %u B, SR=0x%02X)\n",
           p->name, p->capacity_bytes, p->page_bytes, p->address_bytes, sr);

    if (action == 'w' || action == 'e') {
        // Evitar cambios automáticos de protección: rechazar escritura si BP0/BP1 están activos.
        if ((sr & 0x0Cu) != 0) {
            fprintf(stderr, "Error: chip is write-protected (SR=0x%02X, BP bits set); automatic unlock is disabled\n", sr);
            emit_evt("error", 0, p->capacity_bytes, "WRITE_PROTECTED");
            free(img); free(ver); return 1;
        }
        if (action == 'e') {
            memset(img, 0xFF, p->capacity_bytes);
        } else if (!load_exact_file(file_path, img, p->capacity_bytes)) {
            free(img); free(ver); return 1;
        }
        emit_evt(action == 'e' ? "erase" : "write", 0, p->capacity_bytes, "START");
        for (uint32_t pos = 0; pos < p->capacity_bytes; ) {
            uint32_t page_rem = p->page_bytes - (pos % p->page_bytes);
            uint32_t rem = p->capacity_bytes - pos;
            uint32_t chunk = page_rem < rem ? page_rem : rem;
            if (chunk > 256u) chunk = 256u;
            if (spi_eeprom_write_page(p, pos, img + pos, chunk) != 0) {
                fprintf(stderr, "Error: write failed at offset %u\n", pos);
                emit_evt("error", pos, p->capacity_bytes, "WRITE_ERROR");
                free(img); free(ver); return 1;
            }
            pos += chunk;
            emit_evt(action == 'e' ? "erase" : "write", pos, p->capacity_bytes, "PROGRESS");
        }
        if (g_tr.kind == TR_SIM && !sim_flush_backing()) { free(img); free(ver); return 1; }
    } else if (action == 'V') {
        if (!load_exact_file(file_path, img, p->capacity_bytes)) { free(img); free(ver); return 1; }
    }

    emit_evt(action == 'r' ? "read" : "verify", 0, p->capacity_bytes, "START");
    for (uint32_t pos = 0; pos < p->capacity_bytes; ) {
        uint32_t rem = p->capacity_bytes - pos;
        uint32_t chunk = rem > 256u ? 256u : rem;
        if (spi_eeprom_read_chunk(p, pos, ver + pos, chunk) != 0) {
            fprintf(stderr, "Error: read failed at offset %u\n", pos);
            emit_evt("error", pos, p->capacity_bytes, "READ_ERROR");
            free(img); free(ver); return 1;
        }
        pos += chunk;
    }

    int rc = 0;
    if (action == 'r') {
        if (!save_atomic_file(file_path, ver, p->capacity_bytes)) rc = 1;
        else printf("Read [%u B] OK\n", p->capacity_bytes);
    } else {
        for (uint32_t i = 0; i < p->capacity_bytes; ++i) {
            if (img[i] != ver[i]) {
                fprintf(stderr, "Mismatch at offset %u (expected 0x%02X, got 0x%02X)\n", i, img[i], ver[i]);
                emit_evt("error", i, p->capacity_bytes, "MISMATCH");
                rc = 1;
                break;
            }
        }
        if (rc == 0) printf("Verified [%u B] OK\n", p->capacity_bytes);
    }
    if (rc == 0) emit_evt("done", p->capacity_bytes, p->capacity_bytes, "OK");
    free(img); free(ver);
    return rc;
}

// ════════════════════════════════════════════════════════════════════════
// 2. MICROWIRE (93Cxx x8 / x16)
// ════════════════════════════════════════════════════════════════════════
static const struct microwire_profile *find_microwire(const char *name) {
    for (unsigned i = 0; i < MICROWIRE_PROFILE_COUNT; ++i) {
        if (!strcasecmp(name, MICROWIRE_PROFILES[i].name)) return &MICROWIRE_PROFILES[i];
    }
    return NULL;
}

static int mw_send_bits(uint32_t val, int nbits) {
#ifndef MEMTOOL_SIM_ONLY
    for (int i = nbits - 1; i >= 0; --i) {
        bool bit = ((val >> i) & 1u) != 0;
        int rc = (g_tr.kind == TR_CH341A) ? ch341_mw_clock_bit(true, bit, NULL)
                                          : ftdi_mw_clock_bit(true, bit, NULL);
        if (rc != 0) return -1;
    }
    return 0;
#else
    (void)val; (void)nbits; return -1;
#endif
}

static int mw_recv_bits(uint32_t *out, int nbits) {
#ifndef MEMTOOL_SIM_ONLY
    uint32_t v = 0;
    for (int i = 0; i < nbits; ++i) {
        int bit = 0;
        int rc = (g_tr.kind == TR_CH341A) ? ch341_mw_clock_bit(true, false, &bit)
                                          : ftdi_mw_clock_bit(true, false, &bit);
        if (rc != 0) return -1;
        v = (v << 1) | (uint32_t)(bit & 1);
    }
    *out = v;
    return 0;
#else
    (void)out; (void)nbits; return -1;
#endif
}

static int mw_cs(bool high) {
#ifndef MEMTOOL_SIM_ONLY
    return (g_tr.kind == TR_CH341A) ? ch341_mw_set_pins(high, false, false)
                                    : ftdi_mw_set_pins(high, false, false);
#else
    (void)high; return -1;
#endif
}

static int mw_ewen_ewds(const struct microwire_profile *p, bool enable) {
    if (g_tr.kind == TR_SIM) return 0;
    // Start bit (1) + opcode (00) + 11... (EWEN) o 00... (EWDS)
    uint32_t prefix = enable ? 3u : 0u;
    uint32_t cmd = (4u << p->addr_bits) | (prefix << (p->addr_bits - 2u));
    if (mw_cs(true) != 0) return -1;
    int rc = mw_send_bits(cmd, 3 + p->addr_bits);
    (void)mw_cs(false);
    return rc;
}

static int mw_read_word(const struct microwire_profile *p, uint32_t word_addr, uint16_t *word_out) {
    if (g_tr.kind == TR_SIM) {
        if (p->org_bits == 16) {
            size_t off = word_addr * 2u;
            if (off + 2u > g_tr.sim.buf_len) return -1;
            // Orden documentado: little-endian en volcado
            *word_out = (uint16_t)(g_tr.sim.buf[off] | ((uint16_t)g_tr.sim.buf[off + 1] << 8));
        } else {
            if (word_addr >= g_tr.sim.buf_len) return -1;
            *word_out = g_tr.sim.buf[word_addr];
        }
        return 0;
    }
    // Start(1) + READ(10) + addr
    uint32_t cmd = (6u << p->addr_bits) | (word_addr & ((1u << p->addr_bits) - 1u));
    uint32_t val = 0;
    if (mw_cs(true) != 0) return -1;
    int rc = mw_send_bits(cmd, 3 + p->addr_bits);
    if (rc == 0) rc = mw_recv_bits(&val, p->org_bits);
    (void)mw_cs(false);
    if (rc == 0) *word_out = (uint16_t)val;
    return rc;
}

static int mw_write_word(const struct microwire_profile *p, uint32_t word_addr, uint16_t word_val) {
    if (g_tr.kind == TR_SIM) {
        if (g_tr.sim.write_protected) return -1;
        if (p->org_bits == 16) {
            size_t off = word_addr * 2u;
            if (off + 2u > g_tr.sim.buf_len) return -1;
            g_tr.sim.buf[off] = (uint8_t)(word_val & 0xFFu);
            g_tr.sim.buf[off + 1] = (uint8_t)((word_val >> 8) & 0xFFu);
        } else {
            if (word_addr >= g_tr.sim.buf_len) return -1;
            g_tr.sim.buf[word_addr] = (uint8_t)(word_val & 0xFFu);
        }
        return 0;
    }
    // Start(1) + WRITE(01) + addr + data
    uint32_t cmd = (5u << p->addr_bits) | (word_addr & ((1u << p->addr_bits) - 1u));
    if (mw_cs(true) != 0) return -1;
    int rc = mw_send_bits(cmd, 3 + p->addr_bits);
    if (rc == 0) rc = mw_send_bits(word_val, p->org_bits);
    (void)mw_cs(false);
    if (rc == 0) delay_us((unsigned)p->write_cycle_ms * 1000u);
    return rc;
}

static int run_microwire(const struct microwire_profile *p, char action, const char *file_path) {
    if (g_tr.kind == TR_SIM && !sim_load_backing(p->capacity_bytes)) return 1;
    uint32_t bytes_per_word = p->org_bits / 8u;
    uint32_t word_count = p->capacity_bytes / bytes_per_word;
    printf("Microwire %s (%u B, org=x%u, words=%u, byte_order=%s)\n",
           p->name, p->capacity_bytes, p->org_bits, word_count,
           p->org_bits == 16 ? "little-endian" : "byte");

    uint8_t *img = (uint8_t *)malloc(p->capacity_bytes);
    uint8_t *ver = (uint8_t *)malloc(p->capacity_bytes);
    if (!img || !ver) { free(img); free(ver); return 1; }

    if (action == 'w' || action == 'e') {
        if (action == 'e') memset(img, 0xFF, p->capacity_bytes);
        else if (!load_exact_file(file_path, img, p->capacity_bytes)) { free(img); free(ver); return 1; }
        if (mw_ewen_ewds(p, true) != 0) { free(img); free(ver); return 1; }
        emit_evt(action == 'e' ? "erase" : "write", 0, p->capacity_bytes, "START");
        for (uint32_t w = 0; w < word_count; ++w) {
            uint16_t val = (p->org_bits == 16)
                ? (uint16_t)(img[w * 2u] | ((uint16_t)img[w * 2u + 1u] << 8))
                : img[w];
            if (mw_write_word(p, w, val) != 0) {
                (void)mw_ewen_ewds(p, false);
                fprintf(stderr, "Error: Microwire write failed at word %u\n", w);
                emit_evt("error", w * bytes_per_word, p->capacity_bytes, "WRITE_ERROR");
                free(img); free(ver); return 1;
            }
        }
        (void)mw_ewen_ewds(p, false);
        if (g_tr.kind == TR_SIM && !sim_flush_backing()) { free(img); free(ver); return 1; }
    } else if (action == 'V') {
        if (!load_exact_file(file_path, img, p->capacity_bytes)) { free(img); free(ver); return 1; }
    }

    emit_evt(action == 'r' ? "read" : "verify", 0, p->capacity_bytes, "START");
    for (uint32_t w = 0; w < word_count; ++w) {
        uint16_t val = 0;
        if (mw_read_word(p, w, &val) != 0) {
            fprintf(stderr, "Error: Microwire read failed at word %u\n", w);
            emit_evt("error", w * bytes_per_word, p->capacity_bytes, "READ_ERROR");
            free(img); free(ver); return 1;
        }
        if (p->org_bits == 16) {
            ver[w * 2u] = (uint8_t)(val & 0xFFu);
            ver[w * 2u + 1u] = (uint8_t)((val >> 8) & 0xFFu);
        } else {
            ver[w] = (uint8_t)(val & 0xFFu);
        }
    }

    int rc = 0;
    if (action == 'r') {
        if (!save_atomic_file(file_path, ver, p->capacity_bytes)) rc = 1;
        else printf("Read [%u B] OK (org=x%u)\n", p->capacity_bytes, p->org_bits);
    } else {
        for (uint32_t i = 0; i < p->capacity_bytes; ++i) {
            if (img[i] != ver[i]) {
                fprintf(stderr, "Mismatch at offset %u\n", i);
                emit_evt("error", i, p->capacity_bytes, "MISMATCH");
                rc = 1;
                break;
            }
        }
        if (rc == 0) printf("Verified [%u B] OK (org=x%u)\n", p->capacity_bytes, p->org_bits);
    }
    if (rc == 0) emit_evt("done", p->capacity_bytes, p->capacity_bytes, "OK");
    free(img); free(ver);
    return rc;
}

// ════════════════════════════════════════════════════════════════════════
// 3. DATAFLASH (AT45DB041E / AT45DB161E — modo 256B o 264B)
// ════════════════════════════════════════════════════════════════════════
static const struct dataflash_profile *find_dataflash(const char *name) {
    for (unsigned i = 0; i < DATAFLASH_PROFILE_COUNT; ++i) {
        if (!strcasecmp(name, DATAFLASH_PROFILES[i].name)) return &DATAFLASH_PROFILES[i];
    }
    return NULL;
}

static int df_read_status(uint8_t *sr) {
    if (g_tr.kind == TR_SIM) {
        // Bit 7 = RDY/BUSY (1=ready), Bit 0 = PAGE_SIZE (1=binary 256B, 0=DataFlash 264B)
        *sr = (uint8_t)(0x9Cu | (g_tr.sim.df_binary_mode ? 0x01u : 0x00u));
        return 0;
    }
    uint8_t tx[2] = { 0xD7, 0xFF };
    uint8_t rx[2] = { 0, 0 };
    if (spi_transaction(tx, rx, 2) != 0) return -1;
    *sr = rx[1];
    return 0;
}

static int df_wait_ready(uint16_t cycle_ms) {
    if (g_tr.kind == TR_SIM) return 0;
    unsigned timeout = (unsigned)cycle_ms * 10u + 50u;
    for (unsigned e = 0; e <= timeout; e += 2u) {
        uint8_t sr = 0;
        if (df_read_status(&sr) != 0) return -1;
        if ((sr & 0x80u) != 0) return 0;
        delay_us(2000);
    }
    return -1;
}

static void df_encode_page_addr(uint32_t page, bool binary_mode, uint32_t bin_page_bytes, uint8_t out3[3]) {
    // Para AT45DB041E (256B/264B): binary shift=8, DataFlash shift=9.
    // Para AT45DB161E (512B/528B): binary shift=9, DataFlash shift=10.
    unsigned shift = (bin_page_bytes == 512u) ? (binary_mode ? 9u : 10u) : (binary_mode ? 8u : 9u);
    uint32_t raw = page << shift;
    out3[0] = (uint8_t)((raw >> 16) & 0xFFu);
    out3[1] = (uint8_t)((raw >> 8) & 0xFFu);
    out3[2] = (uint8_t)(raw & 0xFFu);
}

static int df_read_page(const struct dataflash_profile *p, bool binary_mode, uint32_t page, uint8_t *out, uint32_t page_bytes) {
    if (g_tr.kind == TR_SIM) {
        size_t off = (size_t)page * page_bytes;
        if (off + page_bytes > g_tr.sim.buf_len) return -1;
        memcpy(out, g_tr.sim.buf + off, page_bytes);
        return 0;
    }
    uint8_t tx[8 + 528];
    uint8_t rx[8 + 528];
    tx[0] = 0xD2; // Main Memory Page Read
    df_encode_page_addr(page, binary_mode, p->bin_page_bytes, tx + 1);
    memset(tx + 4, 0x00, 4); // 4 dummy bytes
    memset(tx + 8, 0xFF, page_bytes);
    if (spi_transaction(tx, rx, 8u + page_bytes) != 0) return -1;
    memcpy(out, rx + 8, page_bytes);
    return 0;
}

static int df_write_page(const struct dataflash_profile *p, bool binary_mode, uint32_t page, const uint8_t *data, uint32_t page_bytes) {
    if (g_tr.kind == TR_SIM) {
        if (g_tr.sim.write_protected) return -1;
        size_t off = (size_t)page * page_bytes;
        if (off + page_bytes > g_tr.sim.buf_len) return -1;
        memcpy(g_tr.sim.buf + off, data, page_bytes);
        return 0;
    }
    uint8_t tx[4 + 528];
    tx[0] = 0x82; // Main Memory Page Program through Buffer 1 with Built-In Erase
    df_encode_page_addr(page, binary_mode, p->bin_page_bytes, tx + 1);
    memcpy(tx + 4, data, page_bytes);
    if (spi_transaction(tx, NULL, 4u + page_bytes) != 0) return -1;
    return df_wait_ready(p->write_cycle_ms);
}

static int run_dataflash(const struct dataflash_profile *p, char action, const char *file_path) {
    uint8_t sr = 0;
    if (df_read_status(&sr) != 0) {
        fprintf(stderr, "Error: failed to read AT45DB status register\n");
        return 1;
    }
    bool binary_mode = (sr & 0x01u) != 0;
    uint32_t page_bytes = binary_mode ? p->bin_page_bytes : p->df_page_bytes;
    uint32_t active_capacity = binary_mode ? p->bin_capacity_bytes : p->df_capacity_bytes;

    printf("DataFlash %s active_mode=%s page=%u B pages=%u capacity=%u B (SR=0x%02X)\n",
           p->name, binary_mode ? "power_of_2" : "dataflash_std",
           page_bytes, p->page_count, active_capacity, sr);

    if (action == 'p') {
        emit_evt("done", active_capacity, active_capacity, "OK");
        return 0;
    }

    if (g_tr.kind == TR_SIM && !sim_load_backing(active_capacity)) return 1;
    uint8_t *img = (uint8_t *)malloc(active_capacity);
    uint8_t *ver = (uint8_t *)malloc(active_capacity);
    if (!img || !ver) { free(img); free(ver); return 1; }

    if (action == 'w' || action == 'V') {
        // Rechaza automáticamente imágenes del modo equivocado (256B vs 264B).
        if (!load_exact_file(file_path, img, active_capacity)) {
            fprintf(stderr, "Error: image size does not match active AT45DB mode (%u B/page -> %u B total)\n",
                    page_bytes, active_capacity);
            emit_evt("error", 0, active_capacity, "MODE_SIZE_MISMATCH");
            free(img); free(ver); return 1;
        }
    }

    if (action == 'w') {
        emit_evt("write", 0, active_capacity, "START");
        for (uint32_t pg = 0; pg < p->page_count; ++pg) {
            if (df_write_page(p, binary_mode, pg, img + (size_t)pg * page_bytes, page_bytes) != 0) {
                fprintf(stderr, "Error: AT45DB write failed at page %u\n", pg);
                emit_evt("error", (uint64_t)pg * page_bytes, active_capacity, "WRITE_ERROR");
                free(img); free(ver); return 1;
            }
        }
        if (g_tr.kind == TR_SIM && !sim_flush_backing()) { free(img); free(ver); return 1; }
    }

    emit_evt(action == 'r' ? "read" : "verify", 0, active_capacity, "START");
    for (uint32_t pg = 0; pg < p->page_count; ++pg) {
        if (df_read_page(p, binary_mode, pg, ver + (size_t)pg * page_bytes, page_bytes) != 0) {
            fprintf(stderr, "Error: AT45DB read failed at page %u\n", pg);
            emit_evt("error", (uint64_t)pg * page_bytes, active_capacity, "READ_ERROR");
            free(img); free(ver); return 1;
        }
    }

    int rc = 0;
    if (action == 'r') {
        if (!save_atomic_file(file_path, ver, active_capacity)) rc = 1;
        else printf("Read [%u B] OK (page=%u B)\n", active_capacity, page_bytes);
    } else {
        for (uint32_t i = 0; i < active_capacity; ++i) {
            if (img[i] != ver[i]) {
                fprintf(stderr, "Mismatch at offset %u\n", i);
                emit_evt("error", i, active_capacity, "MISMATCH");
                rc = 1;
                break;
            }
        }
        if (rc == 0) printf("Verified [%u B] OK (page=%u B)\n", active_capacity, page_bytes);
    }
    if (rc == 0) emit_evt("done", active_capacity, active_capacity, "OK");
    free(img); free(ver);
    return rc;
}

// ════════════════════════════════════════════════════════════════════════
// 4. SPI NAND (W25N01GV / W25N-GV — separación datos vs OOB, ECC, bad blocks)
// ════════════════════════════════════════════════════════════════════════
static const struct spi_nand_profile *find_spi_nand(const char *name) {
    for (unsigned i = 0; i < SPI_NAND_PROFILE_COUNT; ++i) {
        if (!strcasecmp(name, SPI_NAND_PROFILES[i].name)) return &SPI_NAND_PROFILES[i];
    }
    return NULL;
}

static int nand_get_feature(uint8_t reg, uint8_t *val) {
    if (g_tr.kind == TR_SIM) {
        if (reg == 0xB0) *val = 0x18u; // ECC-E=1, BUF=1
        else *val = 0x00u;
        return 0;
    }
    uint8_t tx[3] = { 0x0F, reg, 0xFF };
    uint8_t rx[3] = { 0, 0, 0 };
    if (spi_transaction(tx, rx, 3) != 0) return -1;
    *val = rx[2];
    return 0;
}

static int nand_read_jedec(uint8_t id[3]) {
    if (g_tr.kind == TR_SIM) {
        id[0] = 0xEF; id[1] = 0xAA; id[2] = 0x21; // Winbond W25N01GV
        return 0;
    }
    uint8_t tx[5] = { 0x9F, 0x00, 0xFF, 0xFF, 0xFF };
    uint8_t rx[5] = { 0 };
    if (spi_transaction(tx, rx, 5) != 0) return -1;
    id[0] = rx[2]; id[1] = rx[3]; id[2] = rx[4];
    return 0;
}

// Lee una página completa (datos + OOB) y devuelve estado ECC: 0=clean, 1=corrected, 2=uncorrectable, -1=io error
static int nand_read_page_full(const struct spi_nand_profile *p, uint32_t page_addr, uint8_t *out_full) {
    uint32_t raw_page = p->page_bytes + p->oob_bytes;
    if (g_tr.kind == TR_SIM) {
        size_t off = (size_t)page_addr * raw_page;
        if (off + raw_page > g_tr.sim.buf_len) return -1;
        memcpy(out_full, g_tr.sim.buf + off, raw_page);
        uint32_t blk = page_addr / p->pages_per_block;
        if (blk == g_tr.sim.nand_bad_block && (page_addr % p->pages_per_block) == 0) {
            out_full[p->page_bytes] = 0x00u; // Marca de bloque defectuoso de fábrica
        }
        if (page_addr == g_tr.sim.nand_uncorr_page) return 2;
        if (page_addr == g_tr.sim.nand_corr_page) return 1;
        return 0;
    }
    // 1. Page Data Read (0x13) + 1 dummy + 16-bit page address
    uint8_t load[4] = { 0x13, 0x00, (uint8_t)((page_addr >> 8) & 0xFFu), (uint8_t)(page_addr & 0xFFu) };
    if (spi_transaction(load, NULL, 4) != 0) return -1;
    // 2. Wait OIP == 0 en SR-3 (0xC0) y leer ECC bits [5:4]
    uint8_t sr3 = 0xFF;
    for (int tries = 0; tries < 100; ++tries) {
        if (nand_get_feature(0xC0, &sr3) != 0) return -1;
        if ((sr3 & 0x01u) == 0) break;
        delay_us(500);
    }
    if ((sr3 & 0x01u) != 0) return -1;
    int ecc = (int)((sr3 >> 4) & 0x03u); // 0=ok, 1=corrected, 2=uncorrectable, 3=corrected>threshold
    // 3. Read Data from Buffer (0x03) + 16-bit col(0) + 1 dummy
    uint8_t *tx = (uint8_t *)malloc(4u + raw_page);
    uint8_t *rx = (uint8_t *)malloc(4u + raw_page);
    if (!tx || !rx) { free(tx); free(rx); return -1; }
    tx[0] = 0x03; tx[1] = 0x00; tx[2] = 0x00; tx[3] = 0x00;
    memset(tx + 4, 0xFF, raw_page);
    int rc = spi_transaction(tx, rx, 4u + raw_page);
    if (rc == 0) memcpy(out_full, rx + 4, raw_page);
    free(tx); free(rx);
    if (rc != 0) return -1;
    return (ecc == 2) ? 2 : (ecc != 0 ? 1 : 0);
}

static int run_spi_nand(const struct spi_nand_profile *p, char action, const char *file_path,
                        bool raw_oob, uint32_t max_blocks_override, bool allow_nand_write,
                        const char *bb_policy) {
    uint8_t jedec[3] = {0};
    uint8_t sr2 = 0;
    if (nand_read_jedec(jedec) != 0 || nand_get_feature(0xB0, &sr2) != 0) {
        fprintf(stderr, "Error: failed probing SPI NAND\n");
        return 1;
    }
    uint32_t blocks = (max_blocks_override > 0 && max_blocks_override <= p->block_count)
                          ? max_blocks_override : p->block_count;
    uint32_t raw_page = p->page_bytes + p->oob_bytes;
    uint64_t total_data = (uint64_t)blocks * p->pages_per_block * p->page_bytes;
    uint64_t total_raw  = (uint64_t)blocks * p->pages_per_block * raw_page;
    bool ecc_on = (sr2 & 0x10u) != 0;

    printf("SPI NAND %s JEDEC=%02X:%02X:%02X page=%u+%u OOB pages/block=%u blocks=%u ecc=%s\n",
           p->name, jedec[0], jedec[1], jedec[2], p->page_bytes, p->oob_bytes,
           p->pages_per_block, blocks, ecc_on ? "ON-DIE" : "OFF");

    if (action == 'w' || action == 'e') {
        if (!allow_nand_write || !bb_policy || strcmp(bb_policy, "skip") != 0) {
            fprintf(stderr, "Error: SPI NAND write/erase blocked without proven bad-block strategy (--allow-nand-write --bad-block-policy skip)\n");
            emit_evt("error", 0, total_data, "NAND_WRITE_BLOCKED");
            return 1;
        }
        fprintf(stderr, "Error: SPI NAND hardware write remains disabled until per-model hardware verification completes\n");
        emit_evt("error", 0, total_data, "NAND_WRITE_GATED");
        return 1;
    }

    if (g_tr.kind == TR_SIM && !sim_load_backing((size_t)total_raw)) return 1;
    if (action == 'p') {
        emit_evt("done", total_data, total_data, "OK");
        return 0;
    }

    FILE *out_fp = NULL;
    FILE *in_fp = NULL;
    if (action == 'r') {
        out_fp = fopen(file_path, "wb");
        if (!out_fp) { perror(file_path); return 1; }
    } else if (action == 'V') {
        in_fp = fopen(file_path, "rb");
        if (!in_fp) { perror(file_path); return 1; }
    }

    uint8_t *page_buf = (uint8_t *)malloc(raw_page);
    uint8_t *cmp_buf = (uint8_t *)malloc(raw_page);
    if (!page_buf || !cmp_buf) {
        if (out_fp) fclose(out_fp);
        if (in_fp) fclose(in_fp);
        free(page_buf); free(cmp_buf);
        return 1;
    }

    uint32_t bad_blocks = 0;
    uint32_t ecc_corrected = 0;
    uint32_t ecc_uncorrectable = 0;
    uint32_t write_len = raw_oob ? raw_page : p->page_bytes;
    uint64_t expected_total = raw_oob ? total_raw : total_data;
    int rc = 0;

    emit_evt(action == 'r' ? "read" : "verify", 0, expected_total, "START");
    for (uint32_t blk = 0; blk < blocks && rc == 0; ++blk) {
        bool blk_bad = false;
        for (uint32_t pg = 0; pg < p->pages_per_block; ++pg) {
            uint32_t abs_page = blk * p->pages_per_block + pg;
            int ecc = nand_read_page_full(p, abs_page, page_buf);
            if (ecc < 0) {
                fprintf(stderr, "Error: NAND read failed at block %u page %u\n", blk, pg);
                rc = 1;
                break;
            }
            if (pg == 0 && page_buf[p->page_bytes] != 0xFFu) {
                blk_bad = true;
                bad_blocks++;
                printf("NAND factory bad block detected: block=%u spare0=0x%02X (preserved)\n",
                       blk, page_buf[p->page_bytes]);
            }
            if (ecc == 1) ecc_corrected++;
            if (ecc == 2) {
                ecc_uncorrectable++;
                fprintf(stderr, "Error: NAND uncorrectable ECC error at block %u page %u\n", blk, pg);
            }
            if (action == 'r') {
                if (fwrite(page_buf, 1, write_len, out_fp) != write_len) {
                    perror(file_path);
                    rc = 1;
                    break;
                }
            } else if (action == 'V') {
                if (fread(cmp_buf, 1, write_len, in_fp) != write_len) {
                    fprintf(stderr, "Error: reference file truncated at block %u page %u\n", blk, pg);
                    rc = 1;
                    break;
                }
                if (memcmp(cmp_buf, page_buf, write_len) != 0) {
                    fprintf(stderr, "Mismatch at block %u page %u\n", blk, pg);
                    rc = 1;
                    break;
                }
            }
        }
        (void)blk_bad;
    }

    if (out_fp) fclose(out_fp);
    if (in_fp) fclose(in_fp);
    free(page_buf);
    free(cmp_buf);

    printf("NAND summary: mode=%s blocks=%u bad_blocks=%u ecc_corrected=%u ecc_uncorrectable=%u\n",
           raw_oob ? "raw+oob" : "data_only", blocks, bad_blocks, ecc_corrected, ecc_uncorrectable);

    if (ecc_uncorrectable > 0 && rc == 0) {
        emit_evt("error", expected_total, expected_total, "NAND_ECC_UNCORRECTABLE");
        return 3; // Código explícito de error ECC irrecuperable
    }
    if (rc == 0) emit_evt("done", expected_total, expected_total, "OK");
    return rc;
}

// ── CLI Principal ────────────────────────────────────────────────────────
static void usage(const char *prog) {
    printf("memtool v2.0.0 — SPI EEPROM (25LC/95xxx), Microwire (93Cxx), DataFlash (AT45DB), SPI NAND (W25N-GV)\n"
           "Usage: %s --family <spi_eeprom|microwire|dataflash|spi_nand> --chip <model>\n"
           "          [--transport <ch341a|ch347|ch347t|ch347f|ftdi|sim:PATH>] [--channel A|B]\n"
           "          [-p | -r FILE | -w FILE | -V FILE | -e] [--raw-oob] [--blocks N]\n"
           "          [--allow-nand-write --bad-block-policy skip] [--events] [--list]\n", prog);
}

static void list_chips(void) {
    printf("spi_eeprom:");
    for (unsigned i = 0; i < SPI_EEPROM_PROFILE_COUNT; ++i) printf(" %s", SPI_EEPROM_PROFILES[i].name);
    printf("\nmicrowire:");
    for (unsigned i = 0; i < MICROWIRE_PROFILE_COUNT; ++i) printf(" %s", MICROWIRE_PROFILES[i].name);
    printf("\ndataflash:");
    for (unsigned i = 0; i < DATAFLASH_PROFILE_COUNT; ++i) printf(" %s", DATAFLASH_PROFILES[i].name);
    printf("\nspi_nand:");
    for (unsigned i = 0; i < SPI_NAND_PROFILE_COUNT; ++i) printf(" %s", SPI_NAND_PROFILES[i].name);
    printf("\n");
}

int main(int argc, char **argv) {
    const char *family = NULL;
    const char *chip = NULL;
    const char *transport = "ch341a";
    const char *file_path = NULL;
    const char *bb_policy = NULL;
    char action = 0;
    char channel = 0;
    bool raw_oob = false;
    bool allow_nand_write = false;
    uint32_t max_blocks = 0;

    for (int i = 1; i < argc; ++i) {
        if (!strcmp(argv[i], "-h") || !strcmp(argv[i], "--help")) { usage(argv[0]); return 0; }
        if (!strcmp(argv[i], "--list")) { list_chips(); return 0; }
        if (!strcmp(argv[i], "--family") && i + 1 < argc) family = argv[++i];
        else if ((!strcmp(argv[i], "--chip") || !strcmp(argv[i], "-s")) && i + 1 < argc) chip = argv[++i];
        else if (!strcmp(argv[i], "--transport") && i + 1 < argc) transport = argv[++i];
        else if (!strcmp(argv[i], "--channel") && i + 1 < argc) channel = (char)toupper((unsigned char)argv[++i][0]);
        else if (!strcmp(argv[i], "-p") || !strcmp(argv[i], "--probe")) action = 'p';
        else if (!strcmp(argv[i], "-e")) action = 'e';
        else if ((!strcmp(argv[i], "-r") || !strcmp(argv[i], "-w") || !strcmp(argv[i], "-V")) && i + 1 < argc) {
            action = argv[i][1];
            file_path = argv[++i];
        } else if (!strcmp(argv[i], "--raw-oob")) raw_oob = true;
        else if (!strcmp(argv[i], "--allow-nand-write")) allow_nand_write = true;
        else if (!strcmp(argv[i], "--bad-block-policy") && i + 1 < argc) bb_policy = argv[++i];
        else if (!strcmp(argv[i], "--blocks") && i + 1 < argc) max_blocks = (uint32_t)strtoul(argv[++i], NULL, 0);
        else if (!strcmp(argv[i], "--events")) g_events = true;
        else { usage(argv[0]); return 2; }
    }

    if (!family || !chip || !action || ((action == 'r' || action == 'w' || action == 'V') && !file_path)) {
        usage(argv[0]);
        return 2;
    }

    if (transport_open(transport, channel, 0, family) != 0) {
        emit_evt("error", 0, 0, "OPEN_ERROR");
        return 1;
    }

    int rc = 2;
    if (!strcasecmp(family, "spi_eeprom")) {
        const struct spi_eeprom_profile *p = find_spi_eeprom(chip);
        if (!p) { fprintf(stderr, "Unknown SPI EEPROM chip: %s\n", chip); rc = 2; }
        else rc = run_spi_eeprom(p, action, file_path);
    } else if (!strcasecmp(family, "microwire")) {
        const struct microwire_profile *p = find_microwire(chip);
        if (!p) { fprintf(stderr, "Unknown Microwire chip: %s\n", chip); rc = 2; }
        else rc = run_microwire(p, action, file_path);
    } else if (!strcasecmp(family, "dataflash")) {
        const struct dataflash_profile *p = find_dataflash(chip);
        if (!p) { fprintf(stderr, "Unknown DataFlash chip: %s\n", chip); rc = 2; }
        else rc = run_dataflash(p, action, file_path);
    } else if (!strcasecmp(family, "spi_nand")) {
        const struct spi_nand_profile *p = find_spi_nand(chip);
        if (!p) { fprintf(stderr, "Unknown SPI NAND chip: %s\n", chip); rc = 2; }
        else rc = run_spi_nand(p, action, file_path, raw_oob, max_blocks, allow_nand_write, bb_policy);
    } else {
        fprintf(stderr, "Unknown family: %s\n", family);
        rc = 2;
    }

    transport_close();
    return rc;
}
