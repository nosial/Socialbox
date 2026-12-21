package net.nosial.socialbox.server.integration.p2p;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.client.objects.p2p.P2pCallView;
import net.nosial.socialbox.client.objects.p2p.P2pReceived;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.p2p.P2pMediaType;
import net.nosial.socialbox.enums.p2p.P2pPolicy;
import net.nosial.socialbox.enums.p2p.P2pSignalType;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.p2p.IceServer;
import net.nosial.socialbox.objects.p2p.P2pCallSettings;
import net.nosial.socialbox.objects.p2p.P2pCapacity;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers({FunctionSet.INBOX, FunctionSet.CHATS, FunctionSet.P2P})
public class P2pTest extends ChatTestSupport
{
    private static final P2pCallSettings SETTINGS = new P2pCallSettings("Standup", P2pPolicy.EVERYONE, P2pPolicy.EVERYONE, P2pPolicy.EVERYONE);
    private static final P2pCapacity CAPACITY = new P2pCapacity(true, 4, 0);

    @Test
    public void testIceServersForLocalAccountsOnly()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        List<IceServer> servers = alice.client().p2p().iceServers();
        assertFalse(servers.isEmpty());

        IceServer turn = servers.stream().filter(server -> server.username() != null).findFirst().orElseThrow();
        assertTrue(turn.username().matches("\\d+:[0-9a-f]{32}"), turn.username());
        assertFalse(turn.username().contains(alice.address().username()));
        IceServer other = bob.client().p2p().iceServers().stream().filter(server -> server.username() != null).findFirst().orElseThrow();
        assertNotEquals(turn.username(), other.username());

        assertError(StandardError.METHOD_NOT_ALLOWED, () -> alice.client().forDomain(this.remote).call(StandardMethod.P2P_GET_ICE_SERVERS,
                Map.of(), IceServer[].class));
    }

    @Test
    public void testDirectRingCrossesDomains()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        DirectChat chat = alice.client().chats().startDirect(bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        eventually(() ->
        {
            alice.client().chats().syncDirect();
            return alice.client().chats().direct(chat.chatUuid()).chat().state();
        }, DirectChat.ACTIVE::equals);

        UUID call = alice.client().p2p().ring(chat.chatUuid(), List.of(P2pMediaType.DATA));
        String scope = ChatMessage.direct(chat.chatUuid());
        P2pReceived ring = eventually(() -> bob.client().p2p().open(bob.client().p2p().poll(scope, 0)).stream()
                .filter(received -> received.signal().type() == P2pSignalType.RING && call.equals(received.signal().callUuid()))
                .findFirst().orElse(null), received -> received != null);
        assertEquals(alice.address(), ring.signal().from());
    }

    @Test
    public void testOnlyHostsDeliverSignals()
    {
        TestUser alice = this.register("alice", this.home);
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> alice.client().call(StandardMethod.P2P_DELIVER_SIGNALS, Map.of("deliveries", List.of()),
                Object.class));
    }

    @Test
    public void testGroupCallAtTheOrigin()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = alice.client().chats().create(uniqueName("standup"), ChatSettings.group("Standup", null)).chat();
        bob.client().chats().join(chat);

        UUID call = UUID.randomUUID();
        alice.client().p2p().join(chat, call, List.of(P2pMediaType.AUDIO), CAPACITY, SETTINGS);

        P2pCallView view = bob.client().p2p().getCall(chat);
        assertEquals(call, view.callUuid());
        assertTrue(view.participants().stream().anyMatch(participant -> alice.address().equals(participant.account())));

        assertError(StandardError.P2P_CALL_ACTIVE, () -> bob.client().p2p().join(chat, UUID.randomUUID(), List.of(P2pMediaType.AUDIO), CAPACITY, SETTINGS));
        bob.client().p2p().join(chat, call, List.of(P2pMediaType.AUDIO), CAPACITY, null);
        assertEquals(2, bob.client().p2p().getCall(chat).participants().size());
    }

    @Test
    public void testOutsidersDoNotJoin()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser carol = this.register("carol", this.remote);
        ChatAddress chat = alice.client().chats().create(uniqueName("closed"), ChatSettings.group("Closed", null)).chat();
        assertError(StandardError.FORBIDDEN, () -> carol.client().p2p().join(chat, UUID.randomUUID(), List.of(P2pMediaType.AUDIO), CAPACITY, SETTINGS));
    }

    @Test
    public void testSilentDeviceLeavesTheCall()
    {
        TestUser alice = this.register("alice", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("quiet"), ChatSettings.group("Quiet", null)).chat();
        long heartbeat = this.anonymous(this.home, TransportType.HTTP).getServer().information().getProperty(ServerProperty.P2P_HEARTBEAT);
        alice.client().p2p().join(chat, UUID.randomUUID(), List.of(P2pMediaType.AUDIO), CAPACITY, SETTINGS);

        // Silent for twice p2p_heartbeat, the device has left, and a call with no device left has ended
        eventually(() -> alice.client().p2p().getCall(chat), view -> view == null || view.participants().isEmpty(), 2 * heartbeat + 15_000);
    }
}
