package net.nosial.socialbox.server.integration.chats;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.DirectChatInfo;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.CHATS)
public class ChatsDirectTest extends ChatTestSupport
{
    @Test
    public void testOpenListClose()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        UUID chat = Uuids.generate();
        open(alice.client(), chat, bob.address());
        DirectChatInfo listed = list(alice.client()).stream().filter(info -> info.chatUuid().equals(chat)).findFirst().orElseThrow();
        assertEquals(bob.address(), listed.peer());

        assertTrue(close(alice.client(), chat));
        assertFalse(close(alice.client(), chat));
        assertTrue(list(alice.client()).stream().noneMatch(info -> info.chatUuid().equals(chat)));
    }

    @Test
    public void testChatsAreTheAccountsOwn()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.home);
        UUID chat = Uuids.generate();
        open(alice.client(), chat, bob.address());

        assertFalse(close(carol.client(), chat));
        assertTrue(list(carol.client()).stream().noneMatch(info -> info.chatUuid().equals(chat)));
        assertTrue(list(alice.client()).stream().anyMatch(info -> info.chatUuid().equals(chat)));

        SocialboxClient visitor = this.register("visitor", this.remote).client().forDomain(this.home);
        for(SocialboxClient caller : List.of(visitor, this.anonymous(this.home, TransportType.TCP)))
        {
            assertNoAccountRefusal(() -> list(caller));
            assertNoAccountRefusal(() -> close(caller, chat));
            assertNoAccountRefusal(() -> open(caller, Uuids.generate(), bob.address()));
            assertNoAccountRefusal(() -> caller.call(StandardMethod.CHATS_ACK, Map.of("position", 0L), Boolean.class));
        }
    }

    @Test
    public void testParallelOpensMakeOneChat()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        List<SocialboxClient> sessions = parallel(4, index -> index == 0 ? alice.client() : this.signIn(alice.identity()));
        List<UUID> chats = List.of(Uuids.generate(), Uuids.generate(), Uuids.generate(), Uuids.generate());
        List<String> outcomes = parallel(4, index ->
        {
            try
            {
                open(sessions.get(index), chats.get(index), bob.address());
                return chats.get(index).toString();
            }
            catch(SocialboxException e)
            {
                assertEquals(StandardError.CONFLICT, e.getError(), e.getMessage());
                return "conflict:" + e.getData("chat_uuid");
            }
        });

        List<String> winners = outcomes.stream().filter(outcome -> !outcome.startsWith("conflict:")).toList();
        assertEquals(1, winners.size(), outcomes.toString());
        assertTrue(outcomes.stream().filter(outcome -> outcome.startsWith("conflict:")).allMatch(outcome -> outcome.equals("conflict:" + winners.getFirst())),
                outcomes.toString());
        assertEquals(1, list(alice.client()).stream().filter(info -> info.peer().equals(bob.address())).count());
    }

    @Test
    public void testAcks()
    {
        TestUser alice = this.register("alice", this.home);
        for(long position : new long[]{-1, 0, 1, Long.MAX_VALUE})
        {
            assertCleanAnswer("an ack at " + position, () -> alice.client().call(StandardMethod.CHATS_ACK, Map.of("position", position), Boolean.class));
        }

        assertTrue(alice.client().ping());
    }

    private static void open(SocialboxClient client, UUID chat, PeerAddress peer)
    {
        client.call(StandardMethod.CHATS_OPEN_DIRECT, Map.of("chat_uuid", chat, "peer", peer), Boolean.class);
    }

    private static boolean close(SocialboxClient client, UUID chat)
    {
        return client.call(StandardMethod.CHATS_CLOSE_DIRECT, Map.of("chat_uuid", chat), Boolean.class);
    }

    private static List<DirectChatInfo> list(SocialboxClient client)
    {
        return List.of(client.call(StandardMethod.CHATS_LIST_DIRECT, Map.of(), DirectChatInfo[].class));
    }
}
