package net.nosial.socialbox.server.integration.chats;

import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.spaces.SpaceLogHead;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import java.util.Map;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.spaces.SpaceJoin;
import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatChanges;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = FunctionSet.CHATS)
public class ChatsMessagesTest extends ChatTestSupport
{
    @Test
    public void testSlowModeAnswersARetry()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        ChatSettings slow = new ChatSettings("Slow", null, SpacePosting.MEMBERS, SpaceJoin.OPEN, true, true, 60, true, true, true);
        ChatAddress chat = alice.client().chats().create(uniqueName("slow"), slow).chat();
        bob.client().chats().join(chat);
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> bob.client().chats().send(chat, ChatContent.text("Re"), UUID.randomUUID()));
        ChatContent content = ChatContent.text("Once").withLogHead(headOf(bob, chat));
        ChatMessage message = ChatMessage.create(chat.toString(), bob.address(), ChatMessageType.MESSAGE, null, null, content,
                bob.client().getSessionIdentity().signingKeyPair());
        for(int i = 0; i < 2; i++)
        {
            ChatMessageView view = bob.client().call(StandardMethod.CHATS_SEND, AbstractMethods.parameters("chat", chat, "message", message, "content",
                    ChatMessage.encode(content)), ChatMessageView.class);
            assertEquals(message.messageUuid(), view.message().messageUuid());
        }

        assertError(StandardError.CHAT_SLOW_MODE, () -> bob.client().chats().send(chat, ChatContent.text("Twice"), null));
        assertEquals(1, written(bob.client().chats().listHistory(chat, null, 10)).size());
    }

    @Test
    public void testHistoryPages()
    {
        TestUser alice = this.register("alice", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("pages"), ChatSettings.group("Pages", null)).chat();
        List<UUID> sent = new ArrayList<>();
        for(int i = 0; i < 5; i++)
        {
            sent.add(alice.client().chats().send(chat, ChatContent.text("Message " + i), null).messageUuid());
        }

        List<UUID> seen = new ArrayList<>();
        Long before = null;
        for(int round = 0; round < 10; round++)
        {
            List<ChatMessageView> page = alice.client().chats().listHistory(chat, before, 2);
            if(page.isEmpty())
            {
                break;
            }

            assertTrue(page.size() <= 2);
            for(int i = 1; i < page.size(); i++)
            {
                assertTrue(page.get(i).seq() < page.get(i - 1).seq(), "history is not newest first");
            }

            written(page).forEach(view -> seen.add(view.message().messageUuid()));
            before = page.getLast().seq();
        }

        assertEquals(sent.reversed(), seen);
    }

    @Test
    public void testChangesOnlyForReaders()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.third);
        ChatAddress chat = alice.client().chats().create(uniqueName("changes"), ChatSettings.group("Changes", null)).chat();
        bob.client().chats().join(chat);
        alice.client().chats().send(chat, ChatContent.text("Secret enough"), null);

        ChatChanges first = bob.client().chats().listChanges(chat, 0, 50);
        assertTrue(first.messages().stream().anyMatch(view -> view.content() != null && "Secret enough".equals(view.content().text())));
        ChatMessage next = alice.client().chats().send(chat, ChatContent.text("Next"), null);
        ChatChanges second = bob.client().chats().listChanges(chat, first.cursor(), 50);
        assertTrue(second.cursor() > first.cursor());
        assertEquals(List.of(next.messageUuid()), written(second.messages()).stream().map(view -> view.message().messageUuid()).toList());

        for(SocialboxClient outsider : List.of(carol.client(), this.anonymous(this.home, TransportType.HTTP)))
        {
            assertTrue(outsider.chats().listChanges(chat, 0, 50).messages().isEmpty(), "an outsider read the chat");
        }
    }

    @Test
    public void testMessagesByIdentifier()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.remote);
        ChatAddress chat = alice.client().chats().create(uniqueName("ids"), ChatSettings.group("Ids", null)).chat();
        bob.client().chats().join(chat);
        ChatMessage hello = alice.client().chats().send(chat, ChatContent.text("Hello"), null);

        assertEquals(1, bob.client().chats().getMessages(chat, List.of(hello.messageUuid(), UUID.randomUUID())).size());
        assertThrows(SocialboxException.class, () -> carol.client().chats().getMessages(chat, List.of(hello.messageUuid())));
        assertThrows(SocialboxException.class, () -> this.anonymous(this.home, TransportType.TCP).chats().getMessages(chat, List.of(hello.messageUuid())));
        assertThrows(SocialboxException.class, () -> bob.client().chats().edit(chat, hello.messageUuid(), ChatContent.text("Hijacked")));
        assertThrows(SocialboxException.class, () -> bob.client().chats().deleteMessage(chat, hello.messageUuid()));
        assertEquals("Hello", alice.client().chats().getMessages(chat, List.of(hello.messageUuid())).getFirst().content().text());
        assertTrue(alice.client().chats().listFiles(chat, null, 10).isEmpty());
    }

    @Test
    public void testSendNeedsAMembership()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = alice.client().chats().create(uniqueName("closed"), ChatSettings.group("Closed", null)).chat();
        assertError(StandardError.FORBIDDEN, () -> bob.client().chats().send(chat, ChatContent.text("Not yet"), null));
        ChatAddress ghost = ChatAddress.parse(chat.toString().replace(chat.name(), uniqueName("ghost")));
        assertThrows(SocialboxException.class, () -> bob.client().chats().send(ghost, ChatContent.text("Nobody"), null));
        assertTrue(written(alice.client().chats().listHistory(chat, null, 10)).isEmpty());
    }

    @Test
    public void testOlderEditDoesNotReplaceNewer()
    {
        TestUser alice = this.register("alice", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("edits"), ChatSettings.group("Edits", null)).chat();
        UUID sent = alice.client().chats().send(chat, ChatContent.text("First"), null).messageUuid();
        SigningKeyPair session = alice.client().getIdentityKeyPair();
        ChatContent olderContent = ChatContent.text("Older").withLogHead(headOf(alice, chat));
        ChatMessage older = ChatMessage.create(chat.toString(), alice.address(), ChatMessageType.EDIT, sent, null, olderContent, session);
        ChatContent newerContent = ChatContent.text("Newer").withLogHead(headOf(alice, chat));
        ChatMessage unsigned = new ChatMessage(chat.toString(), Uuids.generate(), alice.address(), ChatMessageType.EDIT, sent, null,
                Cryptography.hash(ChatMessage.encode(newerContent)), older.time() + 1, session.publicKey(), new byte[0]);
        ChatMessage newer = new ChatMessage(unsigned.chat(), unsigned.messageUuid(), unsigned.author(), unsigned.type(), sent, null, unsigned.contentSha256(),
                unsigned.time(), session.publicKey(), session.sign(unsigned.tbs()));
        for(var edit : List.of(Map.entry(newer, newerContent), Map.entry(older, olderContent)))
        {
            alice.client().call(StandardMethod.CHATS_SEND, AbstractMethods.parameters("chat", chat, "message", edit.getKey(), "content",
                    ChatMessage.encode(edit.getValue())), ChatMessageView.class);
        }

        assertEquals("Newer", written(alice.client().chats().listHistory(chat, null, 10)).getFirst().content().text());
    }

    @Test
    public void testContentNamesALogTheOriginHolds()
    {
        TestUser alice = this.register("alice", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("heads"), ChatSettings.group("Heads", null)).chat();
        SpaceLogHead head = headOf(alice, chat);
        for(var refused : List.of(Map.entry(StandardError.CONFLICT, new SpaceLogHead(head.position(), new byte[32])),
                Map.entry(StandardError.CONFLICT, new SpaceLogHead(head.position() + 1, head.hash())),
                Map.entry(StandardError.RPC_INVALID_ARGUMENTS, new SpaceLogHead(head.position(), new byte[4]))))
        {
            assertError(refused.getKey(), () -> submit(alice, chat, ChatContent.text("Refused").withLogHead(refused.getValue())));
        }

        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> submit(alice, chat, ChatContent.text("None")));
        submit(alice, chat, ChatContent.text("Taken").withLogHead(head));
        assertEquals(1, written(alice.client().chats().listHistory(chat, null, 10)).size());
        assertFalse(alice.client().chats().isForked(chat));
    }

    private static void submit(TestUser author, ChatAddress chat, ChatContent content)
    {
        ChatMessage message = ChatMessage.create(chat.toString(), author.address(), ChatMessageType.MESSAGE, null, null, content,
                author.client().getIdentityKeyPair());
        author.client().call(StandardMethod.CHATS_SEND, AbstractMethods.parameters("chat", chat, "message", message, "content", ChatMessage.encode(content)),
                ChatMessageView.class);
    }

    private static SpaceLogHead headOf(TestUser reader, ChatAddress chat)
    {
        ChatState state = reader.client().chats().getState(chat);
        return new SpaceLogHead(state.getSeq(), state.getHash());
    }
}
