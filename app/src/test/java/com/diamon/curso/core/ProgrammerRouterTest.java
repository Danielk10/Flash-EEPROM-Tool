package com.diamon.curso.core;

import com.diamon.curso.core.backend.AvrdudeBackend;
import com.diamon.curso.core.backend.BackendLauncher;
import com.diamon.curso.core.backend.EspFlasherBackend;
import com.diamon.curso.core.backend.MiniproBackend;
import com.diamon.curso.core.backend.ProgrammerRouter;
import com.diamon.curso.core.backend.SerialOptions;
import com.diamon.curso.core.catalog.ChipCatalog;
import com.diamon.curso.core.serial.ArduinoI2cProtocol;
import com.diamon.curso.core.serial.SerialEepromReader;
import com.diamon.curso.terminal.NativeCommand;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static com.diamon.curso.core.CapabilityRegistry.*;
import static com.diamon.curso.core.MemoryFamily.*;
import static org.junit.Assert.*;

public class ProgrammerRouterTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private ChipCatalog catalog;

    @Before public void loadCatalog() throws IOException {
        try (FileInputStream input = new FileInputStream("src/main/assets/catalog/chips_catalog.json")) {
            catalog = ChipCatalog.load(input);
        }
    }

    private static OperationRequest command(String id, String... args) {
        return new OperationRequest.Builder(id, OperationType.CUSTOM).customArgs(Arrays.asList(args)).build();
    }

    @Test public void sharedUsbIdsNeverGrantAnotherEngineAccess() {
        DeviceProfile mp = resolveUsbDevice(0xa466, 0x0a53, "T48", false);
        assertTrue(ProgrammerRouter.matchesEngine(mp, ENGINE_MINIPRO));
        assertFalse(ProgrammerRouter.compatibleFlashrom(mp, "ch341a_spi"));
        assertFalse(ProgrammerRouter.compatibleFlashrom(mp, "serprog"));
        assertTrue(ProgrammerRouter.compatibleFlashrom(mp, "dummy:emulate=W25Q128FV"));
        assertFalse(ProgrammerRouter.usesUsb("dummy:emulate=W25Q128FV"));
        assertFalse(ProgrammerRouter.usesUsb("linux_mtd"));
        assertFalse(ProgrammerRouter.usesUsb(null));
        assertNull(ProgrammerRouter.route(mp, SPI_NOR));
        assertNull(ProgrammerRouter.route(resolveUsbDevice(0x2e8a, 3, "RP2", false), SPI_NOR));
        for (String[] args : new String[][] {{"-p", "ch341a_spi"}, {"-pch341a_spi"},
                {"--programmer", "ch341a_spi"}, {"--programmer=ch341a_spi"}}) {
            assertEquals("ch341a_spi", ProgrammerRouter.flashromProgrammer(args));
        }
    }

    @Test public void familyAndChipDetermineBackend() {
        DeviceProfile ch = resolveUsbDevice(0x1a86, 0x5512, "CH341A", false);
        assertEquals(ENGINE_CH341EEPROM, ProgrammerRouter.route(ch, I2C_EEPROM).engineId);
        assertEquals(ENGINE_MEMTOOL, ProgrammerRouter.route(ch, SPI_EEPROM).engineId);
        assertEquals(ENGINE_FLASHROM, ProgrammerRouter.route(ch, SPI_NOR).engineId);
        ChipCatalog.ChipProfile chip = catalog.findById("microchip.24lc1025");
        assertNotNull(chip);
        assertFalse(ProgrammerRouter.allows(ch, I2C_EEPROM, OperationType.READ, chip));
        assertFalse(ProgrammerRouter.allows(ch, SPI_NAND, OperationType.WRITE, null));
        DeviceProfile ft = resolveUsbDevice(0x0403, 0x6010, "FT2232H", false);
        assertTrue(ProgrammerRouter.allows(ft, I2C_EEPROM, OperationType.READ, chip));
        assertFalse(ProgrammerRouter.allows(ft, SPI_EEPROM, OperationType.READ, chip));
        assertTrue(ProgrammerRouter.compatibleFlashrom(ft, "ft2232_spi"));
        assertFalse(ProgrammerRouter.matchesEngine(ft, ENGINE_MINIPRO));
        assertTrue(ProgrammerRouter.compatibleMemtool(ft, Arrays.asList("--transport", "ftdi", "--channel", "B")));
        assertFalse(ProgrammerRouter.compatibleMemtool(ch, Arrays.asList("--transport", "ftdi")));
        assertFalse(ProgrammerRouter.compatibleMemtool(ft, Arrays.asList("--transport", "ftdi", "--channel", "C")));
        assertTrue(ProgrammerRouter.simulatedMemtool(Arrays.asList("--transport", "sim:chip.img")));
        DeviceProfile uart = resolveUsbDevice(0x1a86, 0x7523, "CH340", false);
        assertTrue(ProgrammerRouter.allows(uart, I2C_EEPROM, OperationType.READ, chip));
        assertFalse(ProgrammerRouter.allows(uart, I2C_EEPROM, OperationType.WRITE, chip));
        assertFalse(ProgrammerRouter.allows(uart, ESP_FIRMWARE, OperationType.VERIFY, null));
    }

    @Test public void miniproCatalogDoesNotWaitForStdin() {
        for (String op : new String[]{"-L", "--search", "-d", "--get_info"}) {
            OperationRequest req = command(ENGINE_MINIPRO, op, "AT24C02C");
            assertTrue(SerialOptions.offline(req));
            assertTrue(MiniproBackend.buildArgs(req, tmp.getRoot()).contains("TL866II"));
            OperationRequest t48 = req.toBuilder().programmerSpec("T48").build();
            assertTrue(MiniproBackend.buildArgs(t48, tmp.getRoot()).contains("T48"));
        }
        List<String> args = MiniproBackend.buildArgs(command(ENGINE_MINIPRO, "-q", "T76", "-l"), tmp.getRoot());
        assertEquals(1, Collections.frequency(args, "-q"));
        assertFalse(args.contains("TL866II"));
        assertTrue(SerialOptions.offline(command(ENGINE_MINIPRO, "-Q")));
        assertFalse(SerialOptions.offline(command(ENGINE_MINIPRO, "-k")));
    }

    @Test public void terminalSelectsOnePortAndRespectsBaudRate() {
        OperationRequest avr = command(ENGINE_AVRDUDE, "-cstk500v1", "-pm328p", "-P/dev/old");
        assertEquals(19200, SerialOptions.baud(avr));
        List<String> args = AvrdudeBackend.buildArgs(avr, null, "/dev/pts/7");
        assertTrue(args.contains("/dev/pts/7"));
        assertTrue(args.contains("19200"));
        assertFalse(args.contains("-P/dev/old"));
        assertEquals(57600, SerialOptions.baud(command(ENGINE_AVRDUDE, "-c", "arduino", "-b57600")));
        assertEquals(0, SerialOptions.baud(command(ENGINE_AVRDUDE, "-c", "usbasp")));
        assertTrue(SerialOptions.offline(command(ENGINE_AVRDUDE, "-p", "?")));
        assertTrue(SerialOptions.offline(command(ENGINE_AVRDUDE, "-c", "dryrun", "-p", "m328p")));
        OperationRequest esp = command(ENGINE_ESPFLASHER, "--port", "auto", "--baud", "230400", "--identify");
        assertEquals(230400, SerialOptions.baud(esp));
        List<String> uart = EspFlasherBackend.buildArgs(esp, "/dev/pts/8", 115200);
        assertEquals(1, Collections.frequency(uart, "--port"));
        assertTrue(uart.contains("/dev/pts/8"));
        assertFalse(uart.contains("auto"));
        assertTrue(SerialOptions.offline(command(ENGINE_ESPFLASHER, "--validate-map", "0:firmware.bin")));
    }

    @Test public void nativePathsKeepEmbeddedFormatsAndQuotedSpaces() {
        assertArrayEquals(new String[]{"flash:r:/work/out data.bin:r", "0x1000:/work/file", "sim:/work/device"},
                NativeCommand.expandPaths(new File("/work"),
                        new String[]{"flash:r:~/out data.bin:r", "0x1000:~/file", "sim:~/device"}));
    }

    @Test public void frozenInputsKeepIntelHexAndBothDataFlashPageSizes() throws IOException {
        File image = tmp.newFile("firmware.HEX");
        try (RandomAccessFile file = new RandomAccessFile(image, "rw")) {
            file.setLength(64);
        }
        OperationRequest avr = new OperationRequest.Builder(ENGINE_AVRDUDE, OperationType.WRITE)
                .family(AVR_MCU).regionName("eeprom").chipName("m328p").targetFile(image).build();
        OperationRequest frozen = OperationCoordinator.freezeInputForWrite(avr, tmp.getRoot());
        List<String> args = AvrdudeBackend.buildArgs(frozen, null, null);
        assertTrue(args.contains("eeprom:w:" + frozen.frozenInputFile.getAbsolutePath() + ":i"));
        assertTrue(args.contains("-D"));
        BackendLauncher.releaseStaging(frozen);
        assertFalse(frozen.frozenInputFile.exists());
        assertTrue(image.exists());
        ChipCatalog.ChipProfile chip = catalog.findExact("at45db041e", DATAFLASH);
        for (long length : new long[]{chip.capacityBytes, chip.altCapacityBytes}) {
            File input = tmp.newFile();
            try (RandomAccessFile file = new RandomAccessFile(input, "rw")) {
                file.setLength(length);
            }
            OperationRequest req = new OperationRequest.Builder(ENGINE_MEMTOOL, OperationType.WRITE)
                    .family(DATAFLASH).chipProfile(chip).targetFile(input).build();
            assertEquals(length, OperationCoordinator.freezeInputForWrite(req, tmp.getRoot()).frozenInputFile.length());
        }
    }

    @Test public void incompleteSerialReadCannotReplaceAnExistingBackup() throws Exception {
        ChipCatalog.ChipProfile chip = catalog.findExact("24c01", I2C_EEPROM);
        OperationRequest req = new OperationRequest.Builder(ENGINE_ARDUINO_I2C, OperationType.READ)
                .family(I2C_EEPROM).chipProfile(chip).build();
        OperationCoordinator coordinator = new OperationCoordinator();
        OperationCoordinator.ActiveSession active = coordinator.tryReserve(req);
        coordinator.finishSession(null, null);
        assertSame(active, coordinator.getActiveSession());
        byte[] hello = ArduinoI2cProtocol.encodeResponse(0, new byte[]{'I','2','C','E',1,32,7});
        ByteArrayOutputStream frames = new ByteArrayOutputStream();
        frames.write(hello);
        File target = new File(tmp.getRoot(), "read.bin");
        assertThrows(IOException.class, () -> SerialEepromReader.run(active,
                new ByteArrayInputStream(hello), new ByteArrayOutputStream(), target));
        assertFalse(target.exists());
        for (int i = 0; i < 4; i++) frames.write(ArduinoI2cProtocol.encodeResponse(0, new byte[32]));
        SerialEepromReader.run(active, new ByteArrayInputStream(frames.toByteArray()), new ByteArrayOutputStream(), target);
        assertEquals(128L, target.length());
        assertThrows(IOException.class, () -> SerialEepromReader.run(active,
                new ByteArrayInputStream(frames.toByteArray()), new ByteArrayOutputStream(), target));
        assertEquals(1, tmp.getRoot().list().length);
        coordinator.finishSession(active, null);
        assertFalse(coordinator.isBusy());
    }
}
