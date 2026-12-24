package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionExportTest extends SocialboxTestCase
{

    @Test
    public void testClosedSessionCannotBeRestored()
    {
        TestUser user = this.register("closed", this.home);
        SessionFile session = user.client().exportSession(false);
        user.client().closeSession();
        assertError(StandardError.SESSION_EXPIRED, () -> SocialboxClient.restore(session, null));
    }

    @Test
    public void testSessionKeysAloneAreUseless()
    {
        TestUser user = this.register("breach", this.remote);
        SessionFile session = user.client().exportSession(false);

        SessionFile stolen = new SessionFile(session.address(), session.domain(), session.transport(), session.sessionUuid(), SigningKeyPair.generate().toPrivateString(),
                session.encryptionKey(), null, null, null, session.clientName(), session.clientVersion(), null);
        assertError(StandardError.SESSION_EXPIRED, () -> SocialboxClient.restore(stolen, null));

        assertTrue(user.client().ping());
    }
}
