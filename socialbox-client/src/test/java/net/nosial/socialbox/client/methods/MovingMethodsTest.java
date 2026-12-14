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
}
