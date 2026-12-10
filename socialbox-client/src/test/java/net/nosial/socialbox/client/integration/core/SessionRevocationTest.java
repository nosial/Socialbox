package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.exceptions.VerificationException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionRevocationTest extends SocialboxTestCase
{
    @Test
    public void testInvalidRevocations()
    {
        TestUser user = this.register("badrevoke", TestServers.COFFEE);
        TestUser other = this.register("other", TestServers.COFFEE);
        IdentityFile forger = IdentityFile.generate(user.address());
        assertVerification(VerificationException.Reason.LOG_INVALID, () -> user.client().settings().revokeSession(forger,
                user.client().getSessionIdentity().signingKeyPair().publicKey()));
        assertVerification(VerificationException.Reason.LOG_INVALID, () -> user.client().settings().revokeSession(user.identity(),
                other.client().getSessionIdentity().signingKeyPair().publicKey()));
        assertTrue(user.client().ping());
        assertTrue(other.client().ping());
    }
}
