package com.diamon.curso.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ProToolPolicyTest {

    @Test
    public void requiresPro_detectsWriteProtectionFlags() {
        assertTrue(ProToolPolicy.requiresPro(new String[]{"-p", "ch341a_spi", "--wp-disable"}));
        assertTrue(ProToolPolicy.requiresPro(new String[]{"--wp-enable"}));
        assertTrue(ProToolPolicy.requiresPro(new String[]{"--wp-range=0,0"}));
        assertTrue(ProToolPolicy.requiresPro(new String[]{"--wp-region", "bios"}));
        assertFalse(ProToolPolicy.requiresPro(new String[]{"-p", "dummy", "-r", "bios.bin"}));
        assertFalse(ProToolPolicy.requiresPro(new String[]{"--wp-status"}));
        assertFalse(ProToolPolicy.requiresPro(null));
    }

    @Test
    public void isWriteOperation_detectsShortAndLongWrite() {
        assertTrue(ProToolPolicy.isWriteOperation(new String[]{"-p", "dummy", "-w", "a.bin"}));
        assertTrue(ProToolPolicy.isWriteOperation(new String[]{"--write", "a.bin"}));
        assertTrue(ProToolPolicy.isWriteOperation(new String[]{"--write=a.bin"}));
        assertFalse(ProToolPolicy.isWriteOperation(new String[]{"-p", "dummy", "-r", "a.bin"}));
        assertFalse(ProToolPolicy.isWriteOperation(null));
    }

    @Test
    public void findWriteSourcePath_findsFileAfterWriteOrInclude() {
        assertEquals("bios.bin", ProToolPolicy.findWriteSourcePath(
                new String[]{"-p", "dummy", "-w", "bios.bin"}));
        assertEquals("a.bin", ProToolPolicy.findWriteSourcePath(
                new String[]{"--write=a.bin"}));
        assertEquals("region1.bin", ProToolPolicy.findWriteSourcePath(
                new String[]{"-p", "dummy", "-l", "layout.txt", "-i", "r1:region1.bin", "-w"}));
        assertNull(ProToolPolicy.findWriteSourcePath(
                new String[]{"-p", "dummy", "-w", "-n"}));
        assertNull(ProToolPolicy.findWriteSourcePath(
                new String[]{"-p", "dummy", "-r", "bios.bin"}));
    }
}
