package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.exceptions.SocialboxException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class MovingMethodsTest
{
    @Test
    public void testRecoveryCodeRoundTrip()
    {
        byte[] seed = new byte[32];
        for(int i = 0; i < seed.length; i++)
        {
            seed[i] = (byte) (i * 7);
        }

        String code = MovingMethods.formatCode(seed);
        assertEquals(52, code.replace(" ", "").length());
        assertEquals(12, code.chars().filter(c -> c == ' ').count());
        assertArrayEquals(seed, MovingMethods.parseCode(code.toLowerCase()));
        assertThrows(SocialboxException.class, () -> MovingMethods.parseCode("ABCD EFGH"));
    }

    @Test
    public void testMalformedCodesAreRefused()
    {
        String code = MovingMethods.formatCode(new byte[32]);
        assertThrows(SocialboxException.class, () -> MovingMethods.parseCode(null));
        assertThrows(SocialboxException.class, () -> MovingMethods.parseCode(""));
        assertThrows(SocialboxException.class, () -> MovingMethods.parseCode(code.replace(code.charAt(0), '0')), "0 is not base32");
        assertThrows(SocialboxException.class, () -> MovingMethods.parseCode(code.substring(0, code.length() - 1) + "!"));
        assertThrows(SocialboxException.class, () -> MovingMethods.parseCode(code + "AAAA"), "too long");
        assertThrows(SocialboxException.class, () -> MovingMethods.parseCode(code.substring(0, code.length() - 4)), "too short");
        assertThrows(SocialboxException.class, () -> MovingMethods.parseCode(code.replace(" ", "\u200B")), "hidden characters");
    }

    @Test
    public void testSeparatorsAreIgnored()
    {
        byte[] seed = new byte[32];
        seed[31] = 1;
        String code = MovingMethods.formatCode(seed);
        assertArrayEquals(seed, MovingMethods.parseCode(code.replace(" ", "-")));
        assertArrayEquals(seed, MovingMethods.parseCode(code.replace(" ", "")));
        assertArrayEquals(seed, MovingMethods.parseCode("  " + code.replace(" ", "  ") + " "));
    }
}
