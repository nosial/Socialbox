package net.nosial.socialbox.classes.encoding;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class LpReaderTest
{
    @Test
    public void testRoundTrip()
    {
        byte[] data = new LpWriter().str("socialbox").integer(-7L).lp(new byte[]{1, 2, 3}).lp(new byte[0]).toByteArray();
        LpReader reader = new LpReader(data);
        assertEquals("socialbox", reader.str());
        assertEquals(-7L, reader.integer());
        assertArrayEquals(new byte[]{1, 2, 3}, reader.lp());
        assertArrayEquals(new byte[0], reader.lp());
        assertFalse(reader.hasRemaining());
    }

    @Test
    public void testHostileLengths()
    {
        assertThrows(IllegalArgumentException.class, () -> new LpReader(new byte[]{0, 0, 0}).lp());
        assertThrows(IllegalArgumentException.class, () -> new LpReader(prefix(-1, 0)).lp());
        assertThrows(IllegalArgumentException.class, () -> new LpReader(prefix(Integer.MIN_VALUE, 0)).lp());
        assertThrows(IllegalArgumentException.class, () -> new LpReader(prefix(Integer.MAX_VALUE, 16)).lp());
        assertThrows(IllegalArgumentException.class, () -> new LpReader(prefix(5, 4)).lp());
        assertArrayEquals(new byte[4], new LpReader(prefix(4, 4)).lp());
    }

    @Test
    public void testIntegerLength()
    {
        assertThrows(IllegalArgumentException.class, () -> new LpReader(new LpWriter().lp(new byte[7]).toByteArray()).integer());
        assertThrows(IllegalArgumentException.class, () -> new LpReader(new LpWriter().lp(new byte[9]).toByteArray()).integer());
    }

    @Test
    public void testTrailingBytes()
    {
        byte[] data = ByteBuffer.allocate(4 + 2 + 1).putInt(2).put(new byte[]{9, 9}).put((byte) 1).array();
        LpReader reader = new LpReader(data);
        reader.lp();
        assertTrue(reader.hasRemaining());
    }

    /**
     * Creates a byte array containing a 4-byte integer representation of the given length
     * followed by a specified number of additional bytes.
     * <p>
     * The method allocates a byte array sized to fit the 4-byte integer and the additional
     * bytes. It writes the `length` as an integer to the start of the array and leaves the
     * rest of the array initialized to zero.
     *
     * @param length The integer value to write to the beginning of the byte array.
     * @param bytes  The number of additional bytes to allocate in the array after the integer.
     * @return A byte array containing the 4-byte representation of the `length` followed by
     *         the specified number of additional bytes.
     */
    private static byte[] prefix(int length, int bytes)
    {
        return ByteBuffer.allocate(4 + bytes).putInt(length).array();
    }
}
