package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class MaliciousNotificationTest extends SocialboxTestCase
{
    @Test
    public void testOnlyAccountsUnsubscribe()
    {
        TestUser bob = this.register("bob", TestServers.COFFEE);
        SocialboxClient stranger = this.anonymous(TestServers.COFFEE, TransportType.TCP);
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> stranger.call(StandardMethod.NOTIFICATIONS_MUTE, Map.of("thread_uuids",
                List.of(Uuids.generate()), "muted", true), Object.class));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> bob.client().notifications().mute(TestServers.COFFEE, List.of(new UUID(0, 0)),
                true));
    }
}
