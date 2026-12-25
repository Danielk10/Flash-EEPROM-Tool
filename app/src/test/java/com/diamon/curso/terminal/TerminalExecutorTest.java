package com.diamon.curso.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.res.Resources;

import com.diamon.curso.R;
import com.diamon.curso.core.EepromTool;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class TerminalExecutorTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private File root;
    private RecordingCallback callback;
    private TerminalExecutor executor;

    @Before
    public void setUp() throws Exception {
        root = temporaryFolder.newFolder("workspace");
        callback = new RecordingCallback();
        Context context = mock(Context.class);
        Resources resources = mock(Resources.class);
        when(context.getResources()).thenReturn(resources);
        when(context.getString(R.string.terminal_ls_empty)).thenReturn("(empty)");
        when(context.getString(R.string.v2_operation_locked)).thenReturn("Busy");
        when(context.getString(eq(R.string.workspace_deleted), anyString()))
                .thenAnswer(call -> "Deleted: " + call.getArgument(1));
        when(context.getString(eq(R.string.terminal_rm_recursive), anyString()))
                .thenAnswer(call -> "Deleted recursively: " + call.getArgument(1));
        when(context.getString(eq(R.string.terminal_rm_protected), anyString()))
                .thenAnswer(call -> "Protected path: " + call.getArgument(1));
        when(resources.openRawResource(R.raw.terminal_help)).thenAnswer(call -> {
            Locale locale = Locale.getDefault();
            String qualifier = "es".equals(locale.getLanguage()) ? "-es" :
                    "zh".equals(locale.getLanguage()) ? ("TW".equals(locale.getCountry()) ? "-zh-rTW" : "-zh") : "";
            return new java.io.FileInputStream("src/main/res/raw" + qualifier + "/terminal_help.txt");
        });
        for (String command : new String[]{"vi", "top", "less", "sh", "logcat"}) {
            when(context.getString(R.string.terminal_interactive_not_supported, command))
                    .thenReturn("Interactive command " + command);
        }
        executor = new TerminalExecutor(root, callback, null, context);
    }

    @After
    public void tearDown() {
        executor.destroy();
    }

    private String run(String commandLine) throws Exception {
        callback.nextLatch = new CountDownLatch(1);
        callback.out.setLength(0);
        executor.execute(commandLine);
        assertTrue("Command did not finish: " + commandLine,
                callback.nextLatch.await(5, TimeUnit.SECONDS));
        return callback.output();
    }

    @Test
    public void everyLocalizedNativeExampleIsRoutedWithItsOriginalArguments() throws Exception {
        for (String folder : new String[]{"raw", "raw-es", "raw-zh", "raw-zh-rTW"}) {
            String help = java.nio.file.Files.readString(new File(
                    "src/main/res/" + folder + "/terminal_help.txt").toPath());
            String examples = help.substring(help.indexOf("  flashrom -L\n"));
            java.util.Set<String> engines = new java.util.HashSet<>();
            for (String line : examples.split("\n")) {
                String[] tokens = TerminalExecutor.splitCommandLine(line.trim());
                if (tokens.length == 0 || NativeCommand.engine(tokens[0]) == null) continue;
                engines.add(tokens[0]);
                int previous = callback.flashromCalls.size();
                run(line.trim());
                assertEquals(line, previous + 1, callback.flashromCalls.size());
                org.junit.Assert.assertArrayEquals(tokens, callback.flashromCalls.get(previous));
            }
            assertEquals(folder, 10, engines.size());
        }
    }

    @Test
    public void nativeAliasesUseTheSameLauncher() throws Exception {
        String[] commands = {"./minipro_bin", "libmemtool.so", "libavrdude_bin.so", "./espflasher",
                "./flashrom_bin", "libch341eeprom.so", "ch347eeprom", "ft232heeprom",
                "ftdi_eeprom", "python", "python3", "libpython3_bin.so"};
        for (String command : commands) run(command + " -h");
        assertEquals(commands.length, callback.flashromCalls.size());
        assertNull(NativeCommand.engine("memtool.sh"));
    }

    @Test
    public void nanoAndEditCommands_openTerminalEditorInCurrentDir() throws Exception {
        run("mkdir scripts");
        run("cd scripts");
        assertEquals("", run("nano test_ftdi.py"));
        assertEquals(1, callback.editorCalls.size());
        assertEquals("nano", callback.editorCalls.get(0)[0]);
        assertEquals("test_ftdi.py", callback.editorCalls.get(0)[1]);
        assertEquals(new File(root, "scripts").getCanonicalFile(),
                callback.editorWorkingDirs.get(0).getCanonicalFile());

        assertEquals("", run("edit"));
        assertEquals(2, callback.editorCalls.size());
        assertEquals("edit", callback.editorCalls.get(1)[0]);
        assertNull(callback.editorCalls.get(1)[1]);

        String help = run("nano --help");
        assertTrue(help.contains("Usage: nano"));
        assertEquals(2, callback.editorCalls.size());
    }

    @Test
    public void scriptSyntaxPlanner_detectsLanguagesHighlightsAndBuildsLineNumbers() {
        assertEquals(ScriptSyntaxPlanner.Language.PYTHON, ScriptSyntaxPlanner.detectLanguage("demo.py"));
        assertEquals(ScriptSyntaxPlanner.Language.SHELL, ScriptSyntaxPlanner.detectLanguage("flash.sh"));
        assertEquals(ScriptSyntaxPlanner.Language.CONFIG, ScriptSyntaxPlanner.detectLanguage("ftdi.conf"));
        assertEquals(ScriptSyntaxPlanner.Language.CONFIG, ScriptSyntaxPlanner.detectLanguage("bios.layout"));
        assertEquals(ScriptSyntaxPlanner.Language.PLAIN, ScriptSyntaxPlanner.detectLanguage("notes.txt"));

        assertTrue(ScriptSyntaxPlanner.isLikelyTextScript("ftdi_demo.py"));
        assertTrue(ScriptSyntaxPlanner.isLikelyTextScript("eeprom.conf"));
        assertFalse(ScriptSyntaxPlanner.isLikelyTextScript("bios.bin"));

        String template = ScriptSyntaxPlanner.defaultFtdiTemplate();
        assertTrue(template.contains("import ftdi1"));
        assertTrue(template.contains("ftdi1.free(ctx)"));
        List<int[]> ranges = ScriptSyntaxPlanner.collectScriptRanges(template, ScriptSyntaxPlanner.Language.PYTHON);
        assertFalse(ranges.isEmpty());

        int[] window = ScriptSyntaxPlanner.visibleWindow(template.length(), 10, 40, 8);
        int[] aligned = ScriptSyntaxPlanner.alignToWholeLines(template, window[0], window[1]);
        assertTrue(aligned[0] <= window[0]);
        assertTrue(aligned[1] >= window[1]);

        assertEquals(3, ScriptSyntaxPlanner.countLines("a\nb\nc"));
        assertEquals("1\n2\n3", ScriptSyntaxPlanner.buildLineNumbers(3));
    }

    @Test
    public void splitCommandLine_preservesQuotesAndEscapes() {
        String[] tokens = TerminalExecutor.splitCommandLine(
                "flashrom -p dummy -r \"my dump.bin\" 'single file.bin' escaped\\ space");
        assertEquals(7, tokens.length);
        assertEquals("flashrom", tokens[0]);
        assertEquals("-p", tokens[1]);
        assertEquals("dummy", tokens[2]);
        assertEquals("-r", tokens[3]);
        assertEquals("my dump.bin", tokens[4]);
        assertEquals("single file.bin", tokens[5]);
        assertEquals("escaped space", tokens[6]);
    }

    @Test
    public void navigationAndListing_workInsideSandbox() throws Exception {
        writeFile(new File(root, "alpha.bin"), "abc");

        String pwd = run("pwd");
        assertEquals("~\n", pwd);

        String ls = run("ls");
        assertTrue(ls, ls.contains("alpha.bin"));

        String mkdir = run("mkdir sub");
        assertTrue(mkdir.contains("Directory created: sub"));
        assertTrue(new File(root, "sub").isDirectory());

        String cd = run("cd sub");
        assertEquals("~/sub\n", cd);
        assertEquals("~/sub\n", run("pwd"));
        assertEquals("~\n", run("cd .."));
        assertTrue(run("cd missing").startsWith("Error: Invalid directory"));
    }

    @Test
    public void echoCatCopyMoveAndRemove_multipleFiles() throws Exception {
        String written = run("echo \"hello\\nworld\" > note.txt");
        assertTrue(written.contains("Written to note.txt"));
        String cat = run("cat note.txt");
        assertEquals("hello\nworld\n", cat);

        assertTrue(run("mkdir backups").contains("Directory created: backups"));
        assertTrue(run("cp note.txt backups/note.txt").contains("Copied: note.txt -> note.txt"));
        assertTrue(new File(root, "backups/note.txt").isFile());

        assertTrue(run("touch a.txt b.txt c.txt").contains("Created file: a.txt"));
        assertTrue(run("cat a.txt b.txt").contains("\n")); // archivos vacíos -> newlines

        assertTrue(run("cp a.txt b.txt backups/").contains("Copied: a.txt -> a.txt"));
        assertTrue(new File(root, "backups/b.txt").isFile());

        assertTrue(run("mv backups/note.txt backups/renamed.txt").contains("Moved:"));
        assertTrue(new File(root, "backups/renamed.txt").isFile());
        assertFalse(new File(root, "backups/note.txt").exists());

        String rm = run("rm a.txt b.txt");
        assertTrue(rm.contains("Deleted: a.txt"));
        assertTrue(rm.contains("Deleted: b.txt"));
        assertFalse(new File(root, "a.txt").exists());

        String rmDir = run("rm -rf backups");
        assertTrue(rmDir.contains("Deleted recursively: backups"));
        assertFalse(new File(root, "backups").exists());

        String append = run("echo more >> note.txt");
        assertTrue(append.contains("Appended to note.txt"));
        assertTrue(run("cat note.txt").endsWith("hello\nworld\nmore\n"));
    }

    @Test
    public void lsListsDirectoriesFirstThenTypesAndOptionalDetails() throws Exception {
        run("mkdir zeta");
        run("touch a.bin script.py read_test-1.bin notes.txt");
        String output = run("ls");
        assertTrue(output.startsWith("[DIR]  zeta/\n"));
        assertTrue(output.contains("[BIN]  a.bin  0 B"));
        assertTrue(output.contains("[PY]   script.py  0 B"));
        assertTrue(output.contains("[FILE] notes.txt  0 B"));
        assertFalse(output.contains("rw-"));
        assertTrue(run("ls -al").matches("(?s).*\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}  a.bin.*"));
    }

    @Test
    public void rmSupportsQuotesExplicitScriptsAndDashNamesButProtectsTheVault() throws Exception {
        writeFile(new File(root, "read test.bin"), "x");
        writeFile(new File(root, "-first.bin"), "x");
        writeFile(new File(root, "script.py"), "x");
        assertTrue(run("rm \"read test.bin\" -- -first.bin").contains("Deleted: -first.bin"));
        assertFalse(new File(root, "read test.bin").exists());
        assertFalse(new File(root, "-first.bin").exists());
        assertTrue(new File(root, "script.py").exists());
        assertTrue(run("rm script.py").contains("Deleted: script.py"));
        assertEquals("", run("rm -f missing.bin"));
        File vault = new File(root, "vault");
        assertTrue(vault.mkdir());
        File copy = new File(vault, "backup.bin");
        writeFile(copy, "protected");
        assertTrue(run("rm -rf vault").contains("Protected path"));
        assertTrue(run("rm vault/backup.bin").contains("Protected path"));
        assertTrue(copy.isFile());
    }

    @Test
    public void rmRejectsSymlinksToExistingFilesAndBusyOperations() throws Exception {
        File bin = new File(root, "active.bin");
        writeFile(bin, "unchanged");
        java.nio.file.Files.createSymbolicLink(new File(root, "alias.bin").toPath(), bin.toPath());
        assertTrue(run("rm alias.bin").contains("Protected path"));
        assertTrue(bin.isFile());
        callback.canRemove = false;
        assertTrue(run("rm active.bin").contains("Busy"));
        assertTrue(bin.isFile());
        assertEquals(1, callback.lastExitCode);
    }

    @Test
    public void ls_handlesMultiplePathsAndHideDotFiles() throws Exception {
        writeFile(new File(root, ".hidden"), "x");
        writeFile(new File(root, "visible.bin"), "1234");
        assertTrue(run("mkdir dir1 dir2").contains("Directory created: dir1"));

        String ls = run("ls");
        assertFalse(ls.contains(".hidden"));
        assertTrue(ls.contains("visible.bin"));
        assertTrue(ls.contains("[DIR]") || ls.contains("dir1"));
        // Formato usado por ls para directorios
        assertTrue(ls.contains("dir1"));
        assertTrue(run("ls -a").contains(".hidden"));

        String multi = run("ls dir1 dir2");
        assertTrue(multi.contains("dir1:"));
        assertTrue(multi.contains("dir2:"));
        assertTrue(multi.contains("(empty)"));
    }

    @Test
    public void sandbox_blocksEscapesAndProtectsRuntimeDirectory() throws Exception {
        File usr = new File(root, "usr");
        assertTrue(usr.mkdirs());
        writeFile(new File(usr, "flashrom"), "bin");

        assertTrue(run("cd /..").startsWith("Error: Invalid directory"));
        assertTrue(run("echo evil > ../evil.txt").startsWith("Error:"));
        assertTrue(run("rm -rf ~").contains("Protected path"));
        assertTrue(run("rm -rf usr").contains("Protected path"));
        assertTrue(run("rm -rf usr/flashrom").contains("Protected path"));
        assertTrue(run("touch usr/x").contains("Permission denied"));
        assertTrue(run("mkdir usr/sub").contains("Permission denied"));
        assertTrue(run("echo x > usr/x").startsWith("Error:"));
        assertTrue(run("cp usr/flashrom stolen.bin").contains("Protected path"));
        assertTrue(new File(usr, "flashrom").isFile());
        assertFalse(new File(root.getParentFile(), "evil.txt").exists());

        // Las carpetas/archivos internos del sistema nunca se muestran con ls
        File appcenter = new File(root, "appcenter");
        File datastore = new File(root, "datastore");
        File error = new File(root, "error");
        assertTrue(appcenter.mkdirs());
        assertTrue(datastore.mkdirs());
        assertTrue(error.mkdirs());
        writeFile(new File(root, "profileInstalled"), "x");
        writeFile(new File(root, "generatefid.lock"), "x");
        new File(root, ".crashlytics.v3").mkdirs();
        writeFile(new File(root, "importado.bin"), "bin");
        String normalLs = run("ls");
        String allLs = run("ls -a");
        for (String sys : new String[] { "usr", "appcenter", "datastore", "error",
                "profileInstalled", "generatefid.lock", ".crashlytics.v3" }) {
            assertFalse("ls no debe mostrar " + sys, normalLs.contains(sys));
            assertFalse("ls -a no debe mostrar " + sys, allLs.contains(sys));
        }
        assertTrue(normalLs.contains("importado.bin"));
        assertFalse(run("ls usr").contains("flashrom"));
        assertTrue(run("cd usr").startsWith("Error: Invalid directory"));
        assertTrue(run("cd appcenter").startsWith("Error: Invalid directory"));
    }

    @Test
    public void flashromAndShorthands_areDelegated() throws Exception {
        String output = run("flashrom -p dummy:emulate=W25Q128FV -r \"my dump.bin\"");
        assertEquals("", output);
        assertEquals(1, callback.flashromCalls.size());
        String[] flashromTokens = callback.flashromCalls.get(0);
        assertEquals("flashrom", flashromTokens[0]);
        assertEquals("-p", flashromTokens[1]);
        assertEquals("dummy:emulate=W25Q128FV", flashromTokens[2]);
        assertEquals("-r", flashromTokens[3]);
        assertEquals("my dump.bin", flashromTokens[4]);
        assertEquals(root.getCanonicalFile(), callback.flashromWorkingDirs.get(0).getCanonicalFile());

        assertTrue(run("mkdir sub").contains("Directory created: sub"));
        assertTrue(run("cd sub").startsWith("~/sub"));
        run("read dump1.bin");
        assertEquals(2, callback.flashromCalls.size());
        String[] readTokens = callback.flashromCalls.get(1);
        assertEquals("read", readTokens[0]);
        assertEquals("dump1.bin", readTokens[1]);
        assertEquals(new File(root, "sub"), callback.flashromWorkingDirs.get(1));
    }

    @Test
    public void unknownCommandAndHistory_workAsExpected() throws Exception {
        String unknown = run("does-not-exist");
        assertTrue(unknown.contains("Command not found: does-not-exist"));
        assertEquals(127, callback.lastExitCode);

        run("pwd");
        run("ls");
        List<String> history = executor.getHistory();
        assertTrue(history.contains("pwd"));
        assertTrue(history.contains("ls"));
        String historyOutput = run("history");
        assertTrue(historyOutput.contains("pwd"));
        assertTrue(historyOutput.contains("ls"));
    }

    @Test
    public void flashromNativeFlags_areDelegatedWithoutRejection() throws Exception {
        run("flashrom -p dummy:emulate=W25Q128FV --wp-status");
        run("flashrom -p dummy --flash-name --flash-size");
        run("flashrom -p dummy -l layout.txt -i r1:part.bin -r");
        run("flashrom -p dummy -w bios.bin -n --progress");
        run("flashrom --help");
        run("flashrom -L");
        assertEquals(6, callback.flashromCalls.size());
        String[] wp = callback.flashromCalls.get(0);
        assertEquals("--wp-status", wp[3]);
        assertEquals("--flash-name", callback.flashromCalls.get(1)[3]);
        assertEquals("-l", callback.flashromCalls.get(2)[3]);
        assertEquals("-n", callback.flashromCalls.get(3)[5]);
    }

    @Test
    public void ch341eepromCommands_andAliases_areDelegated() throws Exception {
        run("ch341eeprom -s 24c256 -r dump.bin");
        assertEquals(1, callback.flashromCalls.size());
        assertEquals("ch341eeprom", callback.flashromCalls.get(0)[0]);
        assertEquals("-s", callback.flashromCalls.get(0)[1]);
        assertEquals("24c256", callback.flashromCalls.get(0)[2]);
        assertEquals(root.getCanonicalFile(), callback.flashromWorkingDirs.get(0).getCanonicalFile());

        run("./ch341eeprom -s 24c256 -w eeprom.bin");
        assertEquals(2, callback.flashromCalls.size());
        assertEquals("./ch341eeprom", callback.flashromCalls.get(1)[0]);

        run("ch341eeprom_bin -s 24c64 -V eeprom.bin");
        assertEquals(3, callback.flashromCalls.size());
        assertEquals("ch341eeprom_bin", callback.flashromCalls.get(2)[0]);

        String abs = new File(root, "tools/ch341eeprom").getAbsolutePath();
        run(abs + " -s 24c1024 -e");
        assertEquals(4, callback.flashromCalls.size());
        assertEquals(abs, callback.flashromCalls.get(3)[0]);
        assertEquals(root.getCanonicalFile(), callback.flashromWorkingDirs.get(3).getCanonicalFile());
    }

    @Test
    public void eepromCommands_rejectUnknownExecutables() {
        assertNull(EepromTool.fromCommand("flashrom"));
        assertNull(EepromTool.fromCommand("ch341eeprom.sh"));
        assertNull(EepromTool.fromCommand(""));
        assertNull(EepromTool.fromCommand(null));
    }

    @Test
    public void eepromTools_delegateAliasesAndRequireExactUsbIds() throws Exception {
        int count = 0;
        for (EepromTool tool : EepromTool.values()) {
            for (String alias : new String[]{tool.command, "./" + tool.command, tool.command + "_bin",
                    "/usr/bin/" + tool.library}) {
                run(alias + " -s 24c256 -r backup.bin");
                assertEquals(alias, callback.flashromCalls.get(count++)[0]);
                assertEquals(tool, EepromTool.fromCommand(alias));
            }
            assertNull(EepromTool.fromCommand(tool.command + ".sh"));
            // v2.0.0: CH347T/F (55db/55de) comparten ch347eeprom; FT232H/FT2232H/FT4232H comparten ft232heeprom
            assertEquals(tool == EepromTool.CH347T, tool.matches(0x1a86, 0x55de)); // CH347F
            assertEquals(tool == EepromTool.FT232H, tool.matches(0x0403, 0x6010)); // FT2232H
            assertEquals(tool == EepromTool.FT232H, tool.matches(0x0403, 0x6011)); // FT4232H
            assertFalse(tool.matches(0x1a86, 0x5523)); // CH341 UART
            assertFalse(tool.matches(0x0403, 0x6001)); // FT232R
            assertEquals(tool == EepromTool.CH341A, tool.matches(0x1a86, 0x5512));
            assertEquals(tool == EepromTool.CH347T, tool.matches(0x1a86, 0x55db));
            assertEquals(tool == EepromTool.FT232H, tool.matches(0x0403, 0x6014));
        }
        assertNull(EepromTool.fromCommand("ftdi_eeprom"));
    }

    @Test
    public void v2DirectEngines_areDelegatedWithQuotedPaths() throws Exception {
        run("minipro -p AT24C02C -r \"my chip dump.bin\"");
        run("memtool --family microwire --chip 93c46_x16 -r \"file 2.bin\"");
        run("avrdude -c usbasp -p m328p -U flash:r:avr.bin:r");
        run("espflasher --validate-map 0x1000:boot.bin");
        assertEquals(4, callback.flashromCalls.size());
        assertEquals("minipro", callback.flashromCalls.get(0)[0]);
        assertEquals("my chip dump.bin", callback.flashromCalls.get(0)[4]);
        assertEquals("memtool", callback.flashromCalls.get(1)[0]);
        assertEquals("file 2.bin", callback.flashromCalls.get(1)[6]);
        assertEquals("avrdude", callback.flashromCalls.get(2)[0]);
        assertEquals("espflasher", callback.flashromCalls.get(3)[0]);
    }

    @Test
    public void help_documentsAllEepromToolsInAllLocales() throws Exception {
        Locale previous = Locale.getDefault();
        Locale[] locales = {
                Locale.TRADITIONAL_CHINESE,
                Locale.SIMPLIFIED_CHINESE,
                Locale.forLanguageTag("es-ES"),
                Locale.US
        };
        try {
            for (Locale locale : locales) {
                Locale.setDefault(locale);
                String help = run("help");
                assertTrue("ch341eeprom missing in " + locale, help.contains("ch341eeprom"));
                assertTrue(help.contains("ch347eeprom"));
                assertTrue(help.contains("ft232heeprom"));
                assertTrue("24c1024 missing in " + locale, help.contains("24c1024"));
                assertTrue("arm64-v8a missing in " + locale, help.contains("arm64-v8a"));
                assertTrue("armeabi-v7a missing in " + locale, help.contains("armeabi-v7a"));
            }
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    public void interactiveCommands_areRejectedToAvoidFreezing() throws Exception {
        String vi = run("vi notas.txt");
        assertTrue(vi.toLowerCase(Locale.US).contains("interactive"));
        assertTrue(vi.contains("vi"));

        assertTrue(run("top").toLowerCase(Locale.US).contains("interactive"));
        assertTrue(run("ls | less").toLowerCase(Locale.US).contains("interactive"));
        assertTrue(run("sh").toLowerCase(Locale.US).contains("interactive"));
        assertTrue(run("logcat").toLowerCase(Locale.US).contains("interactive"));

        // No debe confundir argumentos o texto con un comando interactivo.
        assertEquals("vi\n", run("echo vi"));
    }

    @Test
    public void clear_requestsClearAndHelpListsCommands() throws Exception {
        run("clear");
        assertEquals(1, callback.clearCount);
        String help = run("help");
        assertTrue(help.contains("flashrom"));
        assertTrue(help.contains("ls"));
        assertTrue(help.contains("rm"));
        assertTrue(help.contains("clear"));
        assertTrue(help.contains("help"));
        assertTrue(help.contains("history"));
        assertTrue(help.contains("read"));
    }

    @Test
    public void help_usesChineseLocale() throws Exception {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.SIMPLIFIED_CHINESE);
            String help = run("help");
            assertTrue(help.contains("终端"));
            assertTrue(help.contains("flashrom"));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    public void cat_multipleFilesAndSizeLimit() throws Exception {
        writeFile(new File(root, "one.txt"), "one");
        writeFile(new File(root, "two.txt"), "two");
        String cat = run("cat one.txt two.txt");
        assertEquals("one\ntwo\n", cat);
        assertTrue(run("cat missing.txt").contains("No such file or directory"));
    }

    @Test
    public void setCurrentDir_rejectsOutsidePaths() throws Exception {
        File outside = temporaryFolder.newFolder("outside");
        assertFalse(executor.setCurrentDir(outside));
        assertTrue(executor.setCurrentDir(new File(root, ".")));
        assertNotNull(executor.getCurrentDir());
    }

    private void writeFile(File file, String content) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static class RecordingCallback implements TerminalExecutor.Callback {
        boolean canRemove = true;
        @Override public boolean canRemoveFiles() { return canRemove; }
        final StringBuilder out = new StringBuilder();
        final List<String[]> flashromCalls = new ArrayList<>();
        final List<File> flashromWorkingDirs = new ArrayList<>();
        final List<String[]> editorCalls = new ArrayList<>();
        final List<File> editorWorkingDirs = new ArrayList<>();
        volatile CountDownLatch nextLatch;
        volatile int lastExitCode = Integer.MIN_VALUE;
        volatile int clearCount = 0;

        String output() {
            synchronized (out) {
                return out.toString();
            }
        }

        @Override
        public void onOutput(String text) {
            synchronized (out) {
                out.append(text);
            }
        }

        @Override
        public void onClearRequested() {
            clearCount++;
        }

        @Override
        public void onWorkingDirectoryChanged(File dir) {
            // no-op en pruebas
        }

        @Override
        public void onFlashromCommand(String[] tokens, File workingDir) {
            flashromCalls.add(tokens);
            flashromWorkingDirs.add(workingDir);
        }

        @Override
        public void onEditorCommand(String editorCmd, String fileArg, File workingDir) {
            editorCalls.add(new String[]{editorCmd, fileArg});
            editorWorkingDirs.add(workingDir);
        }

        @Override
        public void onCommandFinished(int exitCode) {
            lastExitCode = exitCode;
            CountDownLatch latch = nextLatch;
            if (latch != null) {
                latch.countDown();
            }
        }
    }
}
