package net.nosial.socialbox.classes.encoding;

import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import org.junit.jupiter.api.Test;

import java.util.HexFormat;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class LpWriterTest
{
    private static final HexFormat HEX = HexFormat.of();

    @Test
    public void testEncodingVectors()
    {
        assertArrayEquals(HEX.parseHex("000000025342"), new LpWriter().str("SB").toByteArray());
        assertArrayEquals(HEX.parseHex("00000000"), new LpWriter().str("").toByteArray());
        assertArrayEquals(HEX.parseHex("000000080000000000000001"), new LpWriter().integer(1).toByteArray());
        assertArrayEquals(HEX.parseHex("00000008ffffffffffffffff"), new LpWriter().integer(-1).toByteArray());
        assertArrayEquals(HEX.parseHex("00000010000102030405060708090a0b0c0d0e0f"),
                new LpWriter().uuid(UUID.fromString("00010203-0405-0607-0809-0a0b0c0d0e0f")).toByteArray());

        TypedKey key = new TypedKey(Algorithm.ML_DSA_65, new byte[1952]);
        assertArrayEquals(HEX.parseHex("00000009" + "6d6c2d6473612d3635" + "000007a0" + "00".repeat(1952)), new LpWriter().key(key).toByteArray());
    }

    @Test
    public void testRoundTrip()
    {
        byte[] data = new LpWriter().str("SB test").integer(42).lp(new byte[]{1, 2, 3}).toByteArray();
        LpReader reader = new LpReader(data);
        assertEquals("SB test", reader.str());
        assertEquals(42, reader.integer());
        assertArrayEquals(new byte[]{1, 2, 3}, reader.lp());
    }
}
