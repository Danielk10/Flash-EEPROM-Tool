package com.diamon.curso.core;

import com.diamon.curso.core.backend.MiniproBackend;
import com.diamon.curso.core.catalog.MiniproCatalog;
import com.diamon.curso.utils.AssetHelper;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MiniproIntegrationTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void extractGzipVerifiedValidatesRealCatalogsAndRejectsBadHash() throws Exception {
        File infoGz = new File("src/main/assets/minipro/infoic.xml.gz");
        File logicGz = new File("src/main/assets/minipro/logicic.xml.gz");
        assertTrue(infoGz.isFile());
        assertTrue(logicGz.isFile());

        File shareDir = tmp.newFolder("minipro_share");
        File infoXml = new File(shareDir, "infoic.xml");
        File logicXml = new File(shareDir, "logicic.xml");

        // Rechazar SHA-256 incorrecto sin dejar archivo corrupto
        try (FileInputStream in = new FileInputStream(logicGz)) {
            assertFalse(AssetHelper.extractGzipVerified(in, logicXml, "0000000000000000"));
        }
        assertFalse(logicXml.exists());

        // Simular archivo truncado previo y comprobar recuperación atómica
        try (FileOutputStream fos = new FileOutputStream(infoXml)) {
            fos.write("<truncated".getBytes(StandardCharsets.UTF_8));
        }
        assertFalse(AssetHelper.verifyFileSha256(infoXml, AssetHelper.MINIPRO_INFOIC_SHA256));

        try (FileInputStream in = new FileInputStream(infoGz)) {
            assertTrue(AssetHelper.extractGzipVerified(in, infoXml, AssetHelper.MINIPRO_INFOIC_SHA256));
        }
        try (FileInputStream in = new FileInputStream(logicGz)) {
            assertTrue(AssetHelper.extractGzipVerified(in, logicXml, AssetHelper.MINIPRO_LOGICIC_SHA256));
        }
        assertTrue(AssetHelper.verifyFileSha256(infoXml, AssetHelper.MINIPRO_INFOIC_SHA256));
        assertTrue(AssetHelper.verifyFileSha256(logicXml, AssetHelper.MINIPRO_LOGICIC_SHA256));

        // Simular asset ya descomprimido por AAPT2 (sin cabecera GZIP)
        File logicPlainCopy = new File(shareDir, "logicic_plain.xml");
        try (FileInputStream in = new FileInputStream(logicXml)) {
            assertTrue(AssetHelper.extractGzipVerified(in, logicPlainCopy, AssetHelper.MINIPRO_LOGICIC_SHA256));
        }
        assertTrue(AssetHelper.verifyFileSha256(logicPlainCopy, AssetHelper.MINIPRO_LOGICIC_SHA256));

        // Búsqueda SAX por modelo de programador en los catálogos reales
        List<MiniproCatalog.ChipInfo> iiHits = MiniproCatalog.searchInfoIc(infoXml, "TL866II+", "AT24C02C", 10);
        assertFalse("AT24C02C must exist in TL866II+ catalog", iiHits.isEmpty());

        List<MiniproCatalog.ChipInfo> t76Hits = MiniproCatalog.searchInfoIc(infoXml, "T76", "W25Q80", 10);
        assertFalse("W25Q80 must exist in T76 catalog", t76Hits.isEmpty());
        assertTrue("T76 chips must report algorithm.xml requirement", t76Hits.get(0).requiresExternalAlgorithm);

        try (FileInputStream lin = new FileInputStream(logicXml)) {
            List<MiniproCatalog.ChipInfo> logicHits = MiniproCatalog.searchLogicIc(lin, "7400", 10);
            assertFalse("7400 must exist in logicic.xml", logicHits.isEmpty());
        }
    }

    @Test(expected = IOException.class)
    public void miniproCatalogThrowsCleanlyOnTruncatedXml() throws Exception {
        byte[] bad = "<infoic><database type=\"INFOIC2PLUS\"><ic name=\"AT24C02\"".getBytes(StandardCharsets.UTF_8);
        MiniproCatalog.searchInfoIc(new ByteArrayInputStream(bad), "TL866II+", "AT24", 10);
    }

    @Test
    public void miniproBackendParsesModelsBlocksDangerousFlagsAndBuildsCorrectVerifyFlags() throws Exception {
        assertEquals("TL866II+", MiniproBackend.parseProgrammerProbe("tl866ii: TL866II+\n"));
        assertEquals("T48", MiniproBackend.parseProgrammerProbe("t48: T48\n"));
        assertEquals("T56", MiniproBackend.parseProgrammerProbe("t56: T56\n"));
        assertEquals("T76", MiniproBackend.parseProgrammerProbe("t76: T76\n"));
        assertEquals("TL866A", MiniproBackend.parseProgrammerProbe("tl866a: TL866A\n"));
        assertEquals("TL866CS", MiniproBackend.parseProgrammerProbe("tl866a: TL866CS\n"));

        // Bloqueo de flags peligrosos y sobrescritura de XML
        assertNotNull(MiniproBackend.validateCustomArgs(Arrays.asList("--infoic", "/sdcard/evil.xml")));
        assertNotNull(MiniproBackend.validateCustomArgs(Arrays.asList("-F", "firmware.dat")));
        assertNotNull(MiniproBackend.validateCustomArgs(Arrays.asList("-P", "-p", "AT24C02")));
        assertNull(MiniproBackend.validateCustomArgs(Arrays.asList("-p", "AT24C02C", "-r", "dump.bin")));

        // Verificar semántica real de MiniPro: -m es verify, -v es skip verify en escritura
        File share = tmp.newFolder("share");
        File img = tmp.newFile("img.bin");
        OperationRequest writeNoVerify = new OperationRequest.Builder(CapabilityRegistry.ENGINE_MINIPRO, OperationType.WRITE)
                .chipName("AT24C02C")
                .targetFile(img)
                .verifyAfterWrite(false)
                .build();
        List<String> wArgs = MiniproBackend.buildArgs(writeNoVerify, share);
        assertTrue(wArgs.contains("-w"));
        assertTrue(wArgs.contains("-v"));

        OperationRequest verifyReq = new OperationRequest.Builder(CapabilityRegistry.ENGINE_MINIPRO, OperationType.VERIFY)
                .chipName("AT24C02C")
                .targetFile(img)
                .build();
        List<String> vArgs = MiniproBackend.buildArgs(verifyReq, share);
        assertTrue(vArgs.contains("-m"));
        assertFalse(vArgs.contains("-v"));
    }
}
