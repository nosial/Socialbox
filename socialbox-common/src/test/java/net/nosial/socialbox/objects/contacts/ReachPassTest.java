package net.nosial.socialbox.objects.contacts;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.contacts.ReachPassType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reach passes (PROTOCOL.md section 14.3a). A pass is bound to its key, type and id, and a contact link carries one
 * exactly.
 */
public class ReachPassTest
{
    @Test
    public void testTokenBinding()
    {
        byte[] key = Cryptography.randomBytes(ReachPass.LENGTH);
        UUID uuid = Uuids.generate();
        ReachPass pass = ReachPass.create(key, ReachPassType.LINK, uuid, null);
        assertTrue(pass.isWellFormed());
        assertTrue(pass.matches(key));
        assertFalse(pass.matches(Cryptography.randomBytes(ReachPass.LENGTH)));
        assertFalse(new ReachPass(uuid, ReachPassType.CONTACT, pass.token(), null).matches(key));
        assertFalse(new ReachPass(Uuids.generate(), ReachPassType.LINK, pass.token(), null).matches(key));
    }

    @Test
    public void testContactLinkRoundTrip()
    {
        ReachPass pass = ReachPass.create(Cryptography.randomBytes(ReachPass.LENGTH), ReachPassType.LINK, Uuids.generate(), null);
        ContactLink link = new ContactLink(PeerAddress.parse("alice@coffee.com"), pass);
        ContactLink parsed = ContactLink.parse(link.toString());
        assertEquals(link.address(), parsed.address());
        assertEquals(pass.passUuid(), parsed.pass().passUuid());
        assertArrayEquals(pass.token(), parsed.pass().token());
        assertEquals(ReachPassType.LINK, parsed.pass().type());

        assertThrows(IllegalArgumentException.class, () -> ContactLink.parse("alice@coffee.com"));
        assertThrows(IllegalArgumentException.class, () -> ContactLink.parse("alice@coffee.com?pass=AAAA"));
        assertThrows(IllegalArgumentException.class, () -> ContactLink.parse("not an address?pass=" + link.toString().split("=")[1]));
        assertThrows(IllegalArgumentException.class, () -> ContactLink.parse("host@coffee.com?pass=" + link.toString().split("=")[1]));
    }
}
