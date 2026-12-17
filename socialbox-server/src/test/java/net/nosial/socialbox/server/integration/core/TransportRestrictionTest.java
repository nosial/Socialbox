package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.enums.TransportType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TransportRestrictionTest extends SocialboxTestCase
{
    @Test
    public void testSubscribeOnEveryTransport()
    {
        TestUser user = this.register("transport", this.home, TransportType.HTTP);
        assertTrue(user.client().getAllowedMethodNames().contains("updatesSubscribe"));
        assertFalse(user.client().updates().subscribe(null, null).streams().isEmpty());
        assertTrue(user.client().getAllowedMethodNames().contains("updatesPoll"));

        for(TransportType transport : new TransportType[]{TransportType.TCP, TransportType.WEBSOCKET})
        {
            SocialboxClient client = this.track(SocialboxClient.builder().identity(user.identity()).transport(transport).connect());
            assertTrue(client.getAllowedMethodNames().contains("updatesSubscribe"));
            assertFalse(client.updates().subscribe(null, null).streams().isEmpty());
        }
    }

    @Test
    public void testSessionMovesBetweenTransports()
    {
        TestUser user = this.register("moving", this.remote, TransportType.TCP);
        SessionFile session = user.client().exportSession(false);
        user.client().close();

        SessionFile overHttp = new SessionFile(session.address(), session.domain(), TransportType.HTTP, session.sessionUuid(),
                session.clientToServerKey(), session.serverToClientKey(), session.seq(), session.identityKey(), session.encryptionKey(),
                session.rootSecrets(), session.syncHeads(), session.logHead(), session.clientName(), session.clientVersion(), null);
        SocialboxClient restored = this.track(SocialboxClient.restore(overHttp, null));
        assertTrue(restored.getSessionInfo().authenticated());
        assertTrue(restored.ping());
    }
}
