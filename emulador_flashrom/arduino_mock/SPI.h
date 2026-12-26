// Solo para la prueba local del sketch. Arduino CLI usa la biblioteca SPI del core.
#pragma once

#include <cassert>
#include <cstdint>
#include <deque>
#include <vector>

using byte = uint8_t;
enum { LOW = 0, HIGH = 1, OUTPUT = 1, LED_BUILTIN = 13, SPI_CLOCK_DIV4 = 4, SPI_MODE0 = 0, MSBFIRST = 1 };

static unsigned long ticks;
inline unsigned long millis() { return ++ticks; }
inline void delay(unsigned long ms) { ticks += ms; }
inline void pinMode(int, int) {}

static struct {
    bool selected = false;
    unsigned transactions = 0;
    std::vector<byte> sent;
    void begin() {}
    void setClockDivider(int) {}
    void setDataMode(int) {}
    void setBitOrder(int) {}
    byte transfer(byte value) {
        assert(selected);
        sent.push_back(value);
        return static_cast<byte>(sent.size());
    }
} SPI;

inline void digitalWrite(int pin, int level) {
    if (pin == 10) {
        SPI.selected = level == LOW;
        if (SPI.selected) ++SPI.transactions;
    }
}

static struct {
    std::deque<byte> input;
    std::vector<byte> output;
    void begin(int baud) { assert(baud == 115200); }
    void setTimeout(int) {}
    void flush() {}
    int available() { return input.size(); }
    byte read() {
        assert(!input.empty());
        byte value = input.front();
        input.pop_front();
        return value;
    }
    void write(byte value) { write(&value, 1); }
    void write(const byte* data, size_t length) {
        // No confirmar la escritura hasta que CS vuelva a subir.
        if (length == 1 && data[0] == 0x06) assert(!SPI.selected);
        output.insert(output.end(), data, data + length);
    }
} Serial;
