package com.diamon.curso.core;

import com.diamon.curso.core.catalog.ChipCatalog;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class ChipCatalogTest {

    @Test
    public void assetsCatalogMatchesSingleSourceAndHasNoDuplicates() throws Exception {
        File assetJson = new File("src/main/assets/catalog/chips_catalog.json");
        File toolsJson = new File("../tools/catalog/chips_catalog.json");
        assertTrue(assetJson.isFile());
        assertTrue(toolsJson.isFile());

        String aText = new String(Files.readAllBytes(assetJson.toPath()), StandardCharsets.UTF_8);
        String tText = new String(Files.readAllBytes(toolsJson.toPath()), StandardCharsets.UTF_8);
        assertEquals("assets chips_catalog.json must stay identical to tools/catalog/chips_catalog.json", tText, aText);

        ChipCatalog catalog;
        try (FileInputStream in = new FileInputStream(assetJson)) {
            catalog = ChipCatalog.load(in);
        }
        assertTrue("Catalog should contain >= 30 chips", catalog.getAll().size() >= 30);

        // Verificar alias sin distinguir mayúsculas
        assertNotNull(catalog.findExact("AT24C256", MemoryFamily.I2C_EEPROM));
        assertNotNull(catalog.findExact("24lc1025", MemoryFamily.I2C_EEPROM));
        assertNotNull(catalog.findExact("93c46_x16", MemoryFamily.MICROWIRE_EEPROM));
        assertNotNull(catalog.findExact("at45db041e", MemoryFamily.DATAFLASH));
        assertNotNull(catalog.findExact("w25n01gv", MemoryFamily.SPI_NAND));
        assertNotNull(catalog.findExact("m328p", MemoryFamily.AVR_MCU));
        assertNotNull(catalog.findExact("esp32-s3", MemoryFamily.ESP_FIRMWARE));
    }

    @Test
    public void eeprom24lc1025Vs24c1024BankAddressingIsExact() throws Exception {
        File assetJson = new File("src/main/assets/catalog/chips_catalog.json");
        ChipCatalog catalog;
        try (FileInputStream in = new FileInputStream(assetJson)) {
            catalog = ChipCatalog.load(in);
        }

        ChipCatalog.ChipProfile lc1025 = catalog.findById("microchip.24lc1025");
        assertNotNull(lc1025);
        assertEquals(131072L, lc1025.capacityBytes);
        assertEquals(0x50, lc1025.computeI2cAddress7(0, 0x50));
        assertEquals(0x50, lc1025.computeI2cAddress7(65535, 0x50));
        assertEquals(0x54, lc1025.computeI2cAddress7(65536, 0x50));
        assertEquals(0x54, lc1025.computeI2cAddress7(131071, 0x50));

        ChipCatalog.ChipProfile c1024 = catalog.findById("generic.24c1024");
        assertNotNull(c1024);
        assertEquals(0x50, c1024.computeI2cAddress7(0, 0x50));
        assertEquals(0x51, c1024.computeI2cAddress7(65536, 0x50));
    }

    @Test
    public void generatedCHeadersMatchCatalogModels() throws Exception {
        File eepromHeader = new File("../tools/eeprom24/generated_profiles.h");
        File memtoolHeader = new File("../tools/memtool/generated_memtool_profiles.h");
        assertTrue(eepromHeader.isFile());
        assertTrue(memtoolHeader.isFile());

        String eh = new String(Files.readAllBytes(eepromHeader.toPath()), StandardCharsets.UTF_8);
        assertTrue(eh.contains("\"24c01\""));
        assertTrue(eh.contains("\"24c1024\""));
        assertTrue(eh.contains("\"24lc1025\""));

        String mh = new String(Files.readAllBytes(memtoolHeader.toPath()), StandardCharsets.UTF_8);
        assertTrue(mh.contains("\"25lc256\""));
        assertTrue(mh.contains("\"93c46_x16\""));
        assertTrue(mh.contains("\"at45db041e\""));
        assertTrue(mh.contains("\"w25n01gv\""));
    }
}
