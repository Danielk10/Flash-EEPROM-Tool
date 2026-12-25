package com.diamon.curso.core.serial;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;

/**
 * Protocolo serie versionado e independiente para EEPROM I2C 24Cxx / 24LC1025
 * sobre Arduino ({@code assets/i2c_eeprom_arduino.ino}).
 *
 * <p>Trama con verificación de integridad CRC-8 (polinomio 0x07), detección de
 * paquetes cortados, chip ausente (NACK) y reinicio del microcontrolador.</p>
 */
public final class ArduinoI2cProtocol {

    public static final int REQ_MAGIC = 0xA5;
    public static final int RESP_MAGIC = 0x5A;
    public static final int PROTO_VERSION = 0x01;
    public static final int MAX_CHUNK = 32;

    public static final int CMD_HELLO = 0x01;
    public static final int CMD_PING_ADDR = 0x02;
    public static final int CMD_READ_BLOCK = 0x03;
    public static final int CMD_WRITE_BLOCK = 0x04;

    public static final int ST_OK = 0x00;
    public static final int ST_BAD_CRC = 0x01;
    public static final int ST_NACK_ADDR = 0x02;
    public static final int ST_NACK_DATA = 0x03;
    public static final int ST_BAD_LEN = 0x04;
    public static final int ST_TIMEOUT = 0x05;
    public static final int ST_UNKNOWN_CMD = 0x06;

    public static final class HelloInfo {
        public final int version;
        public final int maxChunk;
        public final int capabilities;

        public HelloInfo(int version, int maxChunk, int capabilities) {
            this.version = version;
            this.maxChunk = maxChunk;
            this.capabilities = capabilities;
        }
    }

    public static final class Response {
        public final int status;
        public final byte[] payload;

        public Response(int status, byte[] payload) {
            this.status = status;
            this.payload = payload != null ? payload : new byte[0];
        }
    }

    private ArduinoI2cProtocol() {
    }

    public static int crc8(byte[] data, int offset, int length) {
        int crc = 0;
        for (int i = offset; i < offset + length; i++) {
            crc ^= (data[i] & 0xFF);
            for (int bit = 0; bit < 8; bit++) {
                if ((crc & 0x80) != 0) {
                    crc = ((crc << 1) ^ 0x07) & 0xFF;
                } else {
                    crc = (crc << 1) & 0xFF;
                }
            }
        }
        return crc;
    }

    public static byte[] encodeRequest(int cmd, byte[] payload) {
        int len = payload != null ? payload.length : 0;
        byte[] frame = new byte[5 + len];
        frame[0] = (byte) REQ_MAGIC;
        frame[1] = (byte) (cmd & 0xFF);
        frame[2] = (byte) (len & 0xFF);
        frame[3] = (byte) ((len >> 8) & 0xFF);
        if (len > 0) {
            System.arraycopy(payload, 0, frame, 4, len);
        }
        frame[4 + len] = (byte) crc8(frame, 1, 3 + len);
        return frame;
    }

    public static byte[] encodeResponse(int status, byte[] payload) {
        int len = payload != null ? payload.length : 0;
        byte[] frame = new byte[5 + len];
        frame[0] = (byte) RESP_MAGIC;
        frame[1] = (byte) (status & 0xFF);
        frame[2] = (byte) (len & 0xFF);
        frame[3] = (byte) ((len >> 8) & 0xFF);
        if (len > 0) {
            System.arraycopy(payload, 0, frame, 4, len);
        }
        frame[4 + len] = (byte) crc8(frame, 1, 3 + len);
        return frame;
    }

    public static Response readResponse(InputStream in) throws IOException {
        int magic = in.read();
        if (magic < 0) {
            throw new IOException("Truncated response: EOF before magic byte");
        }
        if ((magic & 0xFF) != RESP_MAGIC) {
            throw new IOException("Unexpected response magic: 0x" + Integer.toHexString(magic & 0xFF));
        }
        byte[] hdr = readExact(in, 3);
        int status = hdr[0] & 0xFF;
        int len = (hdr[1] & 0xFF) | ((hdr[2] & 0xFF) << 8);
        if (len > 64) {
            throw new IOException("Response payload exceeds protocol limit: " + len);
        }
        byte[] payload = len > 0 ? readExact(in, len) : new byte[0];
        byte[] crcArr = readExact(in, 1);
        int rxCrc = crcArr[0] & 0xFF;

        byte[] crcBuf = new byte[3 + len];
        System.arraycopy(hdr, 0, crcBuf, 0, 3);
        if (len > 0) {
            System.arraycopy(payload, 0, crcBuf, 3, len);
        }
        int expectedCrc = crc8(crcBuf, 0, crcBuf.length);
        if (rxCrc != expectedCrc) {
            throw new IOException("CRC mismatch: got 0x" + Integer.toHexString(rxCrc)
                    + ", expected 0x" + Integer.toHexString(expectedCrc));
        }
        return new Response(status, payload);
    }

    public static HelloInfo handshake(InputStream in, OutputStream out) throws IOException {
        out.write(encodeRequest(CMD_HELLO, null));
        out.flush();
        Response resp = readResponse(in);
        if (resp.status != ST_OK || resp.payload.length < 7
                || resp.payload[0] != 'I' || resp.payload[1] != '2'
                || resp.payload[2] != 'C' || resp.payload[3] != 'E') {
            throw new IOException("Arduino I2C EEPROM firmware not detected (status=" + resp.status + ")");
        }
        return new HelloInfo(resp.payload[4] & 0xFF, resp.payload[5] & 0xFF, resp.payload[6] & 0xFF);
    }

    public static boolean pingAddress(InputStream in, OutputStream out, int addr7) throws IOException {
        out.write(encodeRequest(CMD_PING_ADDR, new byte[]{(byte) (addr7 & 0x7F)}));
        out.flush();
        Response resp = readResponse(in);
        return resp.status == ST_OK;
    }

    public static byte[] readBlock(InputStream in, OutputStream out,
                                   int addr7, int addrBytes, int internalAddr, int len) throws IOException {
        if (len <= 0 || len > MAX_CHUNK) {
            throw new IllegalArgumentException("Chunk length out of range: " + len);
        }
        byte[] payload = new byte[]{
                (byte) (addr7 & 0x7F),
                (byte) (addrBytes & 0xFF),
                (byte) ((internalAddr >> 8) & 0xFF),
                (byte) (internalAddr & 0xFF),
                (byte) (len & 0xFF)
        };
        out.write(encodeRequest(CMD_READ_BLOCK, payload));
        out.flush();
        Response resp = readResponse(in);
        if (resp.status != ST_OK || resp.payload.length != len) {
            throw new IOException("I2C read failed (status=" + resp.status + ", bytes=" + resp.payload.length + ")");
        }
        return Arrays.copyOf(resp.payload, resp.payload.length);
    }

    public static void writeBlock(InputStream in, OutputStream out,
                                  int addr7, int addrBytes, int internalAddr,
                                  byte[] data, int off, int len) throws IOException {
        if (len <= 0 || len > MAX_CHUNK) {
            throw new IllegalArgumentException("Chunk length out of range: " + len);
        }
        byte[] payload = new byte[4 + len];
        payload[0] = (byte) (addr7 & 0x7F);
        payload[1] = (byte) (addrBytes & 0xFF);
        payload[2] = (byte) ((internalAddr >> 8) & 0xFF);
        payload[3] = (byte) (internalAddr & 0xFF);
        System.arraycopy(data, off, payload, 4, len);
        out.write(encodeRequest(CMD_WRITE_BLOCK, payload));
        out.flush();
        Response resp = readResponse(in);
        if (resp.status != ST_OK) {
            throw new IOException("I2C write failed (status=" + resp.status + ")");
        }
    }

    private static byte[] readExact(InputStream in, int count) throws IOException {
        byte[] buf = new byte[count];
        int pos = 0;
        while (pos < count) {
            int r = in.read(buf, pos, count - pos);
            if (r < 0) {
                throw new IOException("Truncated packet: expected " + count + " bytes, got " + pos);
            }
            pos += r;
        }
        return buf;
    }
}
