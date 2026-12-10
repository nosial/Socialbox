package net.nosial.socialbox.classes.cryptography;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TotpTest
{
    private static final byte[] SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    public void testVectors()
    {
        assertEquals("287082", Totp.generate(SECRET, 59));
        assertEquals("081804", Totp.generate(SECRET, 1111111109));
        assertEquals("005924", Totp.generate(SECRET, 1234567890));
    }

    @Test
    public void testVerifyWindow()
    {
        long now = 1_700_000_000L;
        assertTrue(Totp.verify(SECRET, Totp.generate(SECRET, now), now));
        assertTrue(Totp.verify(SECRET, Totp.generate(SECRET, now - Totp.PERIOD), now));
        assertFalse(Totp.verify(SECRET, Totp.generate(SECRET, now - 3L * Totp.PERIOD), now));
        assertFalse(Totp.verify(SECRET, "12345", now));
    }

    @Test
    public void testBase32()
    {
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", Totp.base32Encode(SECRET));
        assertArrayEquals(SECRET, Totp.base32Decode("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"));
    }
}
