// Compila el sketch real con una UART y un bus SPI simulados.
#include <cstddef>
#include <iostream>
#include "../serprog_arduino_uno_ch340g.ino"

using Bytes = std::vector<byte>;

static Bytes run(const Bytes& frame) {
    Serial.input.assign(frame.begin(), frame.end());
    Serial.output.clear();
    SPI.transactions = 0;
    SPI.sent.clear();
    while (Serial.available()) loop();
    assert(!SPI.selected);
    return Serial.output;
}

int main() {
    setup();
    assert(Serial.output == Bytes({0xAA, 0x55}));
    assert(run({0xF0}) == Bytes({6, 'S','P','R','G', 3, 7, 'S'^'P'^'R'^'G'^3^7}));
    assert(run({0x10, 0x00}) == Bytes({0x15, 6, 6}));
    assert(run({0x08}) == Bytes({6, 32, 0, 0}));
    assert(run({0x11}) == Bytes({6, 64, 0, 0}));

    // Page Program con dirección de tres bytes y 32 bytes de datos.
    Bytes frame = {0x13, 36, 0, 0, 0, 0, 0, 0x02, 0, 0, 0};
    for (byte i = 0; i < 32; ++i) frame.push_back(i);
    for (size_t n = 1; n < frame.size(); ++n) {
        assert(run(Bytes(frame.begin(), frame.begin() + n)) == Bytes({0x15}));
        assert(SPI.transactions == 0 && SPI.sent.empty());
    }
    assert(run(frame) == Bytes({6}));
    assert(SPI.transactions == 1 && SPI.sent == Bytes(frame.begin() + 7, frame.end()));

    // Desbordamiento de la solicitud, longitudes de 24 bits y siguiente orden.
    assert(run({0x13, 6, 1, 0, 0, 0, 0}) == Bytes({0x15}));
    assert(SPI.transactions == 0);
    assert(run({0x00}) == Bytes({6}));
    Bytes response = {6};
    for (byte i = 5; i <= 68; ++i) response.push_back(i);
    assert(run({0x13, 4, 0, 0, 64, 0, 0, 3, 0, 0, 0}) == response);
    assert(SPI.transactions == 1 && SPI.sent.size() == 68);
    std::cout << "Serprog UNO OK · HELLO, SYNCNOP, 42 cortes, escritura, límites y lectura\n";
}
