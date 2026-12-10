package net.nosial.socialbox.objects.addresses;

import net.nosial.socialbox.exceptions.SocialboxException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PeerAddressTest
{
    @Test
    public void testValidAddresses()
    {
        assertEquals("john@example.com", PeerAddress.parse("john@example.com").toString());
        assertEquals("j.o-h_n@sub.example.com", PeerAddress.parse("j.o-h_n@sub.example.com").toString());
        assertTrue(PeerAddress.parse("host@example.com").isHost());
        assertTrue(PeerAddress.parse("admin@example.com").isReserved());
    }

    @Test
    public void testInvalidAddresses()
    {
        for(String address : new String[]{"john", "@example.com", "john@", "john@localhost", "jo..hn@example.com",
                ".john@example.com", "john-@example.com", "john@@example.com", "a".repeat(33) + "@example.com", "john@exa_mple.com"})
        {
            assertFalse(PeerAddress.isValid(address), address);
            assertThrows(SocialboxException.class, () -> PeerAddress.parse(address));
        }
    }
}
