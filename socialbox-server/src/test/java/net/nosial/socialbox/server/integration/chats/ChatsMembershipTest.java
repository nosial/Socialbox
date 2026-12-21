package net.nosial.socialbox.server.integration.chats;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;
import net.nosial.socialbox.enums.chats.ChatServiceType;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.spaces.SpaceJoin;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = FunctionSet.CHATS)
public class ChatsMembershipTest extends ChatTestSupport
{
    @Test
    public void testJoinAndLeaveRepeat()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = this.chat(alice, ChatSettings.group("Lounge", null));
        bob.client().chats().join(chat);
        assertCleanAnswer("joining twice", () -> bob.client().chats().join(chat));
        assertEquals(Set.of(alice.address(), bob.address()), Set.copyOf(members(alice, chat)));

        bob.client().chats().leave(chat);
        assertCleanAnswer("leaving twice", () -> bob.client().chats().leave(chat));
        assertEquals(List.of(alice.address()), members(alice, chat));
        assertError(StandardError.FORBIDDEN, () -> alice.client().chats().leave(chat));
        assertEquals(1, alice.client().chats().resolve(chat).members());
    }

    @Test
    public void testParallelJoins()
    {
        TestUser alice = this.register("alice", this.home);
        ChatAddress chat = this.chat(alice, ChatSettings.group("Crowd", null));
        List<TestUser> joiners = this.registerAcross("joiner", 8);
        parallel(joiners.size(), index -> joiners.get(index).client().chats().join(chat));
        TestUser bob = this.register("bob", this.remote);
        List<SocialboxClient> sessions = parallel(3, index -> index == 0 ? bob.client() : this.signIn(bob.identity()));
        parallel(3, index ->
        {
            try
            {
                return sessions.get(index).chats().join(chat);
            }
            catch(SocialboxException e)
            {
                assertTrue(e.getError() != StandardError.INTERNAL_SERVER_ERROR && e.getError() != StandardError.SERVER_ERROR, e.getMessage());
                return null;
            }
        });

        List<PeerAddress> members = members(alice, chat);
        assertEquals(10, members.size());
        assertEquals(10, members.stream().distinct().count());
        assertEquals(10, alice.client().chats().resolve(chat).members());
    }

    @Test
    public void testJoinRequests()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.home);
        ChatSettings open = ChatSettings.group("Club", null);
        ChatAddress chat = this.chat(alice, new ChatSettings(open.title(), open.description(), open.posting(), SpaceJoin.INVITE, open.files(),
                open.reactions(), open.slowMode(), open.history(), open.listed(), open.remote()));

        assertError(StandardError.FORBIDDEN, () -> bob.client().chats().join(chat));
        bob.client().chats().requestJoin(chat, "First", null);
        bob.client().chats().requestJoin(chat, "Second", null);
        assertEquals(1, alice.client().chats().listRequests(chat, 1).items().size());

        assertThrows(SocialboxException.class, () -> carol.client().chats().listRequests(chat, 1));
        assertCleanAnswer("a stranger dismissing a request", () -> carol.client().chats().deleteRequest(chat, bob.address()));
        assertEquals(1, alice.client().chats().listRequests(chat, 1).items().size());
        SocialboxClient anonymous = this.anonymous(this.home, TransportType.TCP);
        assertNoAccountRefusal(() -> anonymous.call(StandardMethod.CHATS_REQUEST_JOIN, AbstractMethods.parameters("chat", chat, "note",
                "Anonymous"), Boolean.class));

        assertTrue(alice.client().chats().deleteRequest(chat, bob.address()));
        assertCleanAnswer("dismissing twice", () -> alice.client().chats().deleteRequest(chat, bob.address()));
        assertTrue(alice.client().chats().listRequests(chat, 1).items().isEmpty());
    }

    @Test
    public void testEveryReaderSeesTheSameJoinsAndLeaves()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = this.chat(alice, ChatSettings.group("History", null));
        bob.client().chats().join(chat);
        bob.client().chats().leave(chat);
        bob.client().chats().join(chat);
        List<ChatServiceType> expected = List.of(ChatServiceType.JOINED, ChatServiceType.LEFT, ChatServiceType.JOINED);
        for(TestUser reader : List.of(alice, bob))
        {
            eventually(() -> services(reader, chat).stream().filter(service -> service.peers().contains(bob.address())).map(ChatServiceMessage::type)
                    .toList(), expected::equals);
        }
    }

    @Test
    public void testDirectoryAndLog()
    {
        TestUser alice = this.register("alice", this.home);
        String word = uniqueName("word");
        ChatSettings listed = ChatSettings.group("Listed " + word, null);
        ChatSettings hidden = new ChatSettings("Hidden " + word, null, listed.posting(), listed.join(), listed.files(), listed.reactions(),
                listed.slowMode(), listed.history(), false, listed.remote());
        ChatAddress shown = this.chat(alice, listed);
        this.chat(alice, hidden);

        SocialboxClient anonymous = this.anonymous(this.home, TransportType.HTTP);
        assertEquals(List.of(shown), anonymous.chats().listDirectory(this.home, word, 1).items().stream().map(info -> info.chat()).toList());
        assertTrue(anonymous.chats().listDirectory(this.home, word, 1_000).items().isEmpty());

        TestUser bob = this.register("bob", this.remote);
        bob.client().chats().join(shown);
        List<Long> owner = log(alice.client(), shown, null);
        assertFalse(owner.isEmpty(), "the creation is missing from the log");
        assertEquals(owner, log(anonymous, shown, null));
        assertEquals(owner.subList(1, owner.size()), log(bob.client(), shown, owner.getFirst()));
        assertTrue(log(anonymous, shown, Long.MAX_VALUE).isEmpty());
        assertError(StandardError.NOT_FOUND, () -> log(anonymous, ChatAddress.parse(shown.toString().replace(shown.name(), uniqueName("ghost"))), null));
    }

    private static List<Long> log(SocialboxClient caller, ChatAddress chat, Long after)
    {
        return List.of(caller.forDomain(chat.domain()).call(StandardMethod.CHATS_GET_LOG, AbstractMethods.parameters("chat", chat, "after", after),
                ChatEntry[].class)).stream().map(ChatEntry::seq).toList();
    }

    private ChatAddress chat(TestUser owner, ChatSettings settings)
    {
        return owner.client().chats().create(uniqueName("chat"), settings).chat();
    }

    private static List<PeerAddress> members(TestUser reader, ChatAddress chat)
    {
        List<PeerAddress> members = new ArrayList<>();
        for(int page = 1; page < 20; page++)
        {
            var current = reader.client().chats().listMembers(chat, page);
            members.addAll(current.items());
            if(!current.more())
            {
                break;
            }
        }

        return members;
    }
}
