#include <iostream>
#include <vector>
#include <string>
#include <cstring>
#include <algorithm>
#include <thread>
#include <mutex>
#include <atomic>
#include <unistd.h>
#include <fcntl.h>
#include <termios.h>
#include <sys/select.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <cstdint>
#include <cstdlib>

// Op-codes del protocolo SPI para memorias Flash NOR.
#define CMD_WREN         0x06
#define CMD_WRDI         0x04
#define CMD_RDSR         0x05
#define CMD_RDSR2        0x35
#define CMD_RDSR3        0x15
#define CMD_WRSR         0x01
#define CMD_READ         0x03
#define CMD_FAST_READ    0x0B
#define CMD_PP           0x02
#define CMD_SE           0x20
#define CMD_BE32         0x52
#define CMD_BE64         0xD8
#define CMD_CE           0xC7
#define CMD_CE_ALT       0x60
#define CMD_RDID         0x9F
#define CMD_REMS         0x90
#define CMD_RES          0xAB

// Inversión de bits requerida para CH341A
uint8_t reverse_byte(uint8_t b) {
    b = ((b & 0xF0) >> 4) | ((b & 0x0F) << 4);
    b = ((b & 0xCC) >> 2) | ((b & 0x33) << 2);
    b = ((b & 0xAA) >> 1) | ((b & 0x55) << 1);
    return b;
}

// Clase para simular un chip de memoria flash SPI configurable.
// Por defecto: GigaDevice GD25Q80 (1 MB, JEDEC C8 40 14).
// Con --mx25l128: Macronix MX25L128 (16 MB, JEDEC C2 20 18), el chip del
// issue #101 que hace que flashrom encuentre cinco definiciones compatibles.
class SpiFlashChip {
private:
    std::vector<uint8_t> memory;
    uint8_t jedec_manufacturer;
    uint8_t jedec_memory_type;
    uint8_t jedec_capacity;
    uint8_t rems_device_id;
    std::mutex mtx;
    bool write_enable;
    uint8_t status_reg;
    bool cs_active;

    enum SpiState {
        SPI_IDLE,
        SPI_CMD,
        SPI_ADDR1,
        SPI_ADDR2,
        SPI_ADDR3,
        SPI_DUMMY,
        SPI_DATA_OUT,
        SPI_DATA_IN
    } state;

    uint8_t cmd;
    uint32_t addr;
    uint32_t byte_count;

public:
    SpiFlashChip(size_t size_bytes = 1048576,
                 uint8_t manufacturer_id = 0xC8,
                 uint8_t memory_type = 0x40,
                 uint8_t capacity_id = 0x14,
                 uint8_t device_id = 0x13)
        : memory(size_bytes, 0xFF),
          jedec_manufacturer(manufacturer_id),
          jedec_memory_type(memory_type),
          jedec_capacity(capacity_id),
          rems_device_id(device_id),
          write_enable(false), status_reg(0x00), cs_active(false),
          state(SPI_IDLE), cmd(0), addr(0), byte_count(0) {}

    void load(const std::string& path) {
        std::lock_guard<std::mutex> lock(mtx);
        FILE* f = fopen(path.c_str(), "rb");
        if (f) {
            size_t r = fread(memory.data(), 1, memory.size(), f);
            std::cout << "[FLASH] Cargados " << r << " bytes desde " << path << std::endl;
            fclose(f);
        } else {
            std::cout << "[WARN] No se pudo abrir " << path << " para lectura." << std::endl;
        }
    }

    void save(const std::string& path) {
        std::lock_guard<std::mutex> lock(mtx);
        FILE* f = fopen(path.c_str(), "wb");
        if (f) {
            size_t w = fwrite(memory.data(), 1, memory.size(), f);
            std::cout << "[FLASH] Guardados " << w << " bytes en " << path << std::endl;
            fclose(f);
        } else {
            std::cout << "[WARN] No se pudo abrir " << path << " para escritura." << std::endl;
        }
    }

    void fill(const std::string& pattern) {
        std::lock_guard<std::mutex> lock(mtx);
        if (pattern == "empty" || pattern == "0xff") {
            std::fill(memory.begin(), memory.end(), 0xFF);
        } else if (pattern == "count") {
            for (size_t i = 0; i < memory.size(); i++) {
                memory[i] = (uint8_t)(i & 0xFF);
            }
        } else if (pattern == "random") {
            srand(time(NULL));
            for (size_t i = 0; i < memory.size(); i++) {
                memory[i] = (uint8_t)(rand() & 0xFF);
            }
        }
        std::cout << "[FLASH] Memoria rellenada con patrón: " << pattern << std::endl;
    }

    void csAssert() {
        std::lock_guard<std::mutex> lock(mtx);
        cs_active = true;
        state = SPI_CMD;
    }

    void csDeassert() {
        std::lock_guard<std::mutex> lock(mtx);
        cs_active = false;
        state = SPI_IDLE;
    }

    uint8_t transfer(uint8_t mosi) {
        std::lock_guard<std::mutex> lock(mtx);
        uint8_t miso = 0xFF;

        switch (state) {
            case SPI_IDLE:
                state = SPI_CMD;
                // fallthrough
            case SPI_CMD:
                cmd = mosi;
                addr = 0;
                byte_count = 0;

                if (cmd == CMD_RDID) {
                    state = SPI_DATA_OUT;
                } else if (cmd == CMD_READ || cmd == CMD_FAST_READ || cmd == CMD_PP ||
                           cmd == CMD_SE || cmd == CMD_BE32 || cmd == CMD_BE64 ||
                           cmd == CMD_REMS || cmd == CMD_RES) {
                    state = SPI_ADDR1;
                } else if (cmd == CMD_RDSR ||
                           (jedec_manufacturer == 0xEF && (cmd == CMD_RDSR2 || cmd == CMD_RDSR3))) {
                    state = SPI_DATA_OUT;
                } else if (cmd == CMD_WRSR) {
                    state = SPI_DATA_IN;
                } else if (cmd == CMD_WREN) {
                    write_enable = true;
                    std::cout << "[FLASH-DEBUG] CMD_WREN, write_enable = true" << std::endl;
                    state = SPI_IDLE;
                } else if (cmd == CMD_WRDI) {
                    write_enable = false;
                    std::cout << "[FLASH-DEBUG] CMD_WRDI, write_enable = false" << std::endl;
                    state = SPI_IDLE;
                } else if (cmd == CMD_CE || cmd == CMD_CE_ALT) {
                    std::cout << "[FLASH-DEBUG] CMD_CE, write_enable = " << (write_enable ? "true" : "false") << std::endl;
                    if (write_enable) {
                        std::fill(memory.begin(), memory.end(), 0xFF);
                    }
                    state = SPI_IDLE;
                } else {
                    state = SPI_IDLE;
                }
                break;

            case SPI_ADDR1:
                addr = (addr << 8) | mosi;
                state = SPI_ADDR2;
                break;
            case SPI_ADDR2:
                addr = (addr << 8) | mosi;
                state = SPI_ADDR3;
                break;
            case SPI_ADDR3:
                addr = (addr << 8) | mosi;
                addr &= 0xFFFFFF; // 24-bit address

                if (cmd == CMD_READ) {
                    state = SPI_DATA_OUT;
                } else if (cmd == CMD_FAST_READ) {
                    state = SPI_DUMMY;
                } else if (cmd == CMD_PP) {
                    std::cout << "[FLASH-DEBUG] CMD_PP (Page Program) at addr = 0x" << std::hex << addr << ", write_enable = " << (write_enable ? "true" : "false") << std::dec << std::endl;
                    state = SPI_DATA_IN;
                } else if (cmd == CMD_SE) {
                    std::cout << "[FLASH-DEBUG] CMD_SE (Sector Erase) at addr = 0x" << std::hex << addr << ", write_enable = " << (write_enable ? "true" : "false") << std::dec << std::endl;
                    if (write_enable) {
                        uint32_t start = addr & ~0xFFF;
                        for (uint32_t i = 0; i < 4096 && (start + i) < memory.size(); i++) {
                            memory[start + i] = 0xFF;
                        }
                    }
                    state = SPI_IDLE;
                } else if (cmd == CMD_BE32) {
                    std::cout << "[FLASH-DEBUG] CMD_BE32 at addr = 0x" << std::hex << addr << ", write_enable = " << (write_enable ? "true" : "false") << std::dec << std::endl;
                    if (write_enable) {
                        uint32_t start = addr & ~0x7FFF;
                        for (uint32_t i = 0; i < 32768 && (start + i) < memory.size(); i++) {
                            memory[start + i] = 0xFF;
                        }
                    }
                    state = SPI_IDLE;
                } else if (cmd == CMD_BE64) {
                    std::cout << "[FLASH-DEBUG] CMD_BE64 at addr = 0x" << std::hex << addr << ", write_enable = " << (write_enable ? "true" : "false") << std::dec << std::endl;
                    if (write_enable) {
                        uint32_t start = addr & ~0xFFFF;
                        for (uint32_t i = 0; i < 65536 && (start + i) < memory.size(); i++) {
                            memory[start + i] = 0xFF;
                        }
                    }
                    state = SPI_IDLE;
                } else if (cmd == CMD_REMS || cmd == CMD_RES) {
                    state = SPI_DATA_OUT;
                } else {
                    state = SPI_IDLE;
                }
                break;

            case SPI_DUMMY:
                state = SPI_DATA_OUT;
                break;

            case SPI_DATA_OUT:
                if (cmd == CMD_RDID) {
                    if (byte_count == 0) miso = jedec_manufacturer;
                    else if (byte_count == 1) miso = jedec_memory_type;
                    else if (byte_count == 2) miso = jedec_capacity;
                    else miso = 0x00;
                    byte_count++;
                } else if (cmd == CMD_READ || cmd == CMD_FAST_READ) {
                    miso = memory[addr];
                    addr = (addr + 1) % memory.size();
                } else if (cmd == CMD_RDSR) {
                    miso = status_reg | (write_enable ? 0x02 : 0x00);
                } else if (cmd == CMD_RDSR2 || cmd == CMD_RDSR3) {
                    // Winbond de prueba sin protección de bloques ni modo quad.
                    miso = 0;
                } else if (cmd == CMD_REMS) {
                    if (byte_count % 2 == 0) miso = jedec_manufacturer;
                    else miso = rems_device_id;
                    byte_count++;
                } else if (cmd == CMD_RES) {
                    miso = rems_device_id;
                }
                break;

            case SPI_DATA_IN:
                if (cmd == CMD_PP) {
                    if (write_enable) {
                        uint32_t page_offset = addr & 0xFF;
                        uint32_t page_start = addr & ~0xFF;
                        memory[page_start + page_offset] &= mosi; // Page Program solo limpia bits
                        addr = page_start + ((page_offset + 1) & 0xFF);
                    }
                } else if (cmd == CMD_WRSR) {
                    status_reg = mosi;
                    state = SPI_IDLE;
                }
                break;
        }
        return miso;
    }
};

// ---------------------------------------------------------------------------
// Modelo de EEPROM I2C 24Cxx para el modo I2C_STREAM del CH341A.
// Soporta 24C01..24C1024: memoria persistente, dirección de memoria de 1 byte
// (24C01..24C16, hasta 2 KiB) o 2 bytes (24C32..24C1024), escritura por
// páginas con wrap y lectura secuencial con autoincremento.
// ---------------------------------------------------------------------------
class I2cEepromChip {
private:
    std::vector<uint8_t> memory;
    uint8_t page_size;
    uint8_t addr_size;
    std::mutex mtx;

public:
    explicit I2cEepromChip(size_t size_bytes = 131072)
        : memory(size_bytes > 0 ? size_bytes : 131072, 0xFF),
          page_size(size_bytes <= 256 ? 8 : (size_bytes <= 2048 ? 16 : 32)),
          addr_size(size_bytes <= 2048 ? 1 : 2) {}

    size_t size() const { return memory.size(); }
    uint8_t getPageSize() const { return page_size; }
    uint8_t getAddrSize() const { return addr_size; }

    void load(const std::string& path) {
        std::lock_guard<std::mutex> lock(mtx);
        FILE* f = fopen(path.c_str(), "rb");
        if (f) {
            std::fill(memory.begin(), memory.end(), 0xFF);
            size_t r = fread(memory.data(), 1, memory.size(), f);
            fclose(f);
            std::cout << "[EEPROM] Cargados " << r << " bytes desde " << path << std::endl;
        } else {
            std::cout << "[WARN] No se pudo abrir " << path << " para lectura de EEPROM." << std::endl;
        }
    }

    void save(const std::string& path) {
        std::lock_guard<std::mutex> lock(mtx);
        FILE* f = fopen(path.c_str(), "wb");
        if (f) {
            size_t w = fwrite(memory.data(), 1, memory.size(), f);
            fclose(f);
            std::cout << "[EEPROM] Guardados " << w << " bytes en " << path << std::endl;
        } else {
            std::cout << "[WARN] No se pudo abrir " << path << " para escritura de EEPROM." << std::endl;
        }
    }

    uint32_t maskAddress(uint32_t addr) const {
        return memory.empty() ? 0 : (addr % (uint32_t)memory.size());
    }

    uint8_t readByte(uint32_t addr) {
        std::lock_guard<std::mutex> lock(mtx);
        return memory[maskAddress(addr)];
    }

    void writeByte(uint32_t addr, uint8_t value) {
        std::lock_guard<std::mutex> lock(mtx);
        memory[maskAddress(addr)] = value;
    }
};

// Configura el tamaño de EEPROM I2C desde nombre comercial o bytes.
static size_t parse_eeprom_size_arg(const std::string& val, bool& ok) {
    ok = true;
    if (val == "24c01") return 128;
    if (val == "24c02") return 256;
    if (val == "24c04") return 512;
    if (val == "24c08") return 1024;
    if (val == "24c16") return 2048;
    if (val == "24c32") return 4096;
    if (val == "24c64") return 8192;
    if (val == "24c128") return 16384;
    if (val == "24c256") return 32768;
    if (val == "24c512") return 65536;
    if (val == "24c1024") return 131072;
    char* end = nullptr;
    unsigned long v = strtoul(val.c_str(), &end, 0);
    if (!end || *end != '\0' || v == 0) {
        ok = false;
        return 131072;
    }
    return (size_t)v;
}

// Configuración de PTY y retorno del master_fd
int setup_pty(const std::string& symlink_path) {
    int master_fd = posix_openpt(O_RDWR | O_NOCTTY);
    if (master_fd < 0) {
        std::cerr << "Error posix_openpt: " << strerror(errno) << std::endl;
        return -1;
    }
    if (grantpt(master_fd) < 0 || unlockpt(master_fd) < 0) {
        std::cerr << "Error grantpt/unlockpt" << std::endl;
        close(master_fd);
        return -1;
    }

    char* slave_name = ptsname(master_fd);
    if (!slave_name) {
        std::cerr << "Error ptsname" << std::endl;
        close(master_fd);
        return -1;
    }

    // Configurar master a RAW
    struct termios tio;
    if (tcgetattr(master_fd, &tio) == 0) {
        cfmakeraw(&tio);
        tcsetattr(master_fd, TCSANOW, &tio);
    }

    unlink(symlink_path.c_str());
    if (symlink(slave_name, symlink_path.c_str()) < 0) {
        std::cerr << "Error creando symlink " << symlink_path << ": " << strerror(errno) << std::endl;
    }

    return master_fd;
}

// Función auxiliar para leer exactamente N bytes de un FD
bool read_exactly(int fd, uint8_t* buf, size_t n) {
    size_t total = 0;
    while (total < n) {
        fd_set rfds;
        FD_ZERO(&rfds);
        FD_SET(fd, &rfds);

        struct timeval tv = {5, 0}; // Timeout de 5s
        int s = select(fd + 1, &rfds, nullptr, nullptr, &tv);
        if (s <= 0) return false;

        ssize_t r = read(fd, buf + total, n - total);
        if (r <= 0) return false;
        total += r;
    }
    return true;
}

// Escribir todos los bytes (evita writes parciales en tramas largas)
bool write_all(int fd, const void* data, size_t n) {
    const uint8_t* p = (const uint8_t*)data;
    size_t total = 0;
    while (total < n) {
        ssize_t w = write(fd, p + total, n - total);
        if (w <= 0) return false;
        total += w;
    }
    return true;
}

// Hilo del emulador Serprog
void serprog_thread(SpiFlashChip* flash, const std::string& symlink) {
    std::cout << "[SERPROG] Iniciando emulación en " << symlink << std::endl;

    while (true) {
        int master_fd = setup_pty(symlink);
        if (master_fd < 0) {
            std::this_thread::sleep_for(std::chrono::seconds(2));
            continue;
        }

        // Enviar beacon de arranque (AA 55)
        uint8_t beacon[2] = {0xAA, 0x55};
        write(master_fd, beacon, 2);

        std::cout << "[SERPROG] Puerto serie listo. Esperando comandos..." << std::endl;

        while (true) {
            uint8_t cmd;
            ssize_t r = read(master_fd, &cmd, 1);
            if (r <= 0) {
                std::cout << "[SERPROG] Cliente desconectado." << std::endl;
                break;
            }

            switch (cmd) {
                case 0x00: { // NOP
                    uint8_t resp = 0x06; // S_ACK
                    write(master_fd, &resp, 1);
                    break;
                }
                case 0x01: { // Query Interface Version
                    uint8_t resp[3] = {0x06, 0x01, 0x00}; // ACK + v1.0
                    write(master_fd, resp, 3);
                    break;
                }
                case 0x02: { // Query Command Map
                    uint8_t resp[33] = {0};
                    resp[0] = 0x06; // ACK
                    resp[1] = 0x3F; // 0x00..0x05 soportados
                    resp[3] = 0x0D; // 0x10, 0x12, 0x13 soportados
                    write(master_fd, resp, 33);
                    break;
                }
                case 0x03: { // Query Programmer Name
                    uint8_t resp[17] = {0};
                    resp[0] = 0x06;
                    memcpy(&resp[1], "arduino", 7);
                    write(master_fd, resp, 17);
                    break;
                }
                case 0x04: { // Query Serial Buffer Size
                    uint8_t resp[3] = {0x06, 0x40, 0x00}; // 64 bytes (0x0040)
                    write(master_fd, resp, 3);
                    break;
                }
                case 0x05: { // Query Supported Bustypes
                    uint8_t resp[2] = {0x06, 0x08}; // ACK + SPI
                    write(master_fd, resp, 2);
                    break;
                }
                case 0x10: { // SYNCNOP
                    uint8_t resp[2] = {0x15, 0x06}; // S_NAK + S_ACK
                    write(master_fd, resp, 2);
                    break;
                }
                case 0x12: { // Set Bus Type
                    uint8_t bt;
                    if (!read_exactly(master_fd, &bt, 1)) break;
                    uint8_t resp = (bt == 0x08) ? 0x06 : 0x15;
                    write(master_fd, &resp, 1);
                    break;
                }
                case 0x13: { // SPI Operation
                    uint8_t len_bytes[6];
                    if (!read_exactly(master_fd, len_bytes, 6)) break;
                    uint32_t slen = len_bytes[0] | (len_bytes[1] << 8) | (len_bytes[2] << 16);
                    uint32_t rlen = len_bytes[3] | (len_bytes[4] << 8) | (len_bytes[5] << 16);

                    flash->csAssert();

                    // Leer slen bytes, transferir
                    std::vector<uint8_t> sbuf(slen);
                    if (slen > 0) {
                        if (!read_exactly(master_fd, sbuf.data(), slen)) {
                            flash->csDeassert();
                            break;
                        }
                        for (uint32_t i = 0; i < slen; i++) {
                            flash->transfer(sbuf[i]);
                        }
                    }

                    // Enviar ACK de escritura completada
                    uint8_t ack = 0x06;
                    write(master_fd, &ack, 1);

                    // Si hay rlen, transferir dummy y enviar de vuelta
                    if (rlen > 0) {
                        std::vector<uint8_t> rbuf(rlen);
                        for (uint32_t i = 0; i < rlen; i++) {
                            rbuf[i] = flash->transfer(0x00);
                        }
                        write_all(master_fd, rbuf.data(), rlen);
                    }

                    flash->csDeassert();
                    break;
                }
                default: {
                    uint8_t resp = 0x15; // NAK
                    write(master_fd, &resp, 1);
                    break;
                }
            }
        }
        close(master_fd);
    }
}

// Hilo del emulador Bus Pirate
void buspirate_thread(SpiFlashChip* flash, const std::string& symlink) {
    std::cout << "[BUSPIRATE] Iniciando emulación en " << symlink << std::endl;

    while (true) {
        int master_fd = setup_pty(symlink);
        if (master_fd < 0) {
            std::this_thread::sleep_for(std::chrono::seconds(2));
            continue;
        }

        std::cout << "[BUSPIRATE] Puerto listo en modo texto..." << std::endl;

        enum Mode { TEXT, BBIO, SPI } mode = TEXT;
        int zero_count = 0;

        while (true) {
            uint8_t b;
            ssize_t r = read(master_fd, &b, 1);
            if (r <= 0) break;

            if (mode == TEXT) {
                if (b == '\r' || b == '\n') {
                    write(master_fd, "\r\nHiZ>", 7);
                } else if (b == '#') {
                    write(master_fd, "\r\nRESET\r\nHiZ>", 13);
                } else if (b == 0x00) {
                    zero_count++;
                    if (zero_count >= 20) {
                        mode = BBIO;
                        write(master_fd, "BBIO1", 5);
                        zero_count = 0;
                        std::cout << "[BUSPIRATE] Entró a modo binario (BBIO)" << std::endl;
                    }
                } else {
                    zero_count = 0;
                }
            } else if (mode == BBIO) {
                if (b == 0x01) {
                    mode = SPI;
                    write(master_fd, "SPI1", 4);
                    std::cout << "[BUSPIRATE] Entró a modo SPI" << std::endl;
                } else if (b == 0x00) {
                    write(master_fd, "BBIO1", 5);
                } else if (b == 0x0f) {
                    mode = TEXT;
                    write(master_fd, "Bus Pirate v3a Firmware v5.5 HiZ>", 33);
                    std::cout << "[BUSPIRATE] Reset a modo texto" << std::endl;
                } else {
                    write(master_fd, "\x00", 1);
                }
            } else if (mode == SPI) {
                if (b == 0x00) {
                    mode = BBIO;
                    write(master_fd, "BBIO1", 5);
                    std::cout << "[BUSPIRATE] Volvió a modo BBIO" << std::endl;
                } else if (b == 0x01) {
                    write(master_fd, "SPI1", 4);
                } else if (b == 0x02) { // CS Low
                    flash->csAssert();
                    write(master_fd, "\x01", 1);
                } else if (b == 0x03) { // CS High
                    flash->csDeassert();
                    write(master_fd, "\x01", 1);
                } else if ((b & 0xF0) == 0x40) { // Configure peripherals
                    write(master_fd, "\x01", 1);
                } else if ((b & 0xF0) == 0x60) { // Configure speed
                    write(master_fd, "\x01", 1);
                } else if ((b & 0xF0) == 0x80) { // Configure SPI options
                    write(master_fd, "\x01", 1);
                } else if ((b & 0xF0) == 0x10) { // Bulk SPI transfer
                    uint8_t len = (b & 0x0F) + 1;
                    std::vector<uint8_t> buf(len);
                    if (read_exactly(master_fd, buf.data(), len)) {
                        for (int i = 0; i < len; i++) {
                            buf[i] = flash->transfer(buf[i]);
                        }
                        write(master_fd, buf.data(), len);
                    }
                } else if (b == 0x04) { // Write-then-read
                    uint8_t len_bytes[4];
                    if (read_exactly(master_fd, len_bytes, 4)) {
                        uint16_t wlen = (len_bytes[0] << 8) | len_bytes[1];
                        uint16_t rlen = (len_bytes[2] << 8) | len_bytes[3];

                        std::vector<uint8_t> wbuf(wlen);
                        if (read_exactly(master_fd, wbuf.data(), wlen)) {
                            flash->csAssert();
                            for (uint16_t i = 0; i < wlen; i++) {
                                flash->transfer(wbuf[i]);
                            }

                            // Responder con ACK (0x01)
                            write(master_fd, "\x01", 1);

                            // Responder con los bytes leídos
                            std::vector<uint8_t> rbuf(rlen);
                            for (uint16_t i = 0; i < rlen; i++) {
                                rbuf[i] = flash->transfer(0x00);
                            }
                            write(master_fd, rbuf.data(), rlen);
                            flash->csDeassert();
                        }
                    }
                } else {
                    write(master_fd, "\x00", 1);
                }
            }
        }
        close(master_fd);
    }
}

// Hilo del emulador SPIDriver
void spidriver_thread(SpiFlashChip* flash, const std::string& symlink) {
    std::cout << "[SPIDRIVER] Iniciando emulación en " << symlink << std::endl;

    while (true) {
        int master_fd = setup_pty(symlink);
        if (master_fd < 0) {
            std::this_thread::sleep_for(std::chrono::seconds(2));
            continue;
        }

        std::cout << "[SPIDRIVER] Puerto listo. Esperando comandos..." << std::endl;

        while (true) {
            uint8_t cmd;
            ssize_t r = read(master_fd, &cmd, 1);
            if (r <= 0) {
                std::cout << "[SPIDRIVER] Cliente desconectado." << std::endl;
                break;
            }

            if (cmd == '?') {
                // Enviar status de 80 bytes
                char status[82];
                snprintf(status, sizeof(status), "[spidriver2 AAAAAAAA 00000002 5.190 000 21.9 1 1 1 ffff 0                      ]");
                write(master_fd, status, 80);
            } else if (cmd == 'e') {
                // Echo: leer un byte y devolverlo
                uint8_t val;
                if (read_exactly(master_fd, &val, 1)) {
                    write(master_fd, &val, 1);
                }
            } else if (cmd == 's') {
                // CS assert (low)
                flash->csAssert();
            } else if (cmd == 'u') {
                // CS deassert (high)
                flash->csDeassert();
            } else if (cmd == 'a' || cmd == 'b') {
                // Set signals: leer 1 byte
                uint8_t val;
                read_exactly(master_fd, &val, 1);
            } else if (cmd == 'x') {
                // Disconnect: deassert CS
                flash->csDeassert();
            } else if (cmd == 'm') {
                // Set SPI mode: leer 1 byte
                uint8_t val;
                read_exactly(master_fd, &val, 1);
            } else if (cmd >= 0x80 && cmd <= 0xBF) {
                // Transfer combined (read and write)
                uint32_t len = (cmd - 0x80) + 1;
                std::vector<uint8_t> mosi(len);
                std::vector<uint8_t> miso(len);
                if (read_exactly(master_fd, mosi.data(), len)) {
                    for (uint32_t i = 0; i < len; i++) {
                        miso[i] = flash->transfer(mosi[i]);
                    }
                    write(master_fd, miso.data(), len);
                }
            } else if (cmd >= 0xC0 && cmd <= 0xFF) {
                // Write only
                uint32_t len = (cmd - 0xC0) + 1;
                std::vector<uint8_t> mosi(len);
                if (read_exactly(master_fd, mosi.data(), len)) {
                    for (uint32_t i = 0; i < len; i++) {
                        flash->transfer(mosi[i]);
                    }
                }
            }
        }
        close(master_fd);
    }
}

// Estado de una transacción I2C sobre la EEPROM 24Cxx emulada.
struct Ch341I2cState {
    bool addressed = false;
    bool read_mode = false;
    uint8_t device_addr7 = 0;
    uint8_t addr_hi = 0;
    int addr_bytes_received = 0;
    uint32_t address = 0;
};

// Procesa un byte enviado por el maestro I2C (opcode STM_OUT del CH341A).
static void i2c_process_out_byte(I2cEepromChip* eeprom, Ch341I2cState& st, uint8_t value) {
    if (!st.addressed) {
        // Primer byte tras START: dirección I2C de 7 bits + bit R/W.
        st.device_addr7 = value >> 1;
        st.read_mode = (value & 0x01) != 0;
        st.addressed = true;
        st.addr_bytes_received = 0;
        st.addr_hi = 0;
        return;
    }
    if (st.read_mode) {
        return; // el maestro no debe escribir datos en modo lectura
    }
    if ((st.device_addr7 & 0x78) != 0x50) {
        return; // dirección fuera del rango 24Cxx (0x50..0x57)
    }
    uint8_t addr_bytes = eeprom->getAddrSize();
    if (st.addr_bytes_received < addr_bytes) {
        if (addr_bytes == 2) {
            if (st.addr_bytes_received == 0) {
                st.addr_hi = value;
            } else {
                // En 24C1024 (128 KiB) el bit 0 de la dirección I2C es el
                // bloque de 64 KiB (A16); en el resto de 24C32..24C512 se
                // ignora porque la dirección cabe en 16 bits.
                uint32_t block = 0;
                if (eeprom->size() > 65536)
                    block = (uint32_t)(st.device_addr7 & 0x01) << 16;
                st.address = block | ((uint32_t)st.addr_hi << 8) | value;
            }
        } else {
            // En 24C01..24C16 los bits bajos de la dirección de dispositivo
            // forman los bits altos de la dirección de memoria.
            st.address = ((uint32_t)(st.device_addr7 & 0x07) << 8) | value;
        }
        st.addr_bytes_received++;
        return;
    }
    // Byte de datos: escritura en memoria con wrap dentro de la página.
    eeprom->writeByte(st.address, value);
    uint32_t page_mask = (uint32_t)eeprom->getPageSize() - 1;
    st.address = (st.address & ~page_mask) | ((st.address + 1) & page_mask);
}

// Lógica de emulación CH341A para un socket/FD determinado (SPI + I2C EEPROM)
void handle_ch341a_client(SpiFlashChip* flash, I2cEepromChip* eeprom, int fd) {
    std::cout << "[CH341A-DEBUG] Cliente conectado al descriptor de socket/archivo " << fd << std::endl;
    Ch341I2cState i2c_state;

    // Enviar descriptor USB de 18 bytes al inicio para que libusb lo lea
    uint8_t ch341a_descriptor[18] = {
        18, 1, 0x10, 0x01, 0xFF, 0x00, 0x00, 64,
        0x86, 0x1a, 0x12, 0x55, 0x00, 0x01,
        1, 2, 0, 1
    };
    if (write(fd, ch341a_descriptor, 18) != 18) {
        std::cerr << "[CH341A] Error al escribir descriptor" << std::endl;
    }

    while (true) {
        uint32_t packet_len = 0;
        if (!read_exactly(fd, (uint8_t*)&packet_len, 4)) {
            std::cout << "[CH341A-DEBUG] EOF leyendo packet_len" << std::endl;
            break;
        }
        std::cout << "[CH341A-DEBUG] Recibido packet_len = " << packet_len << std::endl;

        std::vector<uint8_t> buf(packet_len);
        if (!read_exactly(fd, buf.data(), packet_len)) {
            std::cout << "[CH341A-DEBUG] EOF leyendo datos de longitud " << packet_len << std::endl;
            break;
        }

        uint32_t idx = 0;
        while (idx < packet_len) {
            uint8_t cmd = buf[idx++];
            // Relleno de alineación a 32 bytes entre paquetes CH341A.
            if (cmd == 0x00) continue;
            std::cout << "[CH341A-DEBUG] Procesando comando: 0x" << std::hex << (int)cmd << std::dec << std::endl;
            if (cmd == 0xAB) { // CH341A_CMD_UIO_STREAM
                while (idx < packet_len) {
                    uint8_t op = buf[idx++];
                    if (op == 0x20) { // CH341A_CMD_UIO_STM_END
                        std::cout << "[CH341A-DEBUG] UIO_STM_END" << std::endl;
                        break;
                    } else if ((op & 0xC0) == 0x80) { // CH341A_CMD_UIO_STM_OUT
                        uint8_t pins = op & 0x3F;
                        std::cout << "[CH341A-DEBUG] UIO_STM_OUT pins: 0x" << std::hex << (int)pins << std::dec << std::endl;
                        if ((pins & 0x01) == 0) {
                            flash->csAssert();
                        } else {
                            flash->csDeassert();
                        }
                    } else if ((op & 0xC0) == 0x40) { // CH341A_CMD_UIO_STM_DIR
                        // Ignorar
                    }
                }
                // Cada paquete USB del CH341A ocupa 32 bytes: el firmware
                // ignora el relleno posterior a UIO_STM_END.
                idx = ((idx + 31) / 32) * 32;
            } else if (cmd == 0xA8) { // CH341A_CMD_SPI_STREAM
                uint32_t rem_in_packet = (32 - (idx % 32)) % 32;
                uint32_t spi_len = std::min(rem_in_packet, packet_len - idx);
                std::cout << "[CH341A-DEBUG] SPI_STREAM, longitud = " << spi_len << std::endl;
                std::vector<uint8_t> resp_buf(spi_len);
                for (uint32_t i = 0; i < spi_len; i++) {
                    uint8_t mosi = reverse_byte(buf[idx++]);
                    uint8_t miso = flash->transfer(mosi);
                    resp_buf[i] = reverse_byte(miso);
                }
                std::cout << "[CH341A-DEBUG] Escribiendo respuesta SPI, longitud = " << spi_len << std::endl;
                // Protocolo [4B longitud LE][datos] que espera el parche de io.c (bulk IN)
                uint32_t resp_len = spi_len;
                write_all(fd, &resp_len, 4);
                write_all(fd, resp_buf.data(), spi_len);
            } else if (cmd == 0xAA) { // CH341A_CMD_I2C_STREAM
                std::vector<uint8_t> resp_buf;
                while (idx < packet_len) {
                    uint8_t op = buf[idx++];
                    if (op == 0x00) break; // CH341A_CMD_I2C_STM_END
                    if (op == 0x74) { // CH341A_CMD_I2C_STM_STA (start / repeated start)
                        i2c_state.addressed = false;
                        i2c_state.read_mode = false;
                        i2c_state.addr_bytes_received = 0;
                        i2c_state.addr_hi = 0;
                    } else if (op == 0x75) { // CH341A_CMD_I2C_STM_STO (stop)
                        i2c_state.addressed = false;
                        i2c_state.read_mode = false;
                        i2c_state.addr_bytes_received = 0;
                        i2c_state.addr_hi = 0;
                    } else if ((op & 0xF0) == 0x60) { // I2C_STM_SET (velocidad)
                        // Sin datos adicionales.
                    } else if ((op & 0xF0) == 0x40) { // I2C_STM_US (delay us)
                        // Sin datos adicionales.
                    } else if ((op & 0xF0) == 0x50) { // I2C_STM_MS (delay ms)
                        // Sin datos adicionales.
                    } else if (op == 0x0F) { // I2C_STM_DLY
                        // Sin datos adicionales.
                    } else if ((op & 0xC0) == 0x80) { // I2C_STM_OUT | len
                        int len = op & 0x3F;
                        if (idx + (uint32_t)len > packet_len) {
                            len = (int)(packet_len - idx);
                        }
                        for (int i = 0; i < len; i++) {
                            i2c_process_out_byte(eeprom, i2c_state, buf[idx++]);
                        }
                    } else if ((op & 0xC0) == 0xC0) { // I2C_STM_IN | len
                        int len = op & 0x3F;
                        // Longitud 0 significa recibir 1 byte final sin ACK.
                        if (len == 0) len = 1;
                        for (int i = 0; i < len; i++) {
                            uint8_t value = 0xFF;
                            if (i2c_state.addressed && i2c_state.read_mode) {
                                value = eeprom->readByte(i2c_state.address);
                                i2c_state.address = eeprom->maskAddress(i2c_state.address + 1);
                            }
                            resp_buf.push_back(value);
                        }
                    }
                }
                // Los frames ch341ReadCmdMarshall se colocan en ranuras de
                // 32 bytes; el resto de la ranura tras I2C_STM_END es relleno
                // de pila no inicializada y debe ignorarse.
                idx = ((idx + 31) / 32) * 32;
                // El CH341A devuelve los bytes de las operaciones IN mediante
                // transferencias bulk IN de hasta 32 bytes. El parche local de
                // libusb usa el framing [4B longitud LE][datos] por transferencia.
                size_t pos = 0;
                while (pos < resp_buf.size()) {
                    uint32_t chunk = (uint32_t)std::min<size_t>(32, resp_buf.size() - pos);
                    if (!write_all(fd, &chunk, 4) || !write_all(fd, &resp_buf[pos], chunk)) {
                        std::cerr << "[CH341A-I2C] Error escribiendo respuesta I2C" << std::endl;
                        break;
                    }
                    pos += chunk;
                }
            }
        }
    }
exit_client:
    std::cout << "[CH341A] Cliente desconectado." << std::endl;
}

// ---------------------------------------------------------------------------
// Emulación FTDI FT232H en modo SPI bitbang (libusb + libftdi + ft2232_spi)
//
// Protocolo por el socket (mismo FD para ambas direcciones, lo define
// patch_libusb_local.py):
//   - Primer lectura del hijo: descriptor USB de 18 bytes EN BRUTO (sin
//     prefijo) via libusb_get_device_descriptor parcheado.
//   - Todas las transferencias OUT del hijo (bulk MPSSE y control SIO):
//     [4B longitud LE][datos]. Control sin datos => [4:0] (se ignora).
//   - Todas las transferencias IN del hijo (bulk lectura de MISO):
//     [4B longitud LE][datos] escritos por este emulador.
//
// Demangling de libftdi (ftdi_read_data):
//   El FT232H es un dispositivo high-speed cuyo endpoint bulk declara
//   wMaxPacketSize = 512 (ver el descriptor de configuracion del parche de
//   libusb). libftdi toma ese valor como packet_size y elimina 2 bytes de
//   estado por CADA paquete de 512 bytes:
//   Layout de cada bloque de 512B: 2 bytes estado + 510 bytes de datos.
//   N <= 2          -> 0 bytes ("no more data")
//   3 <= N <= 512   -> N - 2 bytes de datos
//   N > 512         -> 510*(N/512) + max(0, N%512 - 2) bytes de datos
// ---------------------------------------------------------------------------
static const size_t FTDI_PACKET_SIZE = 512;
static const size_t FTDI_STATUS_SIZE = 2;
static const size_t FTDI_DATA_PER_PACKET = FTDI_PACKET_SIZE - FTDI_STATUS_SIZE; // 510

// Construye la trama cruda del socket que hace que ftdi_read_data devuelva
// exactamente D bytes de miso (miso[o..o+D)):
static std::vector<uint8_t> build_ftdi_frame(const std::vector<uint8_t>& miso, size_t o, size_t D) {
    std::vector<uint8_t> raw;
    size_t k = D / FTDI_DATA_PER_PACKET;
    size_t s = D % FTDI_DATA_PER_PACKET;
    if (s == 0) {
        // k paquetes completos [2 estado + 510 datos]
        raw.resize(FTDI_PACKET_SIZE * k, 0x00);
        for (size_t b = 0; b < k; b++)
            std::copy(miso.begin() + o + FTDI_DATA_PER_PACKET * b,
                      miso.begin() + o + FTDI_DATA_PER_PACKET * (b + 1),
                      raw.begin() + FTDI_PACKET_SIZE * b + FTDI_STATUS_SIZE);
    } else {
        // k paquetes completos + cola [2 estado + s datos]
        raw.resize(FTDI_PACKET_SIZE * k + FTDI_STATUS_SIZE + s, 0x00);
        for (size_t b = 0; b < k; b++)
            std::copy(miso.begin() + o + FTDI_DATA_PER_PACKET * b,
                      miso.begin() + o + FTDI_DATA_PER_PACKET * (b + 1),
                      raw.begin() + FTDI_PACKET_SIZE * b + FTDI_STATUS_SIZE);
        std::copy(miso.begin() + o + FTDI_DATA_PER_PACKET * k, miso.begin() + o + D,
                  raw.begin() + FTDI_PACKET_SIZE * k + FTDI_STATUS_SIZE);
    }
    return raw;
}

// Lógica de emulación FTDI FT232H para un socket/FD determinado
void handle_ftdi_client(SpiFlashChip* flash, int fd) {
    std::cout << "[FTDI] Cliente conectado al descriptor de socket/archivo " << fd << std::endl;

    // Descriptor USB de 18 bytes para FT232H (0403:6014), EN BRUTO (sin prefijo).
    // bcdDevice = 0x0900 => libftdi tipo TYPE_232H (alta velocidad, clock 60 MHz).
    uint8_t ftdi_descriptor[18] = {
        18, 1, 0x00, 0x02, 0, 0, 0, 64,
        0x03, 0x04, 0x14, 0x60, 0x00, 0x09,
        0, 0, 0, 1
    };
    if (!write_all(fd, ftdi_descriptor, 18)) {
        std::cerr << "[FTDI] Error al escribir descriptor" << std::endl;
        return;
    }

    while (true) {
        uint32_t packet_len = 0;
        if (!read_exactly(fd, (uint8_t*)&packet_len, 4)) {
            std::cout << "[FTDI] EOF leyendo packet_len" << std::endl;
            break;
        }

        if (packet_len == 0) {
            // Control SIO (reset, baudrate, latency, bitmode) sin datos.
            std::cout << "[FTDI] Transferencia de control ignorada" << std::endl;
            continue;
        }

        std::cout << "[FTDI] Recibido packet_len = " << packet_len << std::endl;
        std::vector<uint8_t> buf(packet_len);
        if (!read_exactly(fd, buf.data(), packet_len)) {
            std::cout << "[FTDI] EOF leyendo datos de longitud " << packet_len << std::endl;
            break;
        }

        if (packet_len == 8 && buf[0] == 0x40) {
            // Control transfer setup packet (Vendor OUT)
            std::cout << "[FTDI] Setup packet de control transfer ignorado" << std::endl;
            continue;
        }

        std::vector<uint8_t> miso;
        uint32_t idx = 0;
        while (idx < packet_len) {
            uint8_t op = buf[idx++];
            if (op == 0x80) { // SET_BITS_LOW: [value, direction] -> CS# (bit 0x08)
                uint8_t value = buf[idx], pindir = buf[idx + 1];
                idx += 2;
                if (value & 0x08)
                    flash->csDeassert();
                else
                    flash->csAssert();
                std::cout << "[FTDI] SET_BITS_LOW value=0x" << std::hex << (int)value
                          << " dir=0x" << (int)pindir << std::dec << std::endl;
            } else if (op == 0x82 || op == 0x86) { // SET_BITS_HIGH / TCK_DIVISOR: [x, y]
                idx += 2;
            } else if (op == 0x85 || op == 0x8A) { // LOOPBACK_END / DIS_DIV_5: sin args
                // nada que hacer
            } else if (op == 0x11) { // MPSSE_DO_WRITE|WRITE_NEG: [len16 LE][MOSI...]
                uint16_t cnt = buf[idx] | (buf[idx + 1] << 8); // = writecnt - 1
                idx += 2;
                for (uint32_t b = 0; b <= cnt; b++) {
                    (void)flash->transfer(buf[idx + b]); // rellena MOSI, se descarta MISO
                }
                idx += cnt + 1;
                std::cout << "[FTDI] DO_WRITE " << cnt + 1 << " bytes" << std::endl;
            } else if (op == 0x20) { // MPSSE_DO_READ: [len16 LE] -> MISO
                uint16_t cnt = buf[idx] | (buf[idx + 1] << 8); // = readcnt - 1
                idx += 2;
                for (uint32_t b = 0; b <= cnt; b++)
                    miso.push_back(flash->transfer(0x00));
                std::cout << "[FTDI] DO_READ " << cnt + 1 << " bytes" << std::endl;
            } else {
                std::cerr << "[FTDI] Operacion MPSSE desconocida: 0x" << std::hex << (int)op
                          << std::dec << " en indice " << idx - 1 << std::endl;
                break;
            }
        }

        // Emitir TODA la MISO pendiente de una vez: libftdi no alterna
        // OUT/IN durante ftdi_read_data, asi que no hay riesgo de deadlock
        // pre-escribiendo todas las tramas antes de que el hijo siga.
        // Max por trama: 4080 bytes de datos (8 paquetes de 512B = 4096,
        // que es el readbuffer_chunksize por defecto de libftdi).
        const size_t MAX_DATA_PER_FRAME = 8 * FTDI_DATA_PER_PACKET; // 4080
        size_t pos = 0;
        while (miso.size() - pos > MAX_DATA_PER_FRAME) {
            std::vector<uint8_t> raw = build_ftdi_frame(miso, pos, MAX_DATA_PER_FRAME);
            uint32_t raw_len = raw.size();
            if (!write_all(fd, (uint8_t*)&raw_len, 4) || !write_all(fd, &raw[0], raw.size())) {
                std::cerr << "[FTDI] Error escribiendo trama MISO" << std::endl;
                return;
            }
            pos += MAX_DATA_PER_FRAME;
        }
        if (pos < miso.size()) {
            std::vector<uint8_t> raw = build_ftdi_frame(miso, pos, miso.size() - pos);
            uint32_t raw_len = raw.size();
            if (!write_all(fd, (uint8_t*)&raw_len, 4) || !write_all(fd, &raw[0], raw.size())) {
                std::cerr << "[FTDI] Error escribiendo trama MISO" << std::endl;
                return;
            }
        }
    }
    std::cout << "[FTDI] Cliente desconectado." << std::endl;
}

// Servidor CH341A en UNIX Socket para modo background
void ch341a_socket_server(SpiFlashChip* flash, I2cEepromChip* eeprom,
                          const std::string& path, const std::string& eeprom_save_file) {
    unlink(path.c_str());
    int server_fd = socket(AF_UNIX, SOCK_STREAM, 0);
    if (server_fd < 0) {
        std::cerr << "[CH341A] Error socket UNIX" << std::endl;
        return;
    }

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    strncpy(addr.sun_path, path.c_str(), sizeof(addr.sun_path)-1);

    if (bind(server_fd, (struct sockaddr*)&addr, sizeof(addr)) < 0) {
        std::cerr << "[CH341A] Error bind UNIX socket" << std::endl;
        close(server_fd);
        return;
    }

    if (listen(server_fd, 5) < 0) {
        std::cerr << "[CH341A] Error listen UNIX socket" << std::endl;
        close(server_fd);
        return;
    }

    std::cout << "[CH341A] Servidor UNIX escuchando en " << path << std::endl;

    while (true) {
        int client_fd = accept(server_fd, nullptr, nullptr);
        if (client_fd >= 0) {
            handle_ch341a_client(flash, eeprom, client_fd);
            close(client_fd);
            if (!eeprom_save_file.empty()) {
                eeprom->save(eeprom_save_file);
            }
        }
    }
    close(server_fd);
}

// Servidor FTDI en UNIX Socket para modo background (misma lógica que CH341A)
void ftdi_socket_server(SpiFlashChip* flash, const std::string& path) {
    unlink(path.c_str());
    int server_fd = socket(AF_UNIX, SOCK_STREAM, 0);
    if (server_fd < 0) {
        std::cerr << "[FTDI] Error socket UNIX" << std::endl;
        return;
    }

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    strncpy(addr.sun_path, path.c_str(), sizeof(addr.sun_path)-1);

    if (bind(server_fd, (struct sockaddr*)&addr, sizeof(addr)) < 0) {
        std::cerr << "[FTDI] Error bind UNIX socket" << std::endl;
        close(server_fd);
        return;
    }

    if (listen(server_fd, 5) < 0) {
        std::cerr << "[FTDI] Error listen UNIX socket" << std::endl;
        close(server_fd);
        return;
    }

    std::cout << "[FTDI] Servidor UNIX escuchando en " << path << std::endl;

    while (true) {
        int client_fd = accept(server_fd, nullptr, nullptr);
        if (client_fd >= 0) {
            handle_ftdi_client(flash, client_fd);
            close(client_fd);
        }
    }
}

int main(int argc, char* argv[]) {
    bool run_ch341a = false;
    bool run_ftdi = false;
    bool run_serprog = false;
    bool run_buspirate = false;
    bool run_spidriver = false;
    bool run_all = false;
    bool run_mx25l128 = false;
    bool run_w25q128 = false;
    std::string flash_file = "";
    std::string save_file = "";
    std::string fill_pattern = "";
    std::string eeprom_file = "";
    std::string eeprom_save_file = "";
    size_t eeprom_size = 131072; // 24C1024 por defecto

    // Parsear argumentos
    for (int i = 1; i < argc; i++) {
        std::string arg = argv[i];
        if (arg == "--ch341a") run_ch341a = true;
        else if (arg == "--ftdi") run_ftdi = true;
        else if (arg == "--serprog") run_serprog = true;
        else if (arg == "--buspirate") run_buspirate = true;
        else if (arg == "--spidriver") run_spidriver = true;
        else if (arg == "--all") run_all = true;
        else if (arg == "--mx25l128") run_mx25l128 = true;
        else if (arg == "--w25q128") run_w25q128 = true;
        else if (arg == "--flash" && i + 1 < argc) flash_file = argv[++i];
        else if (arg == "--save" && i + 1 < argc) save_file = argv[++i];
        else if (arg == "--fill" && i + 1 < argc) fill_pattern = argv[++i];
        else if (arg == "--eeprom-size" && i + 1 < argc) {
            bool ok = true;
            size_t parsed = parse_eeprom_size_arg(argv[++i], ok);
            if (!ok) {
                std::cerr << "[EEPROM] Tamaño inválido: " << argv[i] << std::endl;
                return 1;
            }
            eeprom_size = parsed;
        }
        else if (arg == "--eeprom-file" && i + 1 < argc) eeprom_file = argv[++i];
        else if (arg == "--eeprom-save" && i + 1 < argc) eeprom_save_file = argv[++i];
        else if (arg == "-h" || arg == "--help") {
            std::cout << "Uso: emulador_flashrom [OPCIONES] [programa args...]\n"
                      << "  --ch341a         Emula programador CH341A USB (SPI + I2C EEPROM 24Cxx)\n"
                      << "  --ftdi           Emula programador FTDI FT232H USB SPI\n"
                      << "  --serprog        Emula Serprog Arduino via PTY\n"
                      << "  --buspirate      Emula Bus Pirate v3 SPI via PTY\n"
                      << "  --spidriver      Emula SPIDriver SPI via PTY\n"
                      << "  --all            Ejecuta todos los emuladores simultáneamente (por defecto)\n"
                      << "  --mx25l128       Emula Macronix MX25L128 de 16 MB (JEDEC C2 20 18)\n"
                      << "  --w25q128        Emula Winbond W25Q128.V de 16 MiB (JEDEC EF 40 18)\n"
                      << "  --flash ARCHIVO  Carga contenido de flash desde ARCHIVO al inicio\n"
                      << "  --save ARCHIVO   Guarda contenido de flash en ARCHIVO al salir\n"
                      << "  --fill PATRON    Rellena flash: empty (0xFF), count (0..255), random\n"
                      << "  --eeprom-size N  Tamaño EEPROM I2C: 24c01..24c1024 o bytes (def. 24c1024)\n"
                      << "  --eeprom-file A  Carga contenido inicial de la EEPROM I2C desde ARCHIVO\n"
                      << "  --eeprom-save A  Guarda contenido de la EEPROM I2C en ARCHIVO\n"
                      << "  Tras --ch341a puede indicarse ./flashrom_local.sh o ./ch341eeprom ...\n"
                      << "  para ejecutarlo como subproceso con el USB emulado (modo auto-contenido).\n";
            return 0;
        }
    }

    // Por defecto si no se especifica modo, ejecutar todos
    if (!run_ch341a && !run_ftdi && !run_serprog && !run_buspirate && !run_spidriver && !run_all) {
        run_all = true;
    }

    if (run_mx25l128 && run_w25q128) {
        std::cerr << "Selecciona solo un modelo de flash." << std::endl;
        return 1;
    }
    // Chip virtual por defecto GD25Q80 (1 MiB).
    size_t flash_size = 1024 * 1024;
    uint8_t flash_manufacturer = 0xC8;
    uint8_t flash_memory_type = 0x40;
    uint8_t flash_capacity = 0x14;
    uint8_t flash_device_id = 0x13;
    if (run_w25q128) {
        flash_size = 16 * 1024 * 1024;
        flash_manufacturer = 0xEF;
        flash_capacity = 0x18;
        flash_device_id = 0x17;
    } else if (run_mx25l128) {
        flash_size = 16 * 1024 * 1024;
        flash_manufacturer = 0xC2;
        flash_memory_type = 0x20;
        flash_capacity = 0x18;
        flash_device_id = 0x18;
    }

    SpiFlashChip flash(flash_size, flash_manufacturer, flash_memory_type,
                       flash_capacity, flash_device_id);

    if (run_w25q128) {
        std::cout << "[FLASH] Chip emulado: Winbond W25Q128.V (16384 kB, JEDEC EF 40 18)"
                  << std::endl;
    } else if (run_mx25l128) {
        std::cout << "[FLASH] Chip emulado: Macronix MX25L128 (16384 kB, JEDEC C2 20 18)"
                  << std::endl;
    } else {
        std::cout << "[FLASH] Chip emulado: GigaDevice GD25Q80 (1024 kB, JEDEC C8 40 14)"
                  << std::endl;
    }

    if (!fill_pattern.empty()) {
        flash.fill(fill_pattern);
    }
    if (!flash_file.empty()) {
        flash.load(flash_file);
    }

    I2cEepromChip eeprom(eeprom_size);
    std::cout << "[EEPROM] Chip I2C emulado: " << eeprom.size() << " bytes, página "
              << (int)eeprom.getPageSize() << ", dirección "
              << (int)eeprom.getAddrSize() << " byte(s)" << std::endl;
    if (!eeprom_file.empty()) {
        eeprom.load(eeprom_file);
    }

    // Escribir el descriptor mock_usb.bin de CH341A (18 bytes) en el directorio de trabajo
    uint8_t ch341a_descriptor[18] = {
        18, 1, 0x10, 0x01, 0xFF, 0x00, 0x00, 64,
        0x86, 0x1a, 0x12, 0x55, 0x00, 0x01,
        1, 2, 0, 1
    };
    FILE* f_desc = fopen("mock_usb.bin", "wb");
    if (f_desc) {
        fwrite(ch341a_descriptor, 1, 18, f_desc);
        fclose(f_desc);
        std::cout << "[CH341A] Descriptor mock_usb.bin creado." << std::endl;
    }

    int flashrom_arg_idx = -1;
    int ch341eeprom_arg_idx = -1;
    for (int i = 1; i < argc; i++) {
        if (flashrom_arg_idx == -1 && strstr(argv[i], "flashrom") != nullptr) {
            flashrom_arg_idx = i;
        }
        if (ch341eeprom_arg_idx == -1 && strstr(argv[i], "ch341eeprom") != nullptr) {
            ch341eeprom_arg_idx = i;
        }
    }

    // Preferimos ch341eeprom si aparece antes que flashrom; ambos usan el mismo
    // socket CH341A y comparten la emulación SPI + EEPROM I2C.
    int ch341a_sub_idx = ch341eeprom_arg_idx;
    bool ch341a_sub_is_eeprom = true;
    if (ch341a_sub_idx == -1 || (flashrom_arg_idx != -1 && flashrom_arg_idx < ch341a_sub_idx)) {
        ch341a_sub_idx = flashrom_arg_idx;
        ch341a_sub_is_eeprom = false;
    }

    if (run_ch341a && ch341a_sub_idx != -1) {
        std::cout << "[CH341A] Modo auto-contenido detectado ("
                  << (ch341a_sub_is_eeprom ? "ch341eeprom" : "flashrom")
                  << "). Lanzando subproceso..." << std::endl;
        int sv[2];
        if (socketpair(AF_UNIX, SOCK_STREAM, 0, sv) < 0) {
            std::cerr << "Error socketpair: " << strerror(errno) << std::endl;
            return 1;
        }

        pid_t pid = fork();
        if (pid == 0) {
            // Proceso hijo (ejecutará flashrom o ch341eeprom)
            close(sv[0]);
            dup2(sv[1], 99); // Duplicar socket a FD 99
            close(sv[1]);

            setenv("ANDROID_USB_FD", "99", 1);

            // Construir argv para execvp
            std::vector<char*> child_argv;
            for (int i = ch341a_sub_idx; i < argc; i++) {
                child_argv.push_back(argv[i]);
            }
            child_argv.push_back(nullptr);

            execvp(child_argv[0], child_argv.data());
            std::cerr << "Error en execvp: " << strerror(errno) << std::endl;
            exit(1);
        } else if (pid > 0) {
            // Proceso padre (corre emulador CH341A)
            close(sv[1]);
            handle_ch341a_client(&flash, &eeprom, sv[0]);
            close(sv[0]);

            int status;
            waitpid(pid, &status, 0);
            std::cout << "[CH341A] Subproceso "
                      << (ch341a_sub_is_eeprom ? "ch341eeprom" : "flashrom")
                      << " finalizado." << std::endl;

            if (!save_file.empty()) {
                flash.save(save_file);
            }
            if (!eeprom_save_file.empty()) {
                eeprom.save(eeprom_save_file);
            }
            if (WIFEXITED(status)) {
                return WEXITSTATUS(status);
            }
            return 1;
        }
    }

    if (run_ftdi && flashrom_arg_idx != -1) {
        std::cout << "[FTDI] Modo auto-contenido detectado. Lanzando subproceso..." << std::endl;
        int sv[2];
        if (socketpair(AF_UNIX, SOCK_STREAM, 0, sv) < 0) {
            std::cerr << "Error socketpair: " << strerror(errno) << std::endl;
            return 1;
        }

        pid_t pid = fork();
        if (pid == 0) {
            // Proceso hijo (ejecutará flashrom con -p ft2232_spi:type=232H)
            close(sv[0]);
            dup2(sv[1], 99); // Duplicar socket a FD 99
            close(sv[1]);

            setenv("ANDROID_USB_FD", "99", 1);

            // Construir argv para execvp
            std::vector<char*> child_argv;
            for (int i = flashrom_arg_idx; i < argc; i++) {
                child_argv.push_back(argv[i]);
            }
            child_argv.push_back(nullptr);

            execvp(child_argv[0], child_argv.data());
            std::cerr << "Error en execvp: " << strerror(errno) << std::endl;
            exit(1);
        } else if (pid > 0) {
            // Proceso padre (corre emulador FTDI)
            close(sv[1]);
            handle_ftdi_client(&flash, sv[0]);
            close(sv[0]);

            int status;
            waitpid(pid, &status, 0);
            std::cout << "[FTDI] Subproceso flashrom finalizado." << std::endl;

            if (!save_file.empty()) {
                flash.save(save_file);
            }
            if (WIFEXITED(status)) {
                return WEXITSTATUS(status);
            }
            return 1;
        }
    }

    // Modo normal de background / hilos
    std::vector<std::thread> threads;

    if (run_all || run_serprog) {
        threads.push_back(std::thread(serprog_thread, &flash, "./serprog_pty"));
    }
    if (run_all || run_buspirate) {
        threads.push_back(std::thread(buspirate_thread, &flash, "./buspirate_pty"));
    }
    if (run_all || run_spidriver) {
        threads.push_back(std::thread(spidriver_thread, &flash, "./spidriver_pty"));
    }
    if (run_all || run_ch341a) {
        threads.push_back(std::thread(ch341a_socket_server, &flash, &eeprom, "./ch341a_socket", eeprom_save_file));
    }
    if (run_all || run_ftdi) {
        threads.push_back(std::thread(ftdi_socket_server, &flash, "./ftdi_socket"));
    }

    std::cout << "Emuladores iniciados. Presiona Ctrl+C para salir." << std::endl;

    for (auto& th : threads) {
        if (th.joinable()) th.join();
    }

    if (!save_file.empty()) {
        flash.save(save_file);
    }

    return 0;
}
