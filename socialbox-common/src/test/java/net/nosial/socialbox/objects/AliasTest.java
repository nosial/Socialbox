package net.nosial.socialbox.objects;

import net.nosial.socialbox.enums.ProtocolConstant;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AliasTest
{
    @Test
    public void testAddressesAreOpaque()
    {
        assertTrue(new Alias("+1 555 0100", "John", "sms").isWellFormed());
        assertTrue(new Alias("John Doe#1234", null, null).isWellFormed());
        assertFalse(new Alias("", "John", null).isWellFormed());
        assertFalse(new Alias(null, "John", null).isWellFormed());

        // What looks like an address of this network is text like any other, so nothing about it is folded
        Alias alice = new Alias("Alice@Coffee.com", null, null);
        assertEquals("Alice@Coffee.com", alice.address());
        assertFalse(Alias.isSame(alice, new Alias("alice@coffee.com", null, null)));
        assertNotEquals(Alias.key(alice), Alias.key(new Alias("alice@coffee.com", null, null)));
    }

    @Test
    public void testIdentityIsNetworkAndAddress()
    {
        Alias john = new Alias("john", "John", "telegram");
        Alias renamed = new Alias("john", "Johnny", "telegram").withPicture(new Picture(UUID.randomUUID(), new byte[32], 100, null));
        assertTrue(Alias.isSame(john, renamed));
        assertEquals(Alias.key(john), Alias.key(renamed));
        assertTrue(Alias.isKey(Alias.key(john)));

        assertFalse(Alias.isSame(john, new Alias("john", "John", "irc")));
        assertNotEquals(Alias.key(john), Alias.key(new Alias("john", "John", "irc")));
        assertNotEquals(Alias.key(new Alias("bc", null, "a")), Alias.key(new Alias("c", null, "ab")));

        assertNull(Alias.key(null));
        assertTrue(Alias.isSame(null, null));
        assertFalse(Alias.isSame(john, null));
        assertFalse(Alias.isKey("john"));
    }

    @Test
    public void testPicturesAreSmallAndUnsealed()
    {
        Alias john = new Alias("john", "John", "telegram");
        long largest = ProtocolConstant.MAX_ALIAS_PICTURE_SIZE.getValue();
        assertTrue(john.withPicture(new Picture(UUID.randomUUID(), new byte[32], largest, null)).isWellFormed());
        assertFalse(john.withPicture(new Picture(UUID.randomUUID(), new byte[32], largest + 1, null)).isWellFormed());
        assertFalse(john.withPicture(new Picture(UUID.randomUUID(), new byte[32], 100, new byte[32])).isWellFormed());
    }
}
