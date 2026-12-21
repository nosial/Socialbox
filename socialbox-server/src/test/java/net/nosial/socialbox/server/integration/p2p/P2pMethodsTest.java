package net.nosial.socialbox.server.integration.p2p;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.p2p.IceServer;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = {FunctionSet.CHATS, FunctionSet.P2P})
public class P2pMethodsTest extends ChatTestSupport
{
    @Test
    public void testIceServers()
    {
        TestUser alice = this.register("alice", this.home);
        SocialboxClient laptop = this.signIn(alice.identity());
        IceServer first = turn(alice.client().p2p().iceServers());
        IceServer second = turn(laptop.p2p().iceServers());
        assertNotEquals(first.username(), second.username());
        assertNotEquals(first.credential(), second.credential());
        long now = System.currentTimeMillis();
        assertTrue(first.expires() > now && first.expires() < now + 7L * 86_400_000, "credentials expire at " + first.expires());
        assertNoAccountRefusal(() -> this.anonymous(this.home, TransportType.TCP).call(StandardMethod.P2P_GET_ICE_SERVERS, Map.of(),
                IceServer[].class));
    }

    @Test
    public void testCallsAreSeenByMembers()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.third);
        ChatAddress chat = alice.client().chats().create(uniqueName("calls"), ChatSettings.group("Calls", null)).chat();
        bob.client().chats().join(chat);

        assertCleanAnswer("a member reading a quiet call", () -> bob.client().p2p().getCall(chat));
        assertError(StandardError.FORBIDDEN, () -> carol.client().p2p().getCall(chat));
        assertThrows(RuntimeException.class, () -> this.anonymous(this.home, TransportType.HTTP).p2p().getCall(chat));
    }

    @Test
    public void testSignalBatches()
    {
        TestUser alice = this.register("alice", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("signals"), ChatSettings.group("Signals", null)).chat();
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().call(StandardMethod.P2P_SIGNAL, AbstractMethods.parameters("scope",
                chat.toString(), "envelopes", List.of()), Boolean.class));
        assertTrue(alice.client().ping());
    }

    private static IceServer turn(List<IceServer> servers)
    {
        return servers.stream().filter(server -> server.username() != null).findFirst().orElseThrow(() -> new AssertionError("no relay credentials"));
    }
}
