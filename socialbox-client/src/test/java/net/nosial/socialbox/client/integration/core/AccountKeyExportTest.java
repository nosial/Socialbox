package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AccountKeyExportTest extends SocialboxTestCase
{
    @Test
    public void testExportedKeySignsIn()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        IdentityFile exported = IdentityFile.fromBytes(alice.client().exportIdentity(alice.identity()).export("passphrase"), "passphrase");
        assertFalse(exported.hostKeys().isEmpty());
        assertTrue(exported.logHead().seq() >= 0);

        SocialboxClient laptop = this.track(SocialboxClient.builder().identity(exported).challengeHandler(challengeHandler(null, null)).connect());
        assertTrue(laptop.getSessionState().authenticated());
        assertEquals(alice.address(), laptop.getSelf().address());
    }
}
