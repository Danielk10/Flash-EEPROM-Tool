// SPDX-License-Identifier: Apache-2.0
// espflasher: CLI segura para placas Espressif basada en espressif/esp-serial-flasher v2.2.0.
// Valida alineación, solapamientos y límites del mapa de segmentos antes de grabar.
// Nunca modifica eFuses ni configuración de seguridad.

#include "esp_loader.h"
#include "esp_loader_io.h"

#include <errno.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>

extern const esp_loader_port_ops_t android_uart_ops;

typedef struct {
    esp_loader_port_t port;
    const char *device;
    uint32_t baudrate;
    int fd;
    int64_t time_end_ms;
    bool allow_modem_lines;
    esp_loader_log_level_t log_level;
} android_uart_port_t;

#define MAX_SEGMENTS 16
#define SECTOR_ALIGN 4096u

struct segment_spec {
    uint64_t offset;
    uint64_t size;
    char path[512];
};

static bool g_events = false;

static void emit_evt(const char *phase, uint64_t done, uint64_t total, const char *code) {
    if (!g_events) return;
    printf("@@EVT phase=%s done=%llu total=%llu code=%s\n",
           phase, (unsigned long long)done, (unsigned long long)total, code);
    fflush(stdout);
}

static const char *chip_name(target_chip_t t) {
    static const char *const names[ESP_MAX_CHIP] = {
        "ESP8266", "ESP32", "ESP32-S2", "ESP32-C3", "ESP32-S3", "ESP32-C2",
        "ESP32-C5", "ESP32-H2", "ESP32-C6", "ESP32-P4", "ESP32-C61",
        "ESP32-S31", "ESP32-H21", "ESP32-H4"
    };
    return (t < ESP_MAX_CHIP) ? names[t] : "UNKNOWN";
}

static int cmp_segments(const void *a, const void *b) {
    const struct segment_spec *sa = (const struct segment_spec *)a;
    const struct segment_spec *sb = (const struct segment_spec *)b;
    if (sa->offset < sb->offset) return -1;
    if (sa->offset > sb->offset) return 1;
    return 0;
}

static bool parse_segment(const char *arg, struct segment_spec *out) {
    const char *colon = strchr(arg, ':');
    if (!colon || colon == arg || *(colon + 1) == '\0') {
        fprintf(stderr, "Invalid segment format (expected OFFSET:FILE): %s\n", arg);
        return false;
    }
    char num[64];
    size_t nlen = (size_t)(colon - arg);
    if (nlen >= sizeof(num)) return false;
    memcpy(num, arg, nlen);
    num[nlen] = '\0';
    char *end = NULL;
    unsigned long long off = strtoull(num, &end, 0);
    if (!end || *end != '\0') {
        fprintf(stderr, "Invalid segment offset: %s\n", num);
        return false;
    }
    struct stat st;
    if (stat(colon + 1, &st) != 0 || !S_ISREG(st.st_mode) || st.st_size <= 0) {
        fprintf(stderr, "Segment file missing or empty: %s\n", colon + 1);
        return false;
    }
    out->offset = (uint64_t)off;
    out->size = (uint64_t)st.st_size;
    snprintf(out->path, sizeof(out->path), "%s", colon + 1);
    return true;
}

static bool validate_segment_map(struct segment_spec *segs, int count, uint64_t flash_size) {
    if (count <= 0) {
        fprintf(stderr, "No segments specified\n");
        return false;
    }
    qsort(segs, (size_t)count, sizeof(segs[0]), cmp_segments);
    for (int i = 0; i < count; ++i) {
        if ((segs[i].offset % SECTOR_ALIGN) != 0u) {
            fprintf(stderr, "Segment %s offset 0x%llx is not 4 KiB aligned\n",
                    segs[i].path, (unsigned long long)segs[i].offset);
            return false;
        }
        uint64_t seg_end = segs[i].offset + segs[i].size;
        if (seg_end < segs[i].offset) {
            fprintf(stderr, "Segment range overflow\n");
            return false;
        }
        if (flash_size > 0 && seg_end > flash_size) {
            fprintf(stderr, "Segment %s (end 0x%llx) exceeds flash capacity (0x%llx)\n",
                    segs[i].path, (unsigned long long)seg_end, (unsigned long long)flash_size);
            return false;
        }
        if (i > 0) {
            uint64_t prev_end = segs[i - 1].offset + segs[i - 1].size;
            if (segs[i].offset < prev_end) {
                fprintf(stderr, "Segment overlap: 0x%llx..0x%llx overlaps 0x%llx..0x%llx\n",
                        (unsigned long long)segs[i - 1].offset, (unsigned long long)prev_end,
                        (unsigned long long)segs[i].offset, (unsigned long long)seg_end);
                return false;
            }
        }
        printf("SEGMENT 0x%08llx..0x%08llx (%llu B) <- %s\n",
               (unsigned long long)segs[i].offset, (unsigned long long)seg_end,
               (unsigned long long)segs[i].size, segs[i].path);
    }
    return true;
}

static void usage(const char *prog) {
    printf("espflasher v2.2.0 (espressif/esp-serial-flasher)\n"
           "Usage:\n"
           "  %s --port <dev> [--baud 115200] --identify\n"
           "  %s --validate-map [--flash-size BYTES] <offset:file> [...]\n"
           "  %s --port <dev> [--baud 115200] --write <offset:file> [...] [--no-verify] [--events]\n"
           "  %s --port <dev> [--baud 115200] --read <offset> <size> <file> [--events]\n",
           prog, prog, prog, prog);
}

int main(int argc, char **argv) {
    const char *port_path = NULL;
    uint32_t baud = 115200;
    bool mode_identify = false;
    bool mode_validate = false;
    bool mode_write = false;
    bool mode_read = false;
    bool no_verify = false;
    bool no_reset = false;
    uint64_t flash_size_limit = 0;
    uint32_t read_offset = 0;
    uint32_t read_size = 0;
    const char *read_out = NULL;
    struct segment_spec segments[MAX_SEGMENTS];
    int seg_count = 0;

    for (int i = 1; i < argc; ++i) {
        if (!strcmp(argv[i], "-h") || !strcmp(argv[i], "--help")) { usage(argv[0]); return 0; }
        if (!strcmp(argv[i], "-V") || !strcmp(argv[i], "--version")) {
            printf("espflasher 2.2.0 (esp-serial-flasher)\n");
            return 0;
        }
        if (!strcmp(argv[i], "--port") && i + 1 < argc) port_path = argv[++i];
        else if (!strcmp(argv[i], "--baud") && i + 1 < argc) baud = (uint32_t)strtoul(argv[++i], NULL, 0);
        else if (!strcmp(argv[i], "--flash-size") && i + 1 < argc) flash_size_limit = strtoull(argv[++i], NULL, 0);
        else if (!strcmp(argv[i], "--identify")) mode_identify = true;
        else if (!strcmp(argv[i], "--validate-map")) mode_validate = true;
        else if (!strcmp(argv[i], "--write")) mode_write = true;
        else if (!strcmp(argv[i], "--no-verify")) no_verify = true;
        else if (!strcmp(argv[i], "--no-reset")) no_reset = true;
        else if (!strcmp(argv[i], "--events")) g_events = true;
        else if (!strcmp(argv[i], "--read") && i + 3 < argc) {
            mode_read = true;
            read_offset = (uint32_t)strtoul(argv[++i], NULL, 0);
            read_size = (uint32_t)strtoul(argv[++i], NULL, 0);
            read_out = argv[++i];
        } else if (strchr(argv[i], ':') != NULL) {
            if (seg_count >= MAX_SEGMENTS) {
                fprintf(stderr, "Too many segments (max %d)\n", MAX_SEGMENTS);
                return 2;
            }
            if (!parse_segment(argv[i], &segments[seg_count++])) return 2;
        } else {
            usage(argv[0]);
            return 2;
        }
    }

    if (mode_validate) {
        if (!validate_segment_map(segments, seg_count, flash_size_limit)) return 1;
        printf("MAP_VALID segments=%d\n", seg_count);
        return 0;
    }

    if (!port_path || (!mode_identify && !mode_write && !mode_read)) {
        usage(argv[0]);
        return 2;
    }

    if (mode_write && !validate_segment_map(segments, seg_count, flash_size_limit)) {
        return 1;
    }

    android_uart_port_t port = {
        .port = { .ops = &android_uart_ops },
        .device = port_path,
        .baudrate = baud,
        .fd = -1,
        .time_end_ms = 0,
        .allow_modem_lines = !no_reset,
        .log_level = ESP_LOADER_LOG_LEVEL_INFO,
    };

    esp_loader_t loader;
    memset(&loader, 0, sizeof(loader));
    if (esp_loader_init_serial(&loader, &port.port) != ESP_LOADER_SUCCESS) {
        fprintf(stderr, "Error: failed to initialize serial port %s\n", port_path);
        return 1;
    }

    esp_loader_connect_args_t cargs = ESP_LOADER_CONNECT_DEFAULT();
    esp_loader_error_t err = esp_loader_connect(&loader, &cargs);
    if (err != ESP_LOADER_SUCCESS) {
        fprintf(stderr, "Error: failed to connect to Espressif target (err=%d)\n", (int)err);
        esp_loader_deinit(&loader);
        return 1;
    }

    target_chip_t chip = esp_loader_get_target(&loader);
    uint32_t detected_flash = 0;
    (void)esp_loader_flash_detect_size(&loader, &detected_flash);
    printf("CHIP=%s\nFLASH_SIZE=%u\n", chip_name(chip), (unsigned)detected_flash);

    uint8_t mac[6] = {0};
    if (esp_loader_read_mac(&loader, mac) == ESP_LOADER_SUCCESS) {
        printf("MAC=%02X:%02X:%02X:%02X:%02X:%02X\n",
               mac[0], mac[1], mac[2], mac[3], mac[4], mac[5]);
    }

    esp_loader_security_state_t sec;
    if (esp_loader_get_security_state(&loader, &sec) == ESP_LOADER_SUCCESS) {
        printf("SECURE_BOOT=%s\nFLASH_ENCRYPTION=%s\nSECURE_DOWNLOAD=%s\n",
               (sec.secure_boot_v1 || sec.secure_boot_v2) ? "ENABLED" : "DISABLED",
               sec.flash_encryption ? "ENABLED" : "DISABLED",
               sec.secure_download_mode ? "ENABLED" : "DISABLED");
    }

    int rc = 0;
    if (mode_write) {
        uint64_t limit = detected_flash > 0 ? detected_flash : flash_size_limit;
        if (!validate_segment_map(segments, seg_count, limit)) {
            rc = 1;
        } else {
            uint64_t total_all = 0;
            for (int i = 0; i < seg_count; ++i) total_all += segments[i].size;
            uint64_t done_all = 0;
            emit_evt("write", 0, total_all, "START");

            uint8_t block[1024];
            for (int i = 0; i < seg_count && rc == 0; ++i) {
                FILE *fp = fopen(segments[i].path, "rb");
                if (!fp) { perror(segments[i].path); rc = 1; break; }
                esp_loader_flash_cfg_t cfg;
                memset(&cfg, 0, sizeof(cfg));
                cfg.offset = (uint32_t)segments[i].offset;
                cfg.image_size = (uint32_t)segments[i].size;
                cfg.block_size = sizeof(block);
                cfg.skip_verify = no_verify;
                cfg.encrypt = false;

                err = esp_loader_flash_start(&loader, &cfg);
                if (err != ESP_LOADER_SUCCESS) {
                    fprintf(stderr, "Error: flash_start failed for %s (err=%d)\n", segments[i].path, (int)err);
                    fclose(fp);
                    rc = 1;
                    break;
                }
                size_t n;
                while ((n = fread(block, 1, sizeof(block), fp)) > 0) {
                    err = esp_loader_flash_write(&loader, &cfg, block, (uint32_t)n);
                    if (err != ESP_LOADER_SUCCESS) {
                        fprintf(stderr, "Error: flash_write failed (err=%d)\n", (int)err);
                        rc = 1;
                        break;
                    }
                    done_all += n;
                    if ((done_all % 16384u) == 0u || done_all == total_all) {
                        emit_evt("write", done_all, total_all, "PROGRESS");
                    }
                }
                fclose(fp);
                if (rc == 0) {
                    err = esp_loader_flash_finish(&loader, &cfg);
                    if (err != ESP_LOADER_SUCCESS) {
                        fprintf(stderr, "Error: flash_finish/MD5 verify failed (err=%d)\n", (int)err);
                        rc = 1;
                    }
                }
            }
            if (rc == 0) {
                printf("FLASH_OK verified=%s bytes=%llu\n", no_verify ? "no" : "md5", (unsigned long long)total_all);
                emit_evt("done", total_all, total_all, "OK");
            }
        }
    } else if (mode_read) {
        if (read_size == 0 || !read_out) {
            rc = 2;
        } else {
            uint8_t *buf = (uint8_t *)malloc(read_size);
            if (!buf) {
                rc = 1;
            } else {
                emit_evt("read", 0, read_size, "START");
                err = esp_loader_flash_read(&loader, buf, read_offset, read_size);
                if (err != ESP_LOADER_SUCCESS) {
                    fprintf(stderr, "Error: flash_read failed (err=%d)\n", (int)err);
                    rc = 1;
                } else {
                    FILE *fp = fopen(read_out, "wb");
                    if (!fp || fwrite(buf, 1, read_size, fp) != read_size || fclose(fp) != 0) {
                        perror(read_out);
                        rc = 1;
                    } else {
                        printf("READ_OK bytes=%u\n", (unsigned)read_size);
                        emit_evt("done", read_size, read_size, "OK");
                    }
                }
                free(buf);
            }
        }
    } else {
        emit_evt("done", 1, 1, "OK");
    }

    esp_loader_deinit(&loader);
    return rc;
}
