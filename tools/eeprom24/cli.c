// SPDX-License-Identifier: GPL-3.0-or-later
// Interfaz común para los controladores I2C 24Cxx / 24LC1025.
#include "adapter.h"
#include "generated_profiles.h"
#include "messages.h"
#include <ctype.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <unistd.h>

static uint8_t image[131072];
static const struct messages *msg;
static bool emit_events = false;

static void evt(const char *phase, unsigned done, unsigned total, const char *code) {
    if (!emit_events) return;
    printf("@@EVT phase=%s done=%u total=%u code=%s\n", phase, done, total, code);
    fflush(stdout);
}

static const struct eeprom24_profile *find_profile(const char *name) {
    if (!name) return NULL;
    for (unsigned i = 0; i < EEPROM24_PROFILE_COUNT; ++i) {
        if (!strcasecmp(name, EEPROM24_PROFILES[i].name)) {
            return &EEPROM24_PROFILES[i];
        }
    }
    return NULL;
}

static void usage(const char *name) {
    printf("%s (%s)\n%s -s %s [-r %s | -w %s | -V %s | -e] [--addr 0x50] [--channel A|B] [--mode T|F] [--events]\n",
           programmer, msg->title, name, msg->model, msg->file, msg->file, msg->file);
    for (unsigned i = 0; i < EEPROM24_PROFILE_COUNT; ++i)
        printf("%s ", EEPROM24_PROFILES[i].name);
    printf("\n%s\n", msg->options);
}

static bool load_image(const char *path, unsigned size) {
    FILE *fp = fopen(path, "rb");
    if (!fp) {
        perror(path);
        return false;
    }
    bool ok = fread(image, 1, size, fp) == size && fgetc(fp) == EOF && !ferror(fp);
    if (fclose(fp) || !ok) {
        fprintf(stderr, "%s %u\n", msg->size, size);
        return false;
    }
    return true;
}

static bool save_image(const char *path, unsigned size) {
    // Crear el archivo solo tras una lectura completa y conservar respaldos previos.
    FILE *fp = fopen(path, "wbx");
    if (!fp) {
        perror(path);
        return false;
    }
    bool ok = fwrite(image, 1, size, fp) == size;
    if (fclose(fp) || !ok) {
        perror(path);
        remove(path);
        return false;
    }
    return true;
}

static uint8_t compute_addr7(const struct eeprom24_profile *prof, uint8_t base_addr7, unsigned offset) {
    if (prof->bank_bit_in_addr7 < 0 || prof->bank_bytes >= prof->capacity_bytes) {
        return base_addr7;
    }
    unsigned bank = offset / prof->bank_bytes;
    return (uint8_t)(base_addr7 | (bank << prof->bank_bit_in_addr7));
}

static unsigned next_chunk_len(const struct eeprom24_profile *prof, unsigned offset, bool write) {
    unsigned remaining_total = prof->capacity_bytes - offset;
    unsigned bank_rem = prof->bank_bytes - (offset % prof->bank_bytes);
    unsigned limit = remaining_total < bank_rem ? remaining_total : bank_rem;
    if (write) {
        unsigned page_rem = prof->page_bytes - (offset % prof->page_bytes);
        if (page_rem < limit) limit = page_rem;
    }
    if (limit > MAX_BLOCK) limit = MAX_BLOCK;
    return limit;
}

static bool run(char action, const struct eeprom24_profile *prof, uint8_t base_addr7) {
    unsigned size = prof->capacity_bytes;
    if (action == 'w' || action == 'e') {
        evt(action == 'e' ? "erase" : "write", 0, size, "START");
        for (unsigned pos = 0; pos < size; ) {
            unsigned chunk = next_chunk_len(prof, pos, true);
            uint8_t addr7 = compute_addr7(prof, base_addr7, pos);
            struct eeprom24_xfer xfer = {
                .addr7 = addr7,
                .internal_addr = pos % prof->bank_bytes,
                .addr_bytes = prof->address_bytes,
                .length = chunk,
                .write_cycle_ms = prof->write_cycle_ms,
                .data = image + pos,
                .write = true,
            };
            if (transfer_ex(&xfer)) {
                fprintf(stderr, "%s %u\n", msg->write_error, pos);
                evt("error", pos, size, "WRITE_ERROR");
                return false;
            }
            unsigned timeout_ms = prof->write_cycle_ms > 0 ? prof->write_cycle_ms * 4u : 20u;
            if (adapter_wait_ready(addr7, timeout_ms)) {
                fprintf(stderr, "%s %u\n", msg->ack_timeout, pos);
                evt("error", pos, size, "ACK_TIMEOUT");
                return false;
            }
            pos += chunk;
            if ((pos % 256u) == 0u || pos == size) {
                evt(action == 'e' ? "erase" : "write", pos, size, "PROGRESS");
            }
        }
    }

    // Releer también después de escribir o borrar, incluidos los cambios de banco.
    evt(action == 'r' ? "read" : "verify", 0, size, "START");
    uint8_t buf[MAX_BLOCK];
    for (unsigned pos = 0; pos < size; ) {
        unsigned chunk = next_chunk_len(prof, pos, false);
        uint8_t addr7 = compute_addr7(prof, base_addr7, pos);
        struct eeprom24_xfer xfer = {
            .addr7 = addr7,
            .internal_addr = pos % prof->bank_bytes,
            .addr_bytes = prof->address_bytes,
            .length = chunk,
            .write_cycle_ms = prof->write_cycle_ms,
            .data = buf,
            .write = false,
        };
        if (transfer_ex(&xfer)) {
            fprintf(stderr, "%s %u\n", msg->read_error, pos);
            evt("error", pos, size, "READ_ERROR");
            return false;
        }
        if (action == 'r') {
            memcpy(image + pos, buf, chunk);
        } else {
            for (unsigned i = 0; i < chunk; ++i) {
                if (image[pos + i] != buf[i]) {
                    fprintf(stderr, "%s %u\n", msg->mismatch, pos + i);
                    evt("error", pos + i, size, "MISMATCH");
                    return false;
                }
            }
        }
        pos += chunk;
        if ((pos % 256u) == 0u || pos == size) {
            evt(action == 'r' ? "read" : "verify", pos, size, "PROGRESS");
        }
    }
    evt("done", size, size, "OK");
    return true;
}

int main(int argc, char **argv) {
    msg = cli_messages();
    if (argc == 2 && (!strcmp(argv[1], "-h") || !strcmp(argv[1], "--help"))) {
        usage(argv[0]);
        return 0;
    }

    const char *profile_name = NULL;
    char action = 0;
    const char *file_path = NULL;
    int custom_addr = -1;
    struct eeprom24_adapter_opts opts = {0};

    for (int i = 1; i < argc; ++i) {
        if (!strcmp(argv[i], "-s") && i + 1 < argc) {
            profile_name = argv[++i];
        } else if ((!strcmp(argv[i], "-r") || !strcmp(argv[i], "-w") || !strcmp(argv[i], "-V")) && i + 1 < argc) {
            if (action) { usage(argv[0]); return 2; }
            action = argv[i][1];
            file_path = argv[++i];
        } else if (!strcmp(argv[i], "-e")) {
            if (action) { usage(argv[0]); return 2; }
            action = 'e';
        } else if (!strcmp(argv[i], "--addr") && i + 1 < argc) {
            char *end = NULL;
            long v = strtol(argv[++i], &end, 0);
            if (!end || *end != '\0' || v < 0x50 || v > 0x57) {
                fprintf(stderr, "%s\n", msg->bad_addr);
                return 2;
            }
            custom_addr = (int)v;
        } else if (!strcmp(argv[i], "--channel") && i + 1 < argc) {
            const char *ch = argv[++i];
            if (strlen(ch) != 1) {
                fprintf(stderr, "%s\n", msg->bad_channel);
                return 2;
            }
            char c = (char)toupper((unsigned char)ch[0]);
            if (c != 'A' && c != 'B') {
                fprintf(stderr, "%s\n", msg->bad_channel);
                return 2;
            }
            opts.channel = c;
        } else if (!strcmp(argv[i], "--mode") && i + 1 < argc) {
            const char *m = argv[++i];
            if (strlen(m) != 1) { usage(argv[0]); return 2; }
            char c = (char)toupper((unsigned char)m[0]);
            if (c != 'T' && c != 'F') { usage(argv[0]); return 2; }
            opts.mode = c;
        } else if (!strcmp(argv[i], "--model") && i + 1 < argc) {
            opts.ftdi_model = argv[++i];
        } else if (!strcmp(argv[i], "--events")) {
            emit_events = true;
        } else if (!strcmp(argv[i], "-h") || !strcmp(argv[i], "--help")) {
            usage(argv[0]);
            return 0;
        } else {
            usage(argv[0]);
            return 2;
        }
    }

    const struct eeprom24_profile *prof = find_profile(profile_name);
    if (!prof || !action || (action != 'e' && !file_path)) {
        usage(argv[0]);
        return 2;
    }

    uint8_t base_addr7 = prof->base_addr7;
    if (custom_addr >= 0) {
        uint8_t pin_bits = (uint8_t)(custom_addr - 0x50);
        if ((pin_bits & ~prof->selectable_pin_mask) != 0) {
            fprintf(stderr, "%s (0x%02x)\n", msg->bad_addr, (unsigned)custom_addr);
            return 2;
        }
        base_addr7 = (uint8_t)custom_addr;
    }

    if (action == 'e') memset(image, 0xff, prof->capacity_bytes);
    if ((action == 'w' || action == 'V') && !load_image(file_path, prof->capacity_bytes)) return 1;
    if (adapter_open(&opts)) {
        fprintf(stderr, "%s %s\n", msg->open_error, programmer);
        evt("error", 0, prof->capacity_bytes, "OPEN_ERROR");
        return 1;
    }
    bool ok = run(action, prof, base_addr7);
    adapter_close();
    if (!ok || (action == 'r' && !save_image(file_path, prof->capacity_bytes))) return 1;
    printf("%s [%u B]\n", action == 'r' ? msg->read_ok : msg->verified, prof->capacity_bytes);
    return 0;
}
