package net.nosial.socialbox.classes.encoding;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class Base64UrlTest
{
    @Test
    public void testRoundTrip()
    {
        for(int length = 0; length < 70; length++)
        {
            byte[] data = new byte[length];
            for(int i = 0; i < length; i++)
            {
                data[i] = (byte) (i * 37 + length);
            }

            String encoded = Base64Url.encode(data);
            assertEquals(-1, encoded.indexOf('='));
            assertEquals(-1, encoded.indexOf('+'));
            assertEquals(-1, encoded.indexOf('/'));
            assertArrayEquals(data, Base64Url.decode(encoded));
        }
    }

    @Test
    public void testOnlyCanonicalSpellings()
    {
        assertArrayEquals(new byte[]{(byte) 0xfb, (byte) 0xff}, Base64Url.decode("-_8"));
        for(String bad : new String[]{"AA==", "AAE=", "+/8", "AA A", "AA\n", "AB", "AAB", "A", "!!!!"})
        {
            assertThrows(IllegalArgumentException.class, () -> Base64Url.decode(bad), bad);
        }

        assertThrows(IllegalArgumentException.class, () -> Base64Url.decode(null));
    }
}
