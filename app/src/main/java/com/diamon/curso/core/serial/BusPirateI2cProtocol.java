package com.diamon.curso.core.serial;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Adaptador de protocolo binario I2C para Bus Pirate v3/v4.
 *
 * <p>Valida explícitamente el modo binario {@code BBIO1} y el submodo
 * {@code I2C1} antes de realizar transferencias (START, dirección,
 * lectura/escritura con comprobación ACK/NACK, STOP) y garantiza la vuelta
 * limpia a {@code BBIO1} / modo SPI ({@code 0x01}) al finalizar.</p>
 */
public final class BusPirateI2cProtocol {

    public static final int CMD_RESET_BBIO = 0x00;
    public static final int CMD_ENTER_SPI = 0x01;
    public static final int CMD_ENTER_I2C = 0x02;
    public static final int CMD_I2C_START = 0x02;
    public static final int CMD_I2C_STOP = 0x03;
    public static final int CMD_I2C_READ_BYTE = 0x04;
    public static final int CMD_I2C_ACK = 0x06;
    public static final int CMD_I2C_NACK = 0x07;
    public static final int CMD_I2C_WRITE_BULK_BASE = 0x10; // 0x10 + (len - 1), len in 1..16
    public static final int CMD_I2C_PERIPH_POWER_PULLUPS = 0x4C; // Power + Pullups ON
    public static final int CMD_I2C_SPEED_100KHZ = 0x62;
    public static final int RESP_OK = 0x01;
    public static final int I2C_ACK = 0x00;

    private BusPirateI2cProtocol() {
    }

    /** Entra en modo binario BBIO1 y verifica la firma exacta. */
    public static String enterBitbangMode(InputStream in, OutputStream out) throws IOException {
        for (int i = 0; i < 20; i++) {
            out.write(CMD_RESET_BBIO);
        }
        out.flush();
        byte[] resp = readExact(in, 5);
        String sig = new String(resp, StandardCharsets.US_ASCII);
        if (!"BBIO1".equals(sig)) {
            throw new IOException("Bus Pirate BBIO1 signature not detected (got '" + sig + "')");
        }
        return sig;
    }

    /** Desde BBIO1, entra en modo binario I2C1, habilita alimentación/pullups y 100 kHz. */
    public static String enterI2cMode(InputStream in, OutputStream out) throws IOException {
        out.write(CMD_ENTER_I2C);
        out.flush();
        byte[] resp = readExact(in, 4);
        String sig = new String(resp, StandardCharsets.US_ASCII);
        if (!"I2C1".equals(sig)) {
            throw new IOException("Bus Pirate I2C1 mode rejected (got '" + sig + "')");
        }
        sendExpectOk(in, out, CMD_I2C_SPEED_100KHZ);
        sendExpectOk(in, out, CMD_I2C_PERIPH_POWER_PULLUPS);
        return sig;
    }

    /** Lee un bloque de EEPROM I2C verificando ACK en dirección y dirección interna. */
    public static byte[] readEepromBlock(InputStream in, OutputStream out,
                                         int addr7, int addrBytes, int internalAddr, int length) throws IOException {
        if (length <= 0) {
            throw new IllegalArgumentException("Invalid read length: " + length);
        }
        sendExpectOk(in, out, CMD_I2C_START);
        int waddr = (addr7 & 0x7F) << 1;
        int raddr = waddr | 1;
        byte[] addrPacket = (addrBytes == 2)
                ? new byte[]{(byte) waddr, (byte) ((internalAddr >> 8) & 0xFF), (byte) (internalAddr & 0xFF)}
                : new byte[]{(byte) waddr, (byte) (internalAddr & 0xFF)};
        if (!writeBytesCheckAck(in, out, addrPacket)) {
            sendExpectOk(in, out, CMD_I2C_STOP);
            throw new IOException("Bus Pirate I2C NACK on device/memory address 0x" + Integer.toHexString(addr7));
        }

        // Repeated START + dirección de lectura
        sendExpectOk(in, out, CMD_I2C_START);
        if (!writeBytesCheckAck(in, out, new byte[]{(byte) raddr})) {
            sendExpectOk(in, out, CMD_I2C_STOP);
            throw new IOException("Bus Pirate I2C NACK on read address");
        }

        byte[] result = new byte[length];
        for (int i = 0; i < length; i++) {
            out.write(CMD_I2C_READ_BYTE);
            out.flush();
            int b = in.read();
            if (b < 0) throw new IOException("EOF reading I2C byte");
            result[i] = (byte) b;
            sendExpectOk(in, out, (i + 1 < length) ? CMD_I2C_ACK : CMD_I2C_NACK);
        }
        sendExpectOk(in, out, CMD_I2C_STOP);
        return result;
    }

    /** Sale limpiamente de I2C1 a BBIO1 y opcionalmente retorna al modo SPI1. */
    public static String returnToBbioAndSpi(InputStream in, OutputStream out, boolean enterSpi) throws IOException {
        out.write(CMD_RESET_BBIO);
        out.flush();
        String bbio = new String(readExact(in, 5), StandardCharsets.US_ASCII);
        if (!"BBIO1".equals(bbio)) {
            throw new IOException("Failed returning Bus Pirate to BBIO1 (got '" + bbio + "')");
        }
        if (!enterSpi) {
            return bbio;
        }
        out.write(CMD_ENTER_SPI);
        out.flush();
        String spi = new String(readExact(in, 4), StandardCharsets.US_ASCII);
        if (!"SPI1".equals(spi)) {
            throw new IOException("Failed returning Bus Pirate to SPI1 (got '" + spi + "')");
        }
        return spi;
    }

    private static boolean writeBytesCheckAck(InputStream in, OutputStream out, byte[] bytes) throws IOException {
        if (bytes.length == 0 || bytes.length > 16) {
            throw new IllegalArgumentException("Bulk write supports 1..16 bytes");
        }
        out.write(CMD_I2C_WRITE_BULK_BASE + (bytes.length - 1));
        out.write(bytes);
        out.flush();
        int ok = in.read();
        if (ok != RESP_OK) {
            throw new IOException("Bus Pirate bulk write command failed (code=" + ok + ")");
        }
        byte[] acks = readExact(in, bytes.length);
        for (byte ack : acks) {
            if ((ack & 0xFF) != I2C_ACK) {
                return false;
            }
        }
        return true;
    }

    private static void sendExpectOk(InputStream in, OutputStream out, int cmd) throws IOException {
        out.write(cmd);
        out.flush();
        int r = in.read();
        if (r != RESP_OK) {
            throw new IOException("Bus Pirate command 0x" + Integer.toHexString(cmd)
                    + " failed (resp=" + r + ")");
        }
    }

    private static byte[] readExact(InputStream in, int count) throws IOException {
        byte[] buf = new byte[count];
        int pos = 0;
        while (pos < count) {
            int r = in.read(buf, pos, count - pos);
            if (r < 0) throw new IOException("EOF reading Bus Pirate response");
            pos += r;
        }
        return buf;
    }
}
