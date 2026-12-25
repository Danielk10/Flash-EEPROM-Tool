package com.diamon.curso.core.serial;

import com.diamon.curso.core.CapabilityRegistry;
import com.diamon.curso.core.OperationCoordinator;
import com.diamon.curso.core.OperationRequest;
import com.diamon.curso.core.OperationType;
import com.diamon.curso.core.catalog.ChipCatalog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;

/** Un único recorrido por bancos para los dos adaptadores serie I²C. */
public final class SerialEepromReader {
    private SerialEepromReader() {}

    public static void run(OperationCoordinator.ActiveSession session, InputStream in, OutputStream out,
                           File destination) throws IOException {
        OperationRequest request = session.request;
        boolean arduino = CapabilityRegistry.ENGINE_ARDUINO_I2C.equals(request.engineId);
        boolean pirate = CapabilityRegistry.ENGINE_BUSPIRATE_I2C.equals(request.engineId);
        if (!arduino && !pirate) throw new IOException(request.engineId);
        checkActive(session);
        int chunk = 32;
        if (pirate) BusPirateI2cProtocol.enterBitbangMode(in, out);
        try {
            if (arduino) {
                ArduinoI2cProtocol.HelloInfo info = ArduinoI2cProtocol.handshake(in, out);
                chunk = Math.min(ArduinoI2cProtocol.MAX_CHUNK, info.maxChunk);
            } else {
                BusPirateI2cProtocol.enterI2cMode(in, out);
            }
            checkActive(session);
            if (request.operationType == OperationType.PROBE) return;
            ChipCatalog.ChipProfile chip = request.chipProfile;
            if (request.operationType != OperationType.READ || destination == null || chip == null
                    || chip.capacityBytes <= 0 || chip.bankBytes <= 0 || chunk <= 0) {
                throw new IOException(request.operationType.name());
            }
            File pending = File.createTempFile("i2c-", ".part", destination.getParentFile());
            try {
                try (OutputStream file = new FileOutputStream(pending)) {
                    long pos = 0;
                    while (pos < chip.capacityBytes) {
                        checkActive(session);
                        int addr = chip.computeI2cAddress7(pos, chip.baseAddress7);
                        int offset = (int) (pos % chip.bankBytes);
                        int len = (int) Math.min(chunk, Math.min(chip.capacityBytes - pos, chip.bankBytes - offset));
                        byte[] data = arduino
                                ? ArduinoI2cProtocol.readBlock(in, out, addr, chip.addressBytes, offset, len)
                                : BusPirateI2cProtocol.readEepromBlock(in, out, addr, chip.addressBytes, offset, len);
                        if (data.length != len) throw new IOException(request.engineId);
                        file.write(data);
                        pos += len;
                        OperationCoordinator.getInstance().publishProgress(new OperationCoordinator.ProgressEvent(
                                "read", pos, chip.capacityBytes, "PROGRESS"));
                    }
                }
                checkActive(session);
                if (destination.exists() || !pending.renameTo(destination)) throw new IOException(destination.getName());
            } finally {
                pending.delete();
            }
        } finally {
            if (pirate) {
                try {
                    BusPirateI2cProtocol.returnToBbioAndSpi(in, out, true);
                } catch (IOException ignored) {
                    // El dispositivo puede haberse desconectado durante la lectura.
                }
            }
        }
    }

    private static void checkActive(OperationCoordinator.ActiveSession session) throws InterruptedIOException {
        if (session.cancelRequested || session.disconnectedDuringOp
                || !OperationCoordinator.getInstance().isUsbSessionStillValid(session.request)) {
            throw new InterruptedIOException();
        }
    }
}
