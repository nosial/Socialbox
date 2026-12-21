package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class NotificationsMethodsTest extends SocialboxTestCase
{
    @Test
    public void testMuteRoundTrip()
    {
        TestUser alice = this.register("alice", this.home);
        UUID a = Uuids.generate();
        UUID b = Uuids.generate();
        UUID c = Uuids.generate();
        alice.client().notifications().mute(this.home, List.of(a, b), true);
        alice.client().notifications().mute(this.home, List.of(a, b), true);
        assertEquals(Set.of(a, b), Set.copyOf(alice.client().notifications().listMuted(this.home, List.of(a, b, c))));
        assertEquals(List.of(b), alice.client().notifications().listMuted(this.home, List.of(b)));

        alice.client().notifications().mute(this.home, List.of(a), false);
        alice.client().notifications().mute(this.home, List.of(a, c), false);
        assertEquals(List.of(b), alice.client().notifications().listMuted(this.home, List.of(a, b, c)));
        assertTrue(alice.client().notifications().listMuted(this.home, List.of()).isEmpty());
    }

    @Test
    public void testMutesArePerAccount()
    {
        TestUser alice = this.register("alice", this.remote);
        TestUser bob = this.register("bob", this.remote);
        TestUser visitor = this.register("visitor", this.third);
        UUID thread = Uuids.generate();
        alice.client().notifications().mute(this.remote, List.of(thread), true);
        assertTrue(bob.client().notifications().listMuted(this.remote, List.of(thread)).isEmpty());
        assertTrue(visitor.client().notifications().listMuted(this.remote, List.of(thread)).isEmpty());

        visitor.client().notifications().mute(this.remote, List.of(thread), true);
        assertEquals(List.of(thread), visitor.client().notifications().listMuted(this.remote, List.of(thread)));
        alice.client().notifications().mute(this.remote, List.of(thread), false);
        assertEquals(List.of(thread), visitor.client().notifications().listMuted(this.remote, List.of(thread)));
        assertTrue(alice.client().notifications().listMuted(this.remote, List.of(thread)).isEmpty());
    }

    @Test
    public void testMalformedAndAnonymous()
    {
        TestUser alice = this.register("alice", this.home);
        UUID kept = Uuids.generate();
        List<UUID> tooMany = IntStream.range(0, 1_001).mapToObj(i -> Uuids.generate()).toList();
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().notifications().mute(this.home, tooMany, true));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().notifications().listMuted(this.home, tooMany));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().notifications().mute(this.home, List.of(kept, new UUID(0, 0)), true));
        assertTrue(alice.client().notifications().listMuted(this.home, List.of(kept)).isEmpty());

        SocialboxClient anonymous = this.anonymous(this.home, TransportType.HTTP);
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> anonymous.call(StandardMethod.NOTIFICATIONS_LIST_MUTED, Map.of("thread_uuids",
                List.of(kept)), Object.class));
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> anonymous.call(StandardMethod.NOTIFICATIONS_MUTE, Map.of("thread_uuids",
                List.of(kept), "muted", true), Object.class));
    }
}
