package com.diamon.curso.core;

import com.diamon.curso.core.backend.ProgrammerRouter;
import com.diamon.curso.core.catalog.NativeCatalog;
import com.diamon.curso.terminal.NativeCommand;
import com.diamon.curso.utils.WorkspaceFiles;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class WorkbenchTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void flashromCannotBorrowAnotherAdaptersUsbHandle() {
        DeviceProfile ch341 = CapabilityRegistry.resolveUsbDevice(0x1a86, 0x5512, "", false);
        assertNotNull(ch341);
        assertTrue(ProgrammerRouter.compatibleFlashrom(ch341, "ch341a_spi"));
        assertFalse(ProgrammerRouter.compatibleFlashrom(ch341, "ft2232_spi:type=232H"));
        assertFalse(ProgrammerRouter.compatibleFlashrom(ch341, "ch347_spi"));
        assertTrue(ProgrammerRouter.compatibleFlashrom(ch341, "dummy"));
        assertNull(ProgrammerRouter.flashromProgrammer(null));
    }

    @Test public void flashromKeepsTheFullIdentifierAcrossWrappedLines() throws IOException {
        String output = "Supported flash chips (total: 2):\n"
                + "Vendor       Device                  Test  Known  Size  Type\n"
                + "Winbond      W25Q32BV/               PREW         4096  SPI\n"
                + "             W25Q32CV/\n"
                + "             W25Q32DV\n"
                + "Winbond      W25Q128.V               PREW        16384  SPI\n"
                + "Supported programmers:\n"
                + "ch341a_spi, ch347_spi\n";
        List<NativeCatalog.Entry> rows = NativeCatalog.flashrom(new StringReader(output));
        assertEquals(2, rows.size());
        assertEquals("W25Q32BV/W25Q32CV/W25Q32DV", rows.get(0).id);
        assertTrue(rows.get(0).matches("q32cv"));
        assertTrue(rows.get(0).matches("winbond"));
        assertEquals("W25Q128.V", rows.get(1).id);
    }

    @Test public void avrCatalogUsesInstalledConfigAndExcludesProgrammersAndBaseParts() throws IOException {
        try (FileReader input = new FileReader("src/main/assets/avrdude/avrdude.conf")) {
            List<NativeCatalog.Entry> rows = NativeCatalog.avrdude(input);
            assertEquals(392, rows.size());
            assertTrue(rows.stream().anyMatch(e -> e.matches("ATmega328P") && e.id.equals("m328p")));
            assertFalse(rows.stream().anyMatch(e -> e.id.startsWith(".") || e.id.equals("usbasp")));
        }
    }

    @Test public void miniProRecognizesOnlyCompleteProbeLists() {
        String prefix = "Found TL866II+\nAutodetecting device (ID:0xEF4018)\n"
                + "Using overridden database file /data/infoic.xml\nW25Q128FV\r\nW25Q128JV\n";
        assertEquals(Arrays.asList("W25Q128FV", "W25Q128JV"),
                NativeCatalog.miniProVariants(prefix + "2 device(s) found.\n"));
        assertTrue(NativeCatalog.miniProVariants(prefix).isEmpty());
        assertTrue(NativeCatalog.miniProVariants("Found TL866II+\n").isEmpty());
    }

    @Test public void oneFlashromResultIsRetainedWithoutRequestingAmbiguityRetry() {
        FlashromExecutor.AmbiguityInfo info = FlashromExecutor.parseOutputForAmbiguity(
                "Found Winbond flash chip \"W25Q128.V\" (16384 kB, SPI) on ch341a_spi.");
        assertFalse(info.multipleChipsFound);
        assertTrue(info.suggestedChips.isEmpty());
        assertEquals(Collections.singletonList("W25Q128.V"), info.detectedChips);
    }

    @Test public void simpleReadReusesOnlyTheOriginalFileProgrammerAndModel() {
        String[] read = {"-p", "ch341a_spi", "-r", "my image.bin", "-c", "W25Q128.V", "--progress"};
        assertArrayEquals(new String[]{"-p", "ch341a_spi", "-v", "my image.bin", "-c", "W25Q128.V", "--progress"},
                FlashromExecutor.verifyReadArgs(read));
        assertEquals("-r", read[2]);
        assertNull(FlashromExecutor.verifyReadArgs(new String[]{"-w", "input.bin"}));
        assertNull(FlashromExecutor.verifyReadArgs(new String[]{"--read", "-"}));
        assertNull(FlashromExecutor.verifyReadArgs(new String[]{"-r"}));
    }

    @Test public void dummyUsesAnIndependentCopyAndQuickTestsRequireNoInput() throws IOException {
        File active = temp.newFile("user rom.bin");
        File session = temp.newFolder("session");
        File quick = temp.newFolder("quick");
        byte[] bytes = new byte[32768];
        Arrays.fill(bytes, (byte) 0x55);
        Files.write(active.toPath(), bytes);
        FlashromDummy chip = FlashromDummy.VARIABLE;
        chip.load(session, active);
        assertEquals(bytes.length, chip.size(session));
        assertArrayEquals(bytes, Files.readAllBytes(chip.image(session).toPath()));
        assertEquals(16777216, chip.size(quick));
        File sample = FlashromDummy.MICRON.sample(quick);
        assertEquals(131072, sample.length());
        assertArrayEquals(bytes, Files.readAllBytes(active.toPath()));
        String[] argv = chip.arguments(session, "-w", active);
        assertEquals(active.getAbsolutePath(), argv[3]);
        assertFalse(ProgrammerRouter.usesUsb(ProgrammerRouter.flashromProgrammer(argv)));
        assertTrue(argv[1].contains("size=32768,image=" + chip.image(session)));
        assertFalse(argv[1].contains(active.getName()));
    }

    @Test public void dummyWorkspaceAndQuickTestFilesStaySeparateAndVisibleInTheFileList() throws IOException {
        File workspace = temp.newFolder("workspace");
        File active = new File(workspace, "real.bin");
        byte[] bytes = new byte[32768];
        Arrays.fill(bytes, (byte) 0xA5);
        Files.write(active.toPath(), bytes);
        File activeImage = FlashromDummy.VARIABLE.image(workspace, "dummy-active");
        FlashromDummy.VARIABLE.load(workspace, "dummy-active", active);
        assertEquals("dummy-active-VARIABLE_SIZE.bin", activeImage.getName());
        assertArrayEquals(bytes, Files.readAllBytes(activeImage.toPath()));
        String[] activeArgs = FlashromDummy.VARIABLE.arguments(workspace, "dummy-active", "-v", active);
        assertTrue(activeArgs[1].contains("size=32768,image=" + activeImage));

        File quickImage = FlashromDummy.VARIABLE.image(workspace);
        File sample = FlashromDummy.VARIABLE.sample(workspace);
        File readTest = new File(workspace, "read_test.bin");
        String[] quickArgs = FlashromDummy.VARIABLE.arguments(workspace, "-r", readTest);
        assertFalse(quickImage.equals(activeImage));
        assertEquals(16777216, FlashromDummy.VARIABLE.size(workspace));
        assertTrue(quickArgs[1].contains("size=16777216,image=" + quickImage));
        for (File f : new File[] {active, activeImage, quickImage, sample, readTest}) {
            assertFalse(WorkspaceFiles.isHiddenOrSystem(workspace, f));
            assertEquals(f.getName(), WorkspaceFiles.relative(workspace, f));
        }
    }

    @Test public void dummyRefusesTruncatedOrWrongSizeWithoutReplacingData() throws IOException {
        File root = temp.getRoot();
        File good = temp.newFile("good.bin");
        Files.write(good.toPath(), new byte[1024]);
        FlashromDummy.VARIABLE.load(root, good);
        try {
            FlashromDummy.VARIABLE.load(root, temp.newFile("empty.bin"));
            fail();
        } catch (IOException expected) {
            assertEquals(1024, FlashromDummy.VARIABLE.size(root));
        }
        assertFalse(FlashromDummy.WINBOND.accepts(1024));
        assertFalse(FlashromDummy.VARIABLE.accepts(1025));
    }

    @Test public void shortcutsPreserveTheRequestedOperation() {
        for (String name : new String[]{"read", "write", "verify", "probe", "erase"}) {
            assertEquals(OperationType.valueOf(name.toUpperCase(java.util.Locale.ROOT)), NativeCommand.shortcut(name));
        }
        assertNull(NativeCommand.shortcut("flashrom"));
        assertEquals("ftdi_eeprom", NativeCommand.engine("ftdi_eeprom"));
        assertEquals("ftdi_eeprom", NativeCommand.engine("libftdi_eeprom.so"));
    }

    @Test public void writeProtectionAndAttachedWriteFileFollowProPolicy() {
        assertTrue(ProToolPolicy.requiresPro(new String[]{"--wp-region=bios"}));
        assertTrue(ProToolPolicy.requiresPro(new String[]{"--wp-range=0,4096"}));
        assertFalse(ProToolPolicy.requiresPro(new String[]{"--wp-status", "--wp-list"}));
        assertTrue(ProToolPolicy.isWriteOperation(new String[]{"-wfile.bin"}));
        assertEquals("file.bin", ProToolPolicy.findWriteSourcePath(new String[]{"-wfile.bin"}));
    }
}
