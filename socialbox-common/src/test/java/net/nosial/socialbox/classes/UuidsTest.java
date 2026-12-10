package net.nosial.socialbox.classes;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class UuidsTest
{
    @Test
    public void testGenerate()
    {
        long before = System.currentTimeMillis();
        UUID first = Uuids.generate();
        UUID second = Uuids.generate();
        assertEquals(7, first.version());
        assertEquals(2, first.variant());
        assertNotEquals(first, second);
        assertTrue(Uuids.time(first) >= before && Uuids.time(first) <= System.currentTimeMillis());
        assertEquals(first, Uuids.of(Uuids.bytes(first)));
    }

    @Test
    public void testFromHash()
    {
        byte[] hash = new byte[32];
        hash[0] = 7;
        assertEquals(Uuids.fromHash(hash), Uuids.fromHash(hash.clone()));
        assertEquals(8, Uuids.fromHash(hash).version());
        assertFalse(Uuids.isValid(new UUID(0, 0)));
        assertFalse(Uuids.isValid(null));
    }
}
