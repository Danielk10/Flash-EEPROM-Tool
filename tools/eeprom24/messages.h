// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <stdlib.h>
#include <string.h>
#include <strings.h>

struct messages {
    const char *title, *model, *file, *options;
    const char *size, *write_error, *read_error, *mismatch, *open_error;
    const char *read_ok, *verified;
};

static const struct messages *cli_messages(void) {
    static const struct messages en = {
        "Experimental I2C", "MODEL", "FILE",
        "-r read, -w write and verify, -V compare, -e fill with FF and verify.",
        "Required image size in bytes", "Write failed at", "Read failed at",
        "Mismatch at", "Could not initialize", "Read", "Verified"
    };
    static const struct messages es = {
        "I2C experimental", "MODELO", "ARCHIVO",
        "-r lee, -w escribe y verifica, -V compara, -e rellena con FF y verifica.",
        "Tamaño exacto de la imagen en bytes", "Error de escritura en", "Error de lectura en",
        "Diferencia en", "No se pudo iniciar", "Leídos", "Verificados"
    };
    static const struct messages zh = {
        "实验性 I2C", "型号", "文件",
        "-r 读取，-w 写入并校验，-V 比较，-e 填充 FF 并校验。",
        "镜像所需大小（字节）", "写入失败位置", "读取失败位置",
        "数据不一致位置", "无法初始化", "已读取", "已校验"
    };
    static const struct messages tw = {
        "實驗性 I2C", "型號", "檔案",
        "-r 讀取，-w 寫入並驗證，-V 比較，-e 填入 FF 並驗證。",
        "映像檔所需大小（位元組）", "寫入失敗位置", "讀取失敗位置",
        "資料不一致位置", "無法初始化", "已讀取", "已驗證"
    };
    const char *lang = getenv("EEPROM_LANG");
    if (!lang) lang = getenv("LANG");
    if (!lang) return &en;
    if (!strncasecmp(lang, "es", 2)) return &es;
    if (!strncasecmp(lang, "zh", 2)) {
        return strstr(lang, "Hant") || strstr(lang, "TW") || strstr(lang, "HK") ||
               strstr(lang, "MO") ? &tw : &zh;
    }
    return &en;
}
