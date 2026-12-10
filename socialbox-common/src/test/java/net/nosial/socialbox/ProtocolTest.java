package net.nosial.socialbox;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ProtocolTest
{
    @Test
    public void testParseVersion()
    {
        assertArrayEquals(new int[]{1, 0}, Protocol.parseVersion("1.0"));
        assertArrayEquals(new int[]{255, 7}, Protocol.parseVersion("255.007"));
        for(String bad : new String[]{null, "", "1", "1.", ".1", "1..0", "1.0.0", "256.0", "1.256", "1000.0", "a.0", "-1.0", "+1.0",
                " 1.0", "1.0 ", "١.0"})
        {
            assertThrows(IllegalArgumentException.class, () -> Protocol.parseVersion(bad), String.valueOf(bad));
        }
    }

    @Test
    public void testCompatible()
    {
        assertTrue(Protocol.isCompatible("1.9"));
        assertFalse(Protocol.isCompatible("2.0"));
        assertFalse(Protocol.isCompatible("1.x"));
    }
}
