package com.diamon.curso.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class FlashromLayoutTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private File writeText(String name, String content) throws IOException {
        File file = temporaryFolder.newFile(name);
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    @Test
    public void parse_validLayoutWithCommentsAndRanges() throws Exception {
        File layout = writeText("layout.txt",
                "# layout de prueba\n" +
                "00000000:0000ffff r1\n" +
                "\n" +
                "00010000 : 0001ffff   r2\n" +
                "; comentario\n");
        List<FlashromLayout.Region> regions = FlashromLayout.parse(layout);
        assertEquals(2, regions.size());
        assertEquals("r1", regions.get(0).name);
        assertEquals(0L, regions.get(0).start);
        assertEquals(0xffffL, regions.get(0).end);
        assertEquals(65536L, regions.get(0).length());
        assertEquals("r2", regions.get(1).name);
        assertEquals(0x10000L, regions.get(1).start);
        assertEquals(0x1ffffL, regions.get(1).end);
    }

    @Test
    public void parse_invalidLayoutIsRejected() throws Exception {
        File bad = writeText("bad.txt", "r1: 0x00000000-0x0000ffff\n");
        try {
            FlashromLayout.parse(bad);
            fail("Expected invalid layout");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("Invalid layout line"));
        }
    }

    @Test
    public void parse_duplicateOrInvertedRegionIsRejected() throws Exception {
        File duplicate = writeText("dup.txt",
                "00000000:0000ffff r1\n00010000:0001ffff r1\n");
        try {
            FlashromLayout.parse(duplicate);
            fail("Expected duplicate region error");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("Duplicate region"));
        }
        File inverted = writeText("inv.txt", "00010000:00000000 r1\n");
        try {
            FlashromLayout.parse(inverted);
            fail("Expected inverted range error");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("start > end"));
        }
    }

    @Test
    public void buildRegionArgs_includesAllRegionFiles() {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("r1", "part1.bin");
        files.put("r2", "part2.bin");
        List<String> readArgs = FlashromLayout.buildRegionArgs(
                "ch341a_spi", "layout.txt", FlashromLayout.OP_READ, files);
        assertEquals(List.of("-p", "ch341a_spi", "-l", "layout.txt",
                "-i", "r1:part1.bin", "-i", "r2:part2.bin", "-r"), readArgs);

        List<String> writeArgs = FlashromLayout.buildRegionArgs(
                "serprog:dev=/dev/pts/1:115200", "sub/layout.txt",
                FlashromLayout.OP_WRITE, files);
        assertEquals(List.of("-p", "serprog:dev=/dev/pts/1:115200",
                "-l", "sub/layout.txt",
                "-i", "r1:part1.bin", "-i", "r2:part2.bin", "-w"), writeArgs);

        List<String> extractArgs = FlashromLayout.buildRegionArgs(
                "ch341a_spi", "layout.txt", FlashromLayout.OP_EXTRACT, null);
        assertEquals(List.of("-p", "ch341a_spi", "-l", "layout.txt", "-x"), extractArgs);
    }

    @Test
    public void findReadOutputs_singleFile() throws Exception {
        File workDir = temporaryFolder.newFolder("work");
        List<File> outputs = FlashromLayout.findReadOutputs(
                new String[] { "-p", "dummy", "-r", "dump.bin" }, workDir);
        assertEquals(1, outputs.size());
        assertEquals(new File(workDir, "dump.bin"), outputs.get(0));
    }

    @Test
    public void findReadOutputs_ignoresOptionsAfterFlagWithoutFile() throws Exception {
        File workDir = temporaryFolder.newFolder("work2");
        List<File> outputs = FlashromLayout.findReadOutputs(
                new String[] { "-p", "dummy", "-r", "-l", "layout.txt",
                        "-i", "r1:out1.bin", "-i", "r2:out2.bin" }, workDir);
        assertEquals(2, outputs.size());
        assertEquals(new File(workDir, "out1.bin"), outputs.get(0));
        assertEquals(new File(workDir, "out2.bin"), outputs.get(1));

        List<File> onlyFlag = FlashromLayout.findReadOutputs(
                new String[] { "-p", "dummy", "-r", "-l", "layout.txt" }, workDir);
        assertTrue(onlyFlag.isEmpty());
    }

    @Test
    public void findReadOutputs_extractRegionsFromLayout() throws Exception {
        File workDir = temporaryFolder.newFolder("work3");
        writeText("layout.txt", "00000000:0000ffff r1\n00010000:0001ffff r2\n");
        // Copiar layout al directorio de trabajo
        File layout = new File(workDir, "layout.txt");
        try (FileOutputStream fos = new FileOutputStream(layout)) {
            fos.write("00000000:0000ffff r1\n00010000:0001ffff r2\n"
                    .getBytes(StandardCharsets.UTF_8));
        }
        List<File> outputs = FlashromLayout.findReadOutputs(
                new String[] { "-p", "dummy", "-l", "layout.txt", "-x" }, workDir);
        assertEquals(2, outputs.size());
        assertEquals(new File(workDir, "r1"), outputs.get(0));
        assertEquals(new File(workDir, "r2"), outputs.get(1));
    }

    @Test
    public void findReadOutputs_writeAndVerifyHaveNoOutputs() throws Exception {
        File workDir = temporaryFolder.newFolder("work4");
        List<File> writeOutputs = FlashromLayout.findReadOutputs(
                new String[] { "-p", "dummy", "-l", "layout.txt",
                        "-i", "r1:part1.bin", "-i", "r2:part2.bin", "-w" }, workDir);
        assertTrue(writeOutputs.isEmpty());
        List<File> verifyOutputs = FlashromLayout.findReadOutputs(
                new String[] { "-p", "dummy", "-l", "layout.txt",
                        "-i", "r1:part1.bin", "-i", "r2:part2.bin", "-v" }, workDir);
        assertTrue(verifyOutputs.isEmpty());
    }
}
