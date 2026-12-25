package com.diamon.curso.core;

import com.diamon.curso.core.backend.AvrdudeBackend;
import com.diamon.curso.core.backend.Eeprom24Backend;
import com.diamon.curso.core.backend.EspFlasherBackend;
import com.diamon.curso.core.serial.ArduinoI2cProtocol;
import com.diamon.curso.core.serial.BusPirateI2cProtocol;
import com.diamon.curso.core.serial.FirmwareAssistant;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AvrdudeEspAndProtocolsTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void avrdudeBackendSeparatesFlashAndEepromAndBlocksFuses() throws Exception {
        AvrdudeBackend backend = new AvrdudeBackend();
        File conf = tmp.newFile("avrdude.conf");
        File img = tmp.newFile("fw.bin");

        OperationRequest eepromWrite = new OperationRequest.Builder(CapabilityRegistry.ENGINE_AVRDUDE, OperationType.WRITE)
                .programmerSpec("usbasp")
                .chipName("m328p")
                .regionName("eeprom")
                .targetFile(img)
                .build();
        assertNull(backend.validate(eepromWrite));
        List<String> args = AvrdudeBackend.buildArgs(eepromWrite, conf, null);
        assertTrue("EEPROM write must pass -D to avoid erasing Flash", args.contains("-D"));
        assertTrue(args.contains("eeprom:w:" + img.getAbsolutePath() + ":r"));

        // Fusibles bloqueados
        OperationRequest fuseWrite = new OperationRequest.Builder(CapabilityRegistry.ENGINE_AVRDUDE, OperationType.WRITE)
                .programmerSpec("usbasp")
                .chipName("m328p")
                .regionName("hfuse")
                .targetFile(img)
                .build();
        assertNotNull(backend.validate(fuseWrite));
        assertNotNull(AvrdudeBackend.validateCustomArgs(Arrays.asList("-c", "usbasp", "-U", "lfuse:w:0xFF:m")));
        assertNotNull(AvrdudeBackend.validateCustomArgs(Arrays.asList("-C", "/sdcard/custom.conf")));

        assertEquals("1e950f", AvrdudeBackend.parseDeviceSignature("avrdude: Device signature = 0x1e950f (probably m328p)"));
    }

    @Test
    public void espFlasherValidatesAlignmentOverlapsAndCapacity() throws Exception {
        File boot = tmp.newFile("boot.bin");
        File app = tmp.newFile("app.bin");

        // Mapa válido
        List<EspFlasherBackend.FlashSegment> valid = Arrays.asList(
                new EspFlasherBackend.FlashSegment(0x1000L, boot, 24576L),
                new EspFlasherBackend.FlashSegment(0x10000L, app, 65536L));
        assertNull(EspFlasherBackend.validateSegmentMap(valid, 4L * 1024L * 1024L));

        // Offset sin alinear a 4 KiB
        assertNotNull(EspFlasherBackend.validateSegmentMap(
                Collections.singletonList(new EspFlasherBackend.FlashSegment(0x1234L, boot, 4096L)),
                4L * 1024L * 1024L));

        // Solapamiento (0x1000 + 0x6000 = 0x7000 > 0x6000)
        assertNotNull(EspFlasherBackend.validateSegmentMap(
                Arrays.asList(
                        new EspFlasherBackend.FlashSegment(0x1000L, boot, 24576L),
                        new EspFlasherBackend.FlashSegment(0x6000L, app, 4096L)),
                4L * 1024L * 1024L));

        // Excede capacidad detectada
        assertNotNull(EspFlasherBackend.validateSegmentMap(
                Collections.singletonList(new EspFlasherBackend.FlashSegment(0x10000L, app, 262144L)),
                131072L));

        assertEquals("ESP32-S3", EspFlasherBackend.parseIdentifiedChip("CHIP=ESP32-S3\nFLASH_SIZE=8388608\n"));
        assertEquals(8388608L, EspFlasherBackend.parseDetectedFlashSize("CHIP=ESP32-S3\nFLASH_SIZE=8388608\n"));
    }

    @Test
    public void eeprom24BackendRejectsFtdiChannelCdAndCh347MicrowireAndNandWrite() throws Exception {
        File img = tmp.newFile("img.bin");
        Eeprom24Backend ftdi = new Eeprom24Backend(CapabilityRegistry.ENGINE_FT232HEEPROM);
        OperationRequest badChan = new OperationRequest.Builder(CapabilityRegistry.ENGINE_FT232HEEPROM, OperationType.READ)
                .family(MemoryFamily.I2C_EEPROM)
                .chipName("24c256")
                .channel("C")
                .targetFile(img)
                .build();
        assertNotNull(ftdi.validate(badChan));

        Eeprom24Backend mem = new Eeprom24Backend(CapabilityRegistry.ENGINE_MEMTOOL);
        OperationRequest badMicro = new OperationRequest.Builder(CapabilityRegistry.ENGINE_MEMTOOL, OperationType.READ)
                .family(MemoryFamily.MICROWIRE_EEPROM)
                .programmerSpec("ch347t")
                .chipName("93c46x16")
                .targetFile(img)
                .build();
        assertNotNull(mem.validate(badMicro));

        OperationRequest badNandWrite = new OperationRequest.Builder(CapabilityRegistry.ENGINE_MEMTOOL, OperationType.WRITE)
                .family(MemoryFamily.SPI_NAND)
                .programmerSpec("ch341a")
                .chipName("w25n01gv")
                .targetFile(img)
                .build();
        assertNotNull(mem.validate(badNandWrite));
    }

    @Test
    public void arduinoI2cProtocolHandlesRoundTripBadCrcAndTruncation() throws Exception {
        byte[] helloResp = ArduinoI2cProtocol.encodeResponse(
                ArduinoI2cProtocol.ST_OK,
                new byte[]{'I', '2', 'C', 'E', 1, 32, 0x07});
        ByteArrayOutputStream reqOut = new ByteArrayOutputStream();
        ArduinoI2cProtocol.HelloInfo hi = ArduinoI2cProtocol.handshake(
                new ByteArrayInputStream(helloResp), reqOut);
        assertEquals(1, hi.version);
        assertEquals(32, hi.maxChunk);

        // Lectura de bloque válida
        byte[] payload = new byte[]{0x11, 0x22, 0x33, 0x44};
        byte[] readResp = ArduinoI2cProtocol.encodeResponse(ArduinoI2cProtocol.ST_OK, payload);
        byte[] read = ArduinoI2cProtocol.readBlock(
                new ByteArrayInputStream(readResp), new ByteArrayOutputStream(), 0x50, 2, 0, 4);
        assertArrayEquals(payload, read);

        // CRC corrupto debe fallar con IOException
        byte[] badCrc = Arrays.copyOf(readResp, readResp.length);
        badCrc[badCrc.length - 1] ^= 0x01;
        boolean failedCrc = false;
        try {
            ArduinoI2cProtocol.readResponse(new ByteArrayInputStream(badCrc));
        } catch (IOException expected) {
            failedCrc = true;
        }
        assertTrue("Corrupt CRC must be rejected", failedCrc);

        // Paquete truncado debe fallar con IOException
        byte[] truncated = Arrays.copyOf(readResp, 3);
        boolean failedTrunc = false;
        try {
            ArduinoI2cProtocol.readResponse(new ByteArrayInputStream(truncated));
        } catch (IOException expected) {
            failedTrunc = true;
        }
        assertTrue("Truncated response must be rejected", failedTrunc);
    }

    @Test
    public void busPirateI2cProtocolSwitchesBbioI2cReadsAndReturnsToSpi() throws Exception {
        ByteArrayOutputStream simRx = new ByteArrayOutputStream();
        simRx.write("BBIO1".getBytes(StandardCharsets.US_ASCII));
        simRx.write("I2C1".getBytes(StandardCharsets.US_ASCII));
        simRx.write(0x01); // speed ok
        simRx.write(0x01); // periph ok
        // readEepromBlock (2 bytes): START(ok), bulk3(ok + 3xACK=0), START(ok), bulk1(ok + ACK=0), byte0+ACK(ok), byte1+NACK(ok), STOP(ok)
        simRx.write(0x01);
        simRx.write(new byte[]{0x01, 0x00, 0x00, 0x00});
        simRx.write(0x01);
        simRx.write(new byte[]{0x01, 0x00});
        simRx.write(new byte[]{(byte) 0xAB, 0x01, (byte) 0xCD, 0x01});
        simRx.write(0x01);
        // returnToBbioAndSpi(true) -> BBIO1 + SPI1
        simRx.write("BBIO1".getBytes(StandardCharsets.US_ASCII));
        simRx.write("SPI1".getBytes(StandardCharsets.US_ASCII));

        ByteArrayInputStream in = new ByteArrayInputStream(simRx.toByteArray());
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        assertEquals("BBIO1", BusPirateI2cProtocol.enterBitbangMode(in, out));
        assertEquals("I2C1", BusPirateI2cProtocol.enterI2cMode(in, out));
        byte[] data = BusPirateI2cProtocol.readEepromBlock(in, out, 0x50, 2, 0x0000, 2);
        assertArrayEquals(new byte[]{(byte) 0xAB, (byte) 0xCD}, data);
        assertEquals("SPI1", BusPirateI2cProtocol.returnToBbioAndSpi(in, out, true));
    }

    @Test
    public void firmwareAssistantClassifiesDiagnosticStatesAccurately() {
        DeviceProfile bootsel = CapabilityRegistry.resolveUsbDevice(0x2e8a, 0x0003, "RP2 Boot", false);
        assertEquals(FirmwareAssistant.DiagnosticCategory.BOOTLOADER_NEEDS_FIRMWARE,
                FirmwareAssistant.classifySerialOutcome(bootsel, false, false, false));
        assertEquals(FirmwareAssistant.DiagnosticCategory.COMMUNICATION_ERROR,
                FirmwareAssistant.classifySerialOutcome(null, false, false, false));
        assertEquals(FirmwareAssistant.DiagnosticCategory.MISSING_OR_WRONG_FIRMWARE,
                FirmwareAssistant.classifySerialOutcome(null, true, false, false));
        assertEquals(FirmwareAssistant.DiagnosticCategory.CHIP_NOT_DETECTED,
                FirmwareAssistant.classifySerialOutcome(null, true, true, false));
        assertEquals(FirmwareAssistant.DiagnosticCategory.READY,
                FirmwareAssistant.classifySerialOutcome(null, true, true, true));

        assertFalse(FirmwareAssistant.forHint("rp2040_bootsel").stepsSummary.isEmpty());
        assertFalse(FirmwareAssistant.forHint("arduino_i2c").bundledAsset.isEmpty());
        assertFalse(FirmwareAssistant.forHint("tl866ii_bootloader").stepsSummary.isEmpty());
    }
}
