#include <SPI.h>

// serprog status bytes
#define S_ACK 0x06
#define S_NAK 0x15

// Beacon de arranque: solo se mantiene por compatibilidad con versiones
// antiguas de la app (<= 1.9.9). La app nueva usa el handshake HELLO y no
// escanea el flujo de datos SPI en busca de esta secuencia.
#define BEACON_BYTE1 0xAA
#define BEACON_BYTE2 0x55

// Handshake solicitado por la app (>= 1.9.10).
// Respuesta: ACK 'S' 'P' 'R' 'G' version caps xor
#define CMD_HELLO 0xF0
#define FW_VERSION 0x03
#define FW_CAP_SPI 0x01
#define FW_CAP_STARTUP_BEACON 0x02
#define FW_CAP_NO_RUNTIME_BEACON 0x04
#define FW_CAPS (FW_CAP_SPI | FW_CAP_STARTUP_BEACON | FW_CAP_NO_RUNTIME_BEACON)

// Chip-select SPI (Arduino UNO)
#define SPI_CS_PIN 10

// Comando opcional de diagnóstico: vuelca los últimos comandos recibidos
#define CMD_DEBUG_DUMP 0xEE
#define DEBUG_BUF_SIZE 32

byte debugCmdBuffer[DEBUG_BUF_SIZE];
uint8_t debugCmdIndex = 0;

// Q_WRNMAXLEN indica los datos de cada escritura, sin opcode ni dirección.
// Admitir también operaciones directas de hasta una página y 4 bytes de dirección.
const uint8_t MAX_WRITE_DATA = 32;
const uint8_t MAX_READ_DATA = 64;
byte spiRequest[1 + 4 + 256];

void handle_spi_op();
uint32_t read_fixed_size(int n);
void flush_serial_input();

void setup() {
  Serial.begin(115200);
  Serial.setTimeout(100);

  for (int i = 0; i < DEBUG_BUF_SIZE; i++) {
    debugCmdBuffer[i] = 0xFF;
  }

  // CH340/UNO suele reiniciar al abrir puerto: esperar estabilidad
  delay(2000);
  flush_serial_input();

  // Beacon de arranque para apps antiguas (<= 1.9.9). La app nueva lo drena
  // y usa HELLO, de modo que este beacon nunca llega a flashrom.
  Serial.write(BEACON_BYTE1);
  Serial.write(BEACON_BYTE2);
  Serial.flush();

  SPI.begin();
  SPI.setClockDivider(SPI_CLOCK_DIV4); // ~4MHz en UNO
  SPI.setDataMode(SPI_MODE0);
  SPI.setBitOrder(MSBFIRST);

  pinMode(SPI_CS_PIN, OUTPUT);
  digitalWrite(SPI_CS_PIN, HIGH);

  pinMode(LED_BUILTIN, OUTPUT);
  digitalWrite(LED_BUILTIN, LOW);
}

void loop() {
  if (Serial.available() <= 0) {
    return;
  }

  digitalWrite(LED_BUILTIN, HIGH);
  byte cmd = (byte)Serial.read();

  debugCmdBuffer[debugCmdIndex] = cmd;
  debugCmdIndex = (debugCmdIndex + 1) % DEBUG_BUF_SIZE;

  switch (cmd) {
    case 0x00: // NOP
      Serial.write(S_ACK);
      Serial.flush();
      break;

    case CMD_HELLO: { // Handshake solicitado (app >= 1.9.10)
      uint8_t resp[8];
      resp[0] = S_ACK;
      resp[1] = 'S';
      resp[2] = 'P';
      resp[3] = 'R';
      resp[4] = 'G';
      resp[5] = FW_VERSION;
      resp[6] = FW_CAPS;
      resp[7] = resp[1] ^ resp[2] ^ resp[3] ^ resp[4] ^ resp[5] ^ resp[6];
      Serial.write(resp, sizeof(resp));
      Serial.flush();
      break;
    }

    case 0x01: { // Query Interface Version v1.0
      uint8_t resp[3] = {S_ACK, 0x01, 0x00};
      Serial.write(resp, 3);
      Serial.flush();
      break;
    }

    case 0x02: { // Query Command Map (32 bytes)
      byte map[32] = {0};
      map[0] = 0x3F; // 0x00..0x05
      map[1] = 0x01; // 0x08 (0x01 << 0)
      map[2] = 0x0F; // 0x10, 0x11, 0x12, 0x13

      // ACK + 32 bytes del mapa como bloque atómico
      Serial.write(S_ACK);
      Serial.write(map, 32);
      Serial.flush();
      break;
    }

    case 0x03: { // Query Programmer Name (16 bytes)
      static const char name[16] = "arduino";
      Serial.write(S_ACK);
      Serial.write((const uint8_t*)name, 16);
      Serial.flush();
      break;
    }

    case 0x04: { // Query Serial Buffer Size
      uint8_t resp[3] = {S_ACK, 0x40, 0x00}; // LE -> 0x0040 (64 bytes)
      Serial.write(resp, 3);
      Serial.flush();
      break;
    }

    case 0x05: { // Query Supported Bustypes
      uint8_t resp[2] = {S_ACK, 0x08}; // SPI
      Serial.write(resp, 2);
      Serial.flush();
      break;
    }

    // FIX UART OVERRUN: El CH340 tiene un buffer interno muy pequeño (~128 bytes).
    // Al limitar la lectura a 64 bytes (S_CMD_Q_RDNMAXLEN) obligamos a flashrom
    // a pedir los datos en trozos pequeños. De lo contrario, pediría 1MB de golpe,
    // el Arduino lo enviaría continuo, y si el host (Android) tarda unos ms en leer
    // el USB, el CH340 se desbordaría y tiraría los bytes, corrompiendo la comunicación.
    case 0x08: { // Query Maximum Write Length
      uint8_t resp[4] = {S_ACK, MAX_WRITE_DATA, 0x00, 0x00}; // Límite de 32 bytes
      Serial.write(resp, 4);
      Serial.flush();
      break;
    }

    case 0x11: { // Query Maximum Read Length
      uint8_t resp[4] = {S_ACK, MAX_READ_DATA, 0x00, 0x00}; // Límite de 64 bytes
      Serial.write(resp, 4);
      Serial.flush();
      break;
    }

    case 0x10: // SYNCNOP: NAK + ACK
      // No vaciar el UART aquí: flashrom puede haber enviado el siguiente
      // comando en el mismo paquete USB-serial. Descartarlo desincroniza el
      // flujo y hace que la respuesta siguiente parezca corrupta.
      {
        uint8_t resp[2] = {S_NAK, S_ACK};
        Serial.write(resp, 2);
        Serial.flush();
      }
      break;

    case 0x12: { // Set bus type
      uint32_t bt = read_fixed_size(1);
      if (bt == 0x08) {
        Serial.write(S_ACK); // SPI soportado
      } else {
        Serial.write(S_NAK);
      }
      Serial.flush();
      break;
    }

    case 0x13: // SPI operation
      handle_spi_op();
      break;

    case CMD_DEBUG_DUMP: {
      // Formato: DD + 32 bytes + CC
      Serial.write(0xDD);
      Serial.write(debugCmdBuffer, DEBUG_BUF_SIZE);
      Serial.write(0xCC);
      Serial.flush();
      break;
    }

    default:
      Serial.write(S_NAK);
      Serial.flush();
      break;
  }

  digitalWrite(LED_BUILTIN, LOW);
}

void reject_spi_op() {
  // Una trama incompleta no debe activar CS ni dejar datos para otra orden.
  flush_serial_input();
  Serial.write(S_NAK);
  Serial.flush();
}

void handle_spi_op() {
  const uint32_t slen = read_fixed_size(3);
  if (slen == 0xFFFFFFFF) {
    reject_spi_op();
    return;
  }
  const uint32_t rlen = read_fixed_size(3);
  if (slen > sizeof(spiRequest) || rlen == 0xFFFFFFFF) {
    reject_spi_op();
    return;
  }

  // Con CS bajo, un corte a mitad de Page Program podría grabar solo el
  // prefijo recibido al subir CS. Recibir primero toda la trama en RAM.
  for (uint16_t i = 0; i < slen; ++i) {
    uint32_t value = read_fixed_size(1);
    if (value == 0xFFFFFFFF) {
      reject_spi_op();
      return;
    }
    spiRequest[i] = (byte)value;
  }

  digitalWrite(SPI_CS_PIN, LOW);
  for (uint16_t i = 0; i < slen; ++i) {
    SPI.transfer(spiRequest[i]);
  }

  // El ACK precede a los datos. Reutilizar el búfer para la respuesta
  // y cerrar la transacción antes de confirmar una escritura al host.
  uint32_t remaining = rlen;
  uint8_t used = 1;
  spiRequest[0] = S_ACK;
  while (remaining > 0) {
    spiRequest[used++] = SPI.transfer(0x00);
    --remaining;
    // Conservar bloques de 32 bytes para el enlace CH340.
    if (used == 32 && remaining > 0) {
      Serial.write(spiRequest, used);
      Serial.flush();
      used = 0;
    }
  }
  digitalWrite(SPI_CS_PIN, HIGH);
  Serial.write(spiRequest, used);
  Serial.flush();
}

uint32_t read_fixed_size(int n) {
  uint32_t val = 0;
  for (int i = 0; i < n; i++) {
    unsigned long start = millis();
    while (Serial.available() == 0) {
      if (millis() - start > 1000) {
        return 0xFFFFFFFF;
      }
    }
    val |= ((uint32_t)(uint8_t)Serial.read()) << (i * 8);
  }
  return val;
}

void flush_serial_input() {
  delay(10);
  while (Serial.available() > 0) {
    (void)Serial.read();
  }
}
