package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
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
        TestUser user = this.register("closed", TestServers.COFFEE);
        SessionFile session = user.client().exportSession(false);
        user.client().closeSession();
        assertError(StandardError.SESSION_EXPIRED, () -> SocialboxClient.restore(session, null));
    }

    @Test
    public void testSessionKeysAloneAreUseless()
    {
        TestUser user = this.register("breach", TestServers.TEAPOT);
        SessionFile session = user.client().exportSession(false);

        SessionFile stolen = new SessionFile(session.address(), session.domain(), session.transport(), session.sessionUuid(),
                session.clientToServerKey(), session.serverToClientKey(), session.seq(), SigningKeyPair.generate().toPrivateString(),
                session.encryptionKey(), null, null, null, session.clientName(), session.clientVersion(), null);
        assertError(StandardError.RPC_BAD_REQUEST, () -> SocialboxClient.restore(stolen, null));

        SessionFile wrongKeys = new SessionFile(session.address(), session.domain(), session.transport(), session.sessionUuid(),
                Cryptography.randomBytes(32), session.serverToClientKey(), session.seq(), session.identityKey(), session.encryptionKey(),
                null, null, null, session.clientName(), session.clientVersion(), null);
        assertError(StandardError.RPC_BAD_REQUEST, () -> SocialboxClient.restore(wrongKeys, null));

        assertTrue(user.client().ping());
    }
}
