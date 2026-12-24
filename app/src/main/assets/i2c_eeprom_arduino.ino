/*
 * i2c_eeprom_arduino.ino — Firmware dedicado de EEPROM I2C 24Cxx / 24LC1025
 * para Flash SPI Tool v2.0.0 (independiente de serprog_arduino.ino).
 *
 * Conexiones en Arduino UNO / Nano (5V o 3.3V según ficha de la EEPROM):
 *   A4 (SDA) -> Pin 5 (SDA) de la EEPROM + resistencia pull-up 4.7k a VCC
 *   A5 (SCL) -> Pin 6 (SCL) de la EEPROM + resistencia pull-up 4.7k a VCC
 *   GND      -> Pin 4 (GND) y Pin 7 (WP) para permitir escritura
 *   VCC      -> Pin 8 (VCC)
 *
 * Protocolo binario versionado con CRC-8 (polinomio 0x07):
 *   Solicitud: [0xA5] [CMD] [LEN_LO] [LEN_HI] [PAYLOAD...] [CRC8]
 *   Respuesta: [0x5A] [STATUS] [LEN_LO] [LEN_HI] [PAYLOAD...] [CRC8]
 *   CRC8 cubre: CMD/STATUS + LEN_LO + LEN_HI + PAYLOAD.
 */
#include <Wire.h>

#define FRAME_REQ_MAGIC  0xA5
#define FRAME_RESP_MAGIC 0x5A
#define PROTO_VERSION    0x01
#define MAX_CHUNK        32

#define CMD_HELLO        0x01
#define CMD_PING_ADDR    0x02
#define CMD_READ_BLOCK   0x03
#define CMD_WRITE_BLOCK  0x04

#define ST_OK            0x00
#define ST_BAD_CRC       0x01
#define ST_NACK_ADDR     0x02
#define ST_NACK_DATA     0x03
#define ST_BAD_LEN       0x04
#define ST_TIMEOUT       0x05
#define ST_UNKNOWN_CMD   0x06

static uint8_t crc8_update(uint8_t crc, uint8_t data) {
  crc ^= data;
  for (uint8_t i = 0; i < 8; i++) {
    crc = (crc & 0x80) ? (uint8_t)((crc << 1) ^ 0x07) : (uint8_t)(crc << 1);
  }
  return crc;
}

static bool read_byte_timeout(uint8_t *out, uint16_t timeout_ms) {
  unsigned long start = millis();
  while (Serial.available() == 0) {
    if ((millis() - start) >= timeout_ms) return false;
  }
  *out = (uint8_t)Serial.read();
  return true;
}

static void send_response(uint8_t status, const uint8_t *payload, uint16_t len) {
  uint8_t lo = (uint8_t)(len & 0xFF);
  uint8_t hi = (uint8_t)((len >> 8) & 0xFF);
  uint8_t crc = 0;
  crc = crc8_update(crc, status);
  crc = crc8_update(crc, lo);
  crc = crc8_update(crc, hi);
  for (uint16_t i = 0; i < len; i++) {
    crc = crc8_update(crc, payload[i]);
  }
  Serial.write(FRAME_RESP_MAGIC);
  Serial.write(status);
  Serial.write(lo);
  Serial.write(hi);
  if (len > 0 && payload != NULL) {
    Serial.write(payload, len);
  }
  Serial.write(crc);
  Serial.flush();
}

void setup() {
  Serial.begin(115200);
  Wire.begin();
  Wire.setClock(100000);
  pinMode(LED_BUILTIN, OUTPUT);
  digitalWrite(LED_BUILTIN, LOW);
}

void loop() {
  if (Serial.available() <= 0) return;
  uint8_t magic = (uint8_t)Serial.read();
  if (magic != FRAME_REQ_MAGIC) return;

  uint8_t cmd = 0, lo = 0, hi = 0;
  if (!read_byte_timeout(&cmd, 200) || !read_byte_timeout(&lo, 200) || !read_byte_timeout(&hi, 200)) {
    send_response(ST_TIMEOUT, NULL, 0);
    return;
  }
  uint16_t len = (uint16_t)lo | ((uint16_t)hi << 8);
  if (len > (4 + MAX_CHUNK)) {
    send_response(ST_BAD_LEN, NULL, 0);
    return;
  }

  uint8_t payload[4 + MAX_CHUNK];
  uint8_t calc_crc = 0;
  calc_crc = crc8_update(calc_crc, cmd);
  calc_crc = crc8_update(calc_crc, lo);
  calc_crc = crc8_update(calc_crc, hi);
  for (uint16_t i = 0; i < len; i++) {
    if (!read_byte_timeout(&payload[i], 200)) {
      send_response(ST_TIMEOUT, NULL, 0);
      return;
    }
    calc_crc = crc8_update(calc_crc, payload[i]);
  }
  uint8_t rx_crc = 0;
  if (!read_byte_timeout(&rx_crc, 200)) {
    send_response(ST_TIMEOUT, NULL, 0);
    return;
  }
  if (rx_crc != calc_crc) {
    send_response(ST_BAD_CRC, NULL, 0);
    return;
  }

  digitalWrite(LED_BUILTIN, HIGH);

  switch (cmd) {
    case CMD_HELLO: {
      // 'I','2','C','E', version, max_chunk, caps(read|write|ping)
      uint8_t resp[7] = { 'I', '2', 'C', 'E', PROTO_VERSION, MAX_CHUNK, 0x07 };
      send_response(ST_OK, resp, sizeof(resp));
      break;
    }

    case CMD_PING_ADDR: {
      if (len != 1) { send_response(ST_BAD_LEN, NULL, 0); break; }
      Wire.beginTransmission(payload[0] & 0x7F);
      uint8_t err = Wire.endTransmission();
      send_response(err == 0 ? ST_OK : ST_NACK_ADDR, &err, 1);
      break;
    }

    case CMD_READ_BLOCK: {
      // payload: [addr7, addr_bytes(1|2), mem_hi, mem_lo, read_len]
      if (len != 5 || payload[4] == 0 || payload[4] > MAX_CHUNK) {
        send_response(ST_BAD_LEN, NULL, 0);
        break;
      }
      uint8_t addr7 = payload[0] & 0x7F;
      uint8_t addr_bytes = payload[1];
      uint8_t read_len = payload[4];
      Wire.beginTransmission(addr7);
      if (addr_bytes == 2) Wire.write(payload[2]);
      Wire.write(payload[3]);
      uint8_t err = Wire.endTransmission(false);
      if (err != 0) {
        send_response(ST_NACK_ADDR, &err, 1);
        break;
      }
      uint8_t got = Wire.requestFrom(addr7, read_len);
      if (got != read_len) {
        send_response(ST_NACK_DATA, &got, 1);
        break;
      }
      uint8_t data[MAX_CHUNK];
      for (uint8_t i = 0; i < read_len; i++) {
        data[i] = (uint8_t)Wire.read();
      }
      send_response(ST_OK, data, read_len);
      break;
    }

    case CMD_WRITE_BLOCK: {
      // payload: [addr7, addr_bytes(1|2), mem_hi, mem_lo, data...]
      if (len < 5 || (len - 4) > MAX_CHUNK) {
        send_response(ST_BAD_LEN, NULL, 0);
        break;
      }
      uint8_t addr7 = payload[0] & 0x7F;
      uint8_t addr_bytes = payload[1];
      uint16_t dlen = len - 4;
      Wire.beginTransmission(addr7);
      if (addr_bytes == 2) Wire.write(payload[2]);
      Wire.write(payload[3]);
      Wire.write(&payload[4], dlen);
      uint8_t err = Wire.endTransmission(true);
      if (err != 0) {
        send_response(err == 2 ? ST_NACK_ADDR : ST_NACK_DATA, &err, 1);
        break;
      }
      // ACK polling del ciclo de escritura (máx. 20 ms)
      bool ready = false;
      for (uint8_t t = 0; t < 20; t++) {
        delay(1);
        Wire.beginTransmission(addr7);
        if (Wire.endTransmission() == 0) {
          ready = true;
          break;
        }
      }
      send_response(ready ? ST_OK : ST_TIMEOUT, NULL, 0);
      break;
    }

    default:
      send_response(ST_UNKNOWN_CMD, NULL, 0);
      break;
  }

  digitalWrite(LED_BUILTIN, LOW);
}
