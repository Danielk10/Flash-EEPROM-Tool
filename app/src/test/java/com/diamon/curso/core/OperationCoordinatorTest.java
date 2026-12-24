package com.diamon.curso.core;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class OperationCoordinatorTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void enforcesSinglePhysicalOperationAndUsbGenerationInvalidation() {
        OperationCoordinator coord = new OperationCoordinator();
        long gen1 = coord.onUsbConnected("1a86:5512#1");
        OperationRequest req1 = new OperationRequest.Builder(CapabilityRegistry.ENGINE_FLASHROM, OperationType.READ)
                .deviceInstance("1a86:5512#1", gen1)
                .build();
        assertTrue(coord.isUsbSessionStillValid(req1));

        OperationCoordinator.ActiveSession s1 = coord.tryReserve(req1);
        assertNotNull(s1);
        assertTrue(coord.isBusy());
        // Segundo intento concurrente (p. ej. terminal mientras corre la UI) debe bloquearse
        assertNull(coord.tryReserve(req1));

        // Desconexión invalida la generación USB
        coord.onUsbDisconnected();
        assertTrue(s1.disconnectedDuringOp);
        assertFalse(coord.isUsbSessionStillValid(req1));

        coord.finishSession(s1, new OperationResult.Builder(req1.sessionId, OperationResult.Status.INTERRUPTED_DISCONNECTED).build());
        assertFalse(coord.isBusy());
    }

    @Test
    public void comparesFilesChecksErasedAndFreezesWriteInput() throws Exception {
        File a = tmp.newFile("a.bin");
        File b = tmp.newFile("b.bin");
        byte[] data = new byte[4096];
        Arrays.fill(data, (byte) 0xFF);
        try (FileOutputStream fos = new FileOutputStream(a)) { fos.write(data); }
        try (FileOutputStream fos = new FileOutputStream(b)) { fos.write(data); }

        assertEquals(-1L, OperationCoordinator.compareFilesFirstMismatch(a, b));
        assertEquals(-1L, OperationCoordinator.verifyErasedFile(a, 0xFF));
        assertEquals(-1L, OperationCoordinator.verifyDualReadConsistency(a, b));

        data[2049] = 0x42;
        try (FileOutputStream fos = new FileOutputStream(b)) { fos.write(data); }
        assertEquals(2049L, OperationCoordinator.compareFilesFirstMismatch(a, b));
        assertEquals(2049L, OperationCoordinator.verifyErasedFile(b, 0xFF));

        OperationRequest req = new OperationRequest.Builder(CapabilityRegistry.ENGINE_CH341EEPROM, OperationType.WRITE)
                .family(MemoryFamily.I2C_EEPROM)
                .targetFile(a)
                .expectedBytes(4096L)
                .build();
        OperationRequest frozen = OperationCoordinator.freezeInputForWrite(req, tmp.newFolder("staging"));
        assertNotNull(frozen.frozenInputFile);
        assertTrue(frozen.frozenInputFile.isFile());
        assertEquals(64, frozen.inputSha256.length());
    }

    @Test
    public void evaluatesCh341EepromSilentZeroExitAndStructuredEvents() throws Exception {
        OperationRequest readReq = new OperationRequest.Builder(CapabilityRegistry.ENGINE_CH341EEPROM, OperationType.READ)
                .family(MemoryFamily.I2C_EEPROM)
                .expectedBytes(256L)
                .build();

        // Caso crítico: exitCode=0 pero error en texto
        OperationResult errRes = OperationCoordinator.evaluateCh341EepromResult(
                readReq, 0, "Couldnt open device [1a86:5512]", null, 256L, 10L);
        assertFalse(errRes.isSuccess());
        assertEquals(OperationResult.Status.FAILED, errRes.status);

        // Archivo previo sin confirmación de escritura en stdout
        File stale = tmp.newFile("stale.bin");
        try (FileOutputStream fos = new FileOutputStream(stale)) { fos.write(new byte[256]); }
        OperationResult staleRes = OperationCoordinator.evaluateCh341EepromResult(
                readReq, 0, "No confirmation line", stale, 256L, 10L);
        assertFalse(staleRes.isSuccess());

        // Lectura válida confirmada con tamaño exacto
        OperationResult okRes = OperationCoordinator.evaluateCh341EepromResult(
                readReq, 0, "Wrote [256] bytes to file [stale.bin]", stale, 256L, 15L);
        assertTrue(okRes.isSuccess());
        assertEquals(OperationResult.Status.READ_COMPLETE, okRes.status);
        assertEquals(256L, okRes.actualBytes);

        // Mismatch con offset
        OperationRequest verReq = new OperationRequest.Builder(CapabilityRegistry.ENGINE_CH341EEPROM, OperationType.VERIFY).build();
        OperationResult misRes = OperationCoordinator.evaluateCh341EepromResult(
                verReq, 0, "Verification failed at offset [128]", null, 256L, 12L);
        assertEquals(OperationResult.Status.MISMATCH_FOUND, misRes.status);
        assertEquals(128L, misRes.firstMismatchOffset);

        // Evento estructurado @@EVT y saneado de log
        OperationCoordinator.ProgressEvent evt = OperationCoordinator.parseStructuredEvent(
                "@@EVT phase=write done=4096 total=16384 code=PROGRESS");
        assertNotNull(evt);
        assertEquals("write", evt.phase);
        assertEquals(25, evt.percent());

        String sanitized = OperationCoordinator.sanitizeLogForShare(
                "File /data/user/0/com.diamon.curso/files/dump.bin Serial: ABCDEF123456",
                new File("/data/user/0/com.diamon.curso/files"));
        assertFalse(sanitized.contains("ABCDEF123456"));
        assertFalse(sanitized.contains("/data/user/0/"));
    }
}
