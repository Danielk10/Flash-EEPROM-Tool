// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <stdlib.h>
#include <string.h>
#include <strings.h>

struct messages {
    const char *title, *model, *file, *options;
    const char *size, *write_error, *read_error, *mismatch, *open_error;
    const char *read_ok, *verified, *ack_timeout, *bad_addr, *bad_channel;
};

static const struct messages *cli_messages(void) {
    static const struct messages en = {
        "I2C EEPROM", "MODEL", "FILE",
        "-r read, -w write and verify, -V compare, -e fill with FF and verify, [--addr 0x50] [--channel A|B] [--mode T|F] [--events].",
        "Required image size in bytes", "Write failed at", "Read failed at",
        "Mismatch at", "Could not initialize", "Read", "Verified",
        "Write-cycle ACK timeout at", "Invalid I2C address for selected profile",
        "Invalid or unsupported channel (MPSSE supports A and B only)"
    };
    static const struct messages es = {
        "EEPROM I2C", "MODELO", "ARCHIVO",
        "-r lee, -w escribe y verifica, -V compara, -e rellena con FF y verifica, [--addr 0x50] [--channel A|B] [--mode T|F] [--events].",
        "Tamaño exacto de la imagen en bytes", "Error de escritura en", "Error de lectura en",
        "Diferencia en", "No se pudo iniciar", "Leídos", "Verificados",
        "Tiempo agotado esperando ACK de escritura en", "Dirección I2C no válida para el perfil",
        "Canal no válido o no compatible (MPSSE solo admite A y B)"
    };
    static const struct messages zh = {
        "I2C EEPROM", "型号", "文件",
        "-r 读取，-w 写入并校验，-V 比较，-e 填充 FF 并校验，[--addr 0x50] [--channel A|B] [--mode T|F] [--events]。",
        "镜像所需大小（字节）", "写入失败位置", "读取失败位置",
        "数据不一致位置", "无法初始化", "已读取", "已校验",
        "等待写入 ACK 超时位置", "所选型号的 I2C 地址无效",
        "通道无效或不支持（MPSSE 仅支持 A 和 B）"
    };
    static const struct messages tw = {
        "I2C EEPROM", "型號", "檔案",
        "-r 讀取，-w 寫入並驗證，-V 比較，-e 填入 FF 並驗證，[--addr 0x50] [--channel A|B] [--mode T|F] [--events]。",
        "映像檔所需大小（位元組）", "寫入失敗位置", "讀取失敗位置",
        "資料不一致位置", "無法初始化", "已讀取", "已驗證",
        "等待寫入 ACK 逾時位置", "所選型號的 I2C 位址無效",
        "通道無效或不支援（MPSSE 僅支援 A 與 B）"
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
