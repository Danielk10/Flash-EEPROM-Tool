// SPDX-License-Identifier: GPL-3.0-or-later
// Interfaz común para los dos controladores I2C experimentales.
#include "adapter.h"
#include "messages.h"
#include <stdio.h>
#include <string.h>
#include <strings.h>
#include <unistd.h>

static const char *const profiles[] = {
    "24c01", "24c02", "24c04", "24c08", "24c16", "24c32",
    "24c64", "24c128", "24c256", "24c512", "24c1024"
};
static uint8_t image[131072];
static const struct messages *msg;

static unsigned capacity_of(const char *name) {
    for (unsigned i = 0; i < sizeof profiles / sizeof *profiles; ++i)
        if (!strcasecmp(name, profiles[i])) return 128u << i;
    return 0;
}

static void usage(const char *name) {
    printf("%s (%s)\n%s -s %s [-r %s | -w %s | -V %s | -e]\n",
           programmer, msg->title, name, msg->model, msg->file, msg->file, msg->file);
    for (unsigned i = 0; i < sizeof profiles / sizeof *profiles; ++i)
        printf("%s ", profiles[i]);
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

static bool run(char action, unsigned size) {
    unsigned block = size <= 256 ? 8 : size <= 2048 ? 16 : MAX_BLOCK;
    if (action == 'w' || action == 'e') {
        for (unsigned pos = 0; pos < size; pos += block) {
            if (transfer(true, image + pos, pos, block, size)) {
                fprintf(stderr, "%s %u\n", msg->write_error, pos);
                return false;
            }
            usleep(10000); // Esperar el ciclo de escritura de la EEPROM.
        }
    }
    // Releer también después de escribir o borrar, incluidos los cambios de banco.
    uint8_t buf[MAX_BLOCK];
    for (unsigned pos = 0; pos < size; pos += block) {
        if (transfer(false, buf, pos, block, size)) {
            fprintf(stderr, "%s %u\n", msg->read_error, pos);
            return false;
        }
        if (action == 'r') {
            memcpy(image + pos, buf, block);
        } else {
            for (unsigned i = 0; i < block; ++i) {
                if (image[pos + i] != buf[i]) {
                    fprintf(stderr, "%s %u\n", msg->mismatch, pos + i);
                    return false;
                }
            }
        }
    }
    return true;
}

int main(int argc, char **argv) {
    msg = cli_messages();
    if (argc == 2 && (!strcmp(argv[1], "-h") || !strcmp(argv[1], "--help"))) {
        usage(argv[0]);
        return 0;
    }
    unsigned size = argc >= 3 && !strcmp(argv[1], "-s") ? capacity_of(argv[2]) : 0;
    if (!size || !((argc == 4 && !strcmp(argv[3], "-e")) ||
                   (argc == 5 && (!strcmp(argv[3], "-r") || !strcmp(argv[3], "-w") ||
                                  !strcmp(argv[3], "-V"))))) {
        usage(argv[0]);
        return 2;
    }
    char action = argv[3][1];
    if (action == 'e') memset(image, 0xff, size);
    if ((action == 'w' || action == 'V') && !load_image(argv[4], size)) return 1;
    if (adapter_open()) {
        fprintf(stderr, "%s %s\n", msg->open_error, programmer);
        return 1;
    }
    bool ok = run(action, size);
    adapter_close();
    if (!ok || (action == 'r' && !save_image(argv[4], size))) return 1;
    printf("%s [%u B]\n", action == 'r' ? msg->read_ok : msg->verified, size);
    return 0;
}
