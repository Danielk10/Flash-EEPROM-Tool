package com.diamon.curso.core;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class CapabilityRegistryTest {

    @Test
    public void resolvesUsbCollisionsCorrectly() {
        // 2e8a:0003 es RP2040 BOOTSEL, nunca serprog
        DeviceProfile bootsel = CapabilityRegistry.resolveUsbDevice(0x2e8a, 0x0003, "RP2 Boot", false);
        assertNotNull(bootsel);
        assertTrue(bootsel.isBootloaderMode);
        assertEquals(DeviceProfile.Role.BOOTLOADER, bootsel.role);
        assertEquals("rp2040_bootsel", bootsel.firmwareAssistantHint);

        // Pico ejecutando firmware NO debe tratarse como MiniPro
        DeviceProfile picoSdk = CapabilityRegistry.resolveUsbDevice(0x2e8a, 0x000a, "Pico", false);
        assertNotNull(picoSdk);
        assertFalse(picoSdk.isBootloaderMode);
        assertFalse(CapabilityRegistry.ENGINE_MINIPRO.equals(picoSdk.defaultEngineId));

        // PICkit 2 (04d8:0033) es independiente de MiniPro (04d8:e11c)
        DeviceProfile pickit2 = CapabilityRegistry.resolveUsbDevice(0x04d8, 0x0033, "PICkit 2", false);
        assertNotNull(pickit2);
        assertEquals("pickit2_spi", pickit2.defaultFlashromProgrammer);
        assertEquals(CapabilityRegistry.ENGINE_FLASHROM, pickit2.defaultEngineId);

        // MiniPro TL866II+ bootloader (04d8:00e0)
        DeviceProfile tlBoot = CapabilityRegistry.resolveUsbDevice(0x04d8, 0x00e0, "TL866II+ Boot", false);
        assertNotNull(tlBoot);
        assertTrue(tlBoot.isBootloaderMode);

        // XGecu a466:0a53 requiere sondeo minipro -k tras permiso
        DeviceProfile xgecu = CapabilityRegistry.resolveUsbDevice(0xa466, 0x0a53, "XGecu", false);
        assertNotNull(xgecu);
        assertEquals(DeviceProfile.Role.UNIVERSAL_PROGRAMMER, xgecu.role);
        assertTrue(xgecu.requiresPostPermissionProbe);

        // AVR USB directo
        DeviceProfile usbasp = CapabilityRegistry.resolveUsbDevice(0x16c0, 0x05dc, "USBasp", false);
        assertNotNull(usbasp);
        assertEquals(CapabilityRegistry.ENGINE_AVRDUDE, usbasp.defaultEngineId);
        assertTrue(usbasp.supportsFamily(MemoryFamily.AVR_MCU));
    }

    @Test
    public void ftdiChannelsAndCh347MicrowireRulesEnforced() {
        DeviceProfile ft4232h = CapabilityRegistry.resolveUsbDevice(0x0403, 0x6011, "FT4232H", false);
        assertNotNull(ft4232h);
        assertTrue(ft4232h.isChannelValid("A"));
        assertTrue(ft4232h.isChannelValid("B"));
        assertFalse(ft4232h.isChannelValid("C"));
        assertFalse(ft4232h.isChannelValid("D"));

        DeviceProfile ch347t = CapabilityRegistry.resolveUsbDevice(0x1a86, 0x55db, "CH347T", false);
        assertNotNull(ch347t);
        assertTrue(ch347t.supportsFamily(MemoryFamily.I2C_EEPROM));
        assertTrue(ch347t.supportsFamily(MemoryFamily.SPI_EEPROM));
        assertFalse(ch347t.supportsFamily(MemoryFamily.MICROWIRE_EEPROM));

        DeviceProfile ch341a = CapabilityRegistry.resolveUsbDevice(0x1a86, 0x5512, "CH341A", false);
        assertNotNull(ch341a);
        assertTrue(ch341a.supportsFamily(MemoryFamily.MICROWIRE_EEPROM));
    }

    @Test
    public void deviceFilterXmlDecimalValuesMatchHexRegistry() throws Exception {
        File xmlFile = new File("src/main/res/xml/device_filter.xml");
        assertTrue("Missing device_filter.xml: " + xmlFile.getAbsolutePath(), xmlFile.isFile());

        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile);
        NodeList nodes = doc.getElementsByTagName("usb-device");
        assertTrue("Expected usb-device entries in device_filter.xml", nodes.getLength() > 40);

        Set<String> xmlKeys = new HashSet<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            Element el = (Element) nodes.item(i);
            int vid = Integer.parseInt(el.getAttribute("vendor-id"));
            String pidAttr = el.getAttribute("product-id");
            String key = (pidAttr == null || pidAttr.isEmpty())
                    ? String.format(Locale.US, "%04x:*", vid)
                    : String.format(Locale.US, "%04x:%04x", vid, Integer.parseInt(pidAttr));
            assertTrue("Duplicate entry in device_filter.xml: " + key, xmlKeys.add(key));
        }

        // Todos los VID/PID clave de CapabilityRegistry deben estar representados en device_filter.xml
        for (CapabilityRegistry.UsbIdPair pair : CapabilityRegistry.getKnownUsbFilterIds()) {
            String exact = pair.hexKey();
            String wildcard = String.format(Locale.US, "%04x:*", pair.vendorId);
            assertTrue("device_filter.xml missing " + exact + " (" + pair.label + ")",
                    xmlKeys.contains(exact) || xmlKeys.contains(wildcard));
        }
    }
}
