package com.diamon.curso.utils;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HexEndianUtilsTest {

    @Test
    public void word16_littleAndBigEndian() {
        byte[] leBytes = new byte[] { 0x34, 0x12 };
        assertEquals(0x1234L, HexEndianUtils.bytesToLong(leBytes, true));
        assertEquals(0x3412L, HexEndianUtils.bytesToLong(leBytes, false));
    }

    @Test
    public void dword32_littleAndBigEndian() {
        byte[] leBytes = new byte[] { 0x78, 0x56, 0x34, 0x12 };
        assertEquals(0x12345678L, HexEndianUtils.bytesToLong(leBytes, true));
        assertEquals(0x78563412L, HexEndianUtils.bytesToLong(leBytes, false));
    }

    @Test
    public void longToBytes_emitsExpectedByteOrder() {
        assertArrayEquals(new byte[] { 0x78, 0x56, 0x34, 0x12 },
                HexEndianUtils.longToBytes(0x12345678L, true, 4));
        assertArrayEquals(new byte[] { 0x12, 0x34, 0x56, 0x78 },
                HexEndianUtils.longToBytes(0x12345678L, false, 4));
        assertArrayEquals(new byte[] { 0x34, 0x12 },
                HexEndianUtils.longToBytes(0x1234L, true, 2));
        assertArrayEquals(new byte[] { 0x12, 0x34 },
                HexEndianUtils.longToBytes(0x1234L, false, 2));
    }

    @Test
    public void roundTrip_allWidthsAndEndianness() {
        for (int width : new int[] { 1, 2, 4 }) {
            long max = HexEndianUtils.maxValueForWidth(width);
            long sample = Math.min(0x12345678L, max);
            for (boolean little : new boolean[] { true, false }) {
                byte[] bytes = HexEndianUtils.longToBytes(sample, little, width);
                assertEquals(width, bytes.length);
                assertEquals(sample, HexEndianUtils.bytesToLong(bytes, little));
            }
        }
    }

    @Test
    public void formatHexWidth_padsToSelectedWidth() {
        assertEquals("0F", HexEndianUtils.formatHexWidth(0x0FL, 1));
        assertEquals("1234", HexEndianUtils.formatHexWidth(0x1234L, 2));
        assertEquals("000000FF", HexEndianUtils.formatHexWidth(0xFFL, 4));
        assertEquals("FFFFFFFF", HexEndianUtils.formatHexWidth(
                HexEndianUtils.maxValueForWidth(4), 4));
    }

    @Test
    public void parseHex_acceptsPrefixAndSpaces() {
        assertEquals(0xABL, HexEndianUtils.parseHex("AB"));
        assertEquals(0x1234L, HexEndianUtils.parseHex("0x1234"));
        assertEquals(0xFFL, HexEndianUtils.parseHex(" 0X FF "));
    }
}
