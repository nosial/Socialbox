package net.nosial.socialbox.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class UuidsTest
{
    private static final byte[] SALT = Cryptography.randomBytes(32);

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
    public void testFileUuidsCarryTheirOwner()
    {
        byte[] alice = Uuids.fileOwner(new byte[]{1, 2, 3}, SALT);
        byte[] mallory = Uuids.fileOwner(new byte[]{4, 5, 6}, SALT);
        UUID file = Uuids.file(alice);
        assertEquals(8, file.version());
        assertEquals(2, file.variant());
        assertTrue(Uuids.isFileOf(file, alice));
        assertFalse(Uuids.isFileOf(file, mallory));
        assertFalse(Uuids.isFileOf(file, Uuids.fileOwner("#lounge@coffee.com")));
        assertFalse(Uuids.isFileOf(Uuids.generate(), alice));
        assertNotEquals(file, Uuids.file(alice));
        assertFalse(Uuids.isFileOf(file, Uuids.fileOwner(new byte[]{1, 2, 3}, new byte[32])), "nobody without the salt finds the owner");

        assertFalse(Uuids.isFileOf(new UUID(file.getMostSignificantBits(), 0x80L << 56 | 1), alice));
        for(int i = 0; i < 1000; i++)
        {
            assertTrue(Uuids.isFileOf(Uuids.file(alice), alice));
        }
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
