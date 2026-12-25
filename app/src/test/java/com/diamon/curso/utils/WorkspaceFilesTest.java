package com.diamon.curso.utils;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class WorkspaceFilesTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private File image(File root, String name) throws IOException {
        File file = new File(root, name);
        Files.write(file.toPath(), new byte[] {0, 1, 2, (byte) 0xff});
        return file;
    }

    @Test public void cleanupCoversSimulatedReadsAndNestedRomsWhileKeepingScripts() throws Exception {
        File root = temp.newFolder("workspace");
        File nested = temp.newFolder("workspace", "panel");
        List<File> binaries = Arrays.asList(
                image(root, "dummy-active-VARIABLE_SIZE.bin"), image(root, "dummy-M25P10.RES.bin"),
                image(root, "dummy-VARIABLE_SIZE.bin"), image(root, "pattern-M25P10.RES.bin"),
                image(root, "pattern-VARIABLE_SIZE.bin"), image(root, "read_test-1.bin"),
                image(nested, "my dump.BIN"), image(nested, "chip.rom"), image(nested, "avr.hex"),
                image(nested, "firmware"), image(nested, "image.dat"));
        List<File> scripts = Arrays.asList(image(root, "script.py"), image(nested, "tool.PY"),
                image(root, "config.pyw"), image(root, "notes.txt"), image(root, "chip.layout"));
        List<File> plan = WorkspaceFiles.binaryFiles(root);
        assertEquals(binaries.size(), plan.size());
        assertTrue(plan.containsAll(binaries));
        File later = image(root, "later.bin");
        for (File file : plan) assertTrue(WorkspaceFiles.deleteFile(root, file));
        for (File file : scripts) assertTrue(file.isFile());
        assertTrue(nested.isDirectory());
        assertTrue(later.isFile());
        assertTrue(WorkspaceFiles.deleteFile(root, later));
        assertTrue(WorkspaceFiles.binaryFiles(root).isEmpty());
    }

    @Test public void internalPathsSymlinksAndFoldersCannotBeDeleted() throws Exception {
        File root = temp.newFolder("workspace");
        File outside = temp.newFile("outside.bin");
        for (String dir : new String[]{"usr", "vault", "datastore", ".firebase", ".crashlytics.v3"}) {
            File protectedFile = image(temp.newFolder("workspace", dir), "backup.bin");
            assertFalse(WorkspaceFiles.deleteFile(root, protectedFile));
        }
        File link = new File(root, "link.bin");
        Files.createSymbolicLink(link.toPath(), outside.toPath());
        Files.createSymbolicLink(new File(root, "loop").toPath(), root.toPath());
        assertFalse(WorkspaceFiles.deleteFile(root, outside));
        assertFalse(WorkspaceFiles.deleteFile(root, link));
        assertFalse(WorkspaceFiles.deleteFile(root, root));
        assertTrue(WorkspaceFiles.binaryFiles(root).isEmpty());
        assertTrue(WorkspaceFiles.visibleEntries(root, root).isEmpty());
        assertTrue(outside.exists());
    }

    @Test public void rowActionRemovesOnlySelectedFileAndRejectsAReplacedTarget() throws Exception {
        File root = temp.newFolder("workspace");
        File script = image(root, "script.py");
        File rom = image(root, "chip.bin");
        File sub = temp.newFolder("workspace", "folder");
        assertEquals(Arrays.asList(sub, rom, script), WorkspaceFiles.visibleEntries(root, root));
        assertFalse(WorkspaceFiles.deleteFile(root, sub));
        assertTrue(WorkspaceFiles.deleteFile(root, rom));
        assertTrue(script.exists());
        Files.createSymbolicLink(rom.toPath(), script.toPath());
        assertFalse(WorkspaceFiles.deleteFile(root, rom));
        assertTrue(script.exists());
        assertTrue(WorkspaceFiles.deleteFile(root, script));
    }
}
