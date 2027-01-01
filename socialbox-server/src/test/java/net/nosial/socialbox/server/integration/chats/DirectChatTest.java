package net.nosial.socialbox.server.integration.chats;

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.methods.ChatsMethods;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.chats.DirectChatView;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.updates.UpdatePage;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers({FunctionSet.INBOX, FunctionSet.CHATS})
public class DirectChatTest extends ChatTestSupport
{
    @Test
    public void testConversation()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        DirectChat chat = alice.client().chats().startDirect(bob.address());
        assertEquals(DirectChat.PENDING, chat.state());

        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        eventually(() ->
        {
            alice.client().chats().syncDirect();
            return alice.client().chats().direct(chat.chatUuid()).chat().state();
        }, DirectChat.ACTIVE::equals);

        ChatMessage hello = alice.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("Hello Bob"), null);
        DirectChatView onBob = this.awaitMessages(bob.client(), chat.chatUuid(), 1);
        assertEquals("Hello Bob", onBob.messages().getFirst().content().text());

        ChatMessage reply = bob.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("Hi Alice"), hello.messageUuid());
        alice.client().chats().editDirect(chat.chatUuid(), hello.messageUuid(), ChatContent.text("Hello Bob!"));
        alice.client().chats().reactDirect(chat.chatUuid(), reply.messageUuid(), "👍");
        ChatMessage oops = alice.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("Oops"), null);
        alice.client().chats().deleteDirect(chat.chatUuid(), oops.messageUuid());

        DirectChatView view = eventually(() ->
        {
            bob.client().chats().syncDirect();
            return bob.client().chats().direct(chat.chatUuid());
        }, current -> current.messages().size() == 3 && current.messages().stream().anyMatch(ChatMessageView::deleted) &&
                current.messages().stream().anyMatch(message -> !message.reactions().isEmpty()));
        ChatMessageView first = view.messages().stream().filter(message -> Objects.equals(message.message().messageUuid(), hello.messageUuid())).findFirst()
                .orElseThrow();
        assertEquals("Hello Bob!", first.content().text());
        ChatMessageView answered = view.messages().stream().filter(message -> Objects.equals(message.message().messageUuid(), reply.messageUuid()))
                .findFirst().orElseThrow();
        assertEquals(Map.of("👍", 1L), answered.reactions());
        assertTrue(Objects.equals(hello.messageUuid(), answered.message().replyToUuid()));

        SocialboxClient laptop = this.signIn(bob.identity());
        DirectChatView onLaptop = eventually(() ->
        {
            laptop.chats().syncDirect();
            bob.client().chats().answerHandoffs();
            laptop.chats().completeHandoffs();
            return laptop.chats().direct(chat.chatUuid());
        }, current -> current != null && current.messages().size() >= 3);
        assertTrue(onLaptop.messages().stream().anyMatch(message -> message.message().author().equals(bob.address())));
    }

    @Test
    public void testRelayIsTemporaryAndHandoffCatchesUp()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        DirectChat chat = this.start(alice, bob);
        alice.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("Remember this"), null);
        this.awaitMessages(bob.client(), chat.chatUuid(), 1);

        UpdatePage pull = eventually(() -> bob.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.DIRECT, 0L)), null, null)
                .streams().getFirst(), current -> current.floor() != null && current.floor() > 0 && current.items().isEmpty());
        assertEquals(bob.client().chats().getDirectCursor(), pull.floor());

        SocialboxClient laptop = this.signIn(bob.identity());
        laptop.chats().syncDirect();
        assertNull(laptop.chats().direct(chat.chatUuid()).messages().stream().filter(message -> "Remember this".equals(message.content() == null ? null :
                message.content().text())).findFirst().orElse(null));
        bob.client().sync().pull();
        assertEquals(1, bob.client().chats().answerHandoffs());
        laptop.sync().pull();
        laptop.chats().completeHandoffs();
        assertEquals("Remember this", laptop.chats().direct(chat.chatUuid()).messages().getFirst().content().text());
    }

    @Test
    public void testLostHandoffFile()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        DirectChat chat = this.start(alice, bob);
        alice.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("Remember this"), null);
        this.awaitMessages(bob.client(), chat.chatUuid(), 1);
        eventually(() -> bob.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.DIRECT, 0L)), null, null).streams().getFirst(),
                current -> current.floor() != null && current.floor() > 0 && current.items().isEmpty());

        SocialboxClient laptop = this.signIn(bob.identity());
        laptop.chats().syncDirect();
        bob.client().sync().pull();
        assertEquals(1, bob.client().chats().answerHandoffs());
        bob.client().files().delete(bob.client().files().listEntries().stream().map(entry -> entry.reference().fileUuid()).toList());

        laptop.sync().pull();
        assertTrue(laptop.chats().completeHandoffs().isEmpty());
        assertTrue(laptop.sync().getAll(ChatsMethods.HANDOFF).isEmpty());
    }

    @Test
    public void testOneChatPerPairOnTheServer()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        UUID first = minutesAgo(2);
        alice.client().call(StandardMethod.CHATS_OPEN_DIRECT, Map.of("chat_uuid", first, "peer", bob.address()), Boolean.class);
        alice.client().call(StandardMethod.CHATS_OPEN_DIRECT, Map.of("chat_uuid", first, "peer", bob.address()), Boolean.class);

        SocialboxException conflict = Assertions.assertThrows(
                SocialboxException.class, () -> alice.client().call(StandardMethod.CHATS_OPEN_DIRECT, Map.of("chat_uuid",
                        Uuids.generate(), "peer", bob.address()), Boolean.class));
        assertEquals(StandardError.CONFLICT, conflict.getError());
        assertEquals(first.toString(), String.valueOf(conflict.getData("chat_uuid")));

        alice.client().call(StandardMethod.CHATS_OPEN_DIRECT, Map.of("chat_uuid", minutesAgo(3), "peer", bob.address(), "accept", true), Boolean.class);
        String alias = Alias.key(new Alias("john@telegram.org", "John", "telegram"));
        assertError(StandardError.FORBIDDEN, () -> alice.client().call(StandardMethod.CHATS_OPEN_DIRECT, Map.of("chat_uuid",
                Uuids.generate(), "peer", bob.address(), "alias_key", alias), Boolean.class));
        assertError(StandardError.FORBIDDEN, () -> alice.client().call(StandardMethod.CHATS_OPEN_DIRECT, Map.of("chat_uuid",
                Uuids.generate(), "peer", bob.address(), "alias_key", alias, "accept", true), Boolean.class));

        DirectChat chat = alice.client().chats().startDirect(bob.address());
        assertNotNull(chat);
        assertEquals(chat.chatUuid(), alice.client().chats().startDirect(bob.address()).chatUuid());
    }

    @Test
    public void testDeclineAndRefusal()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        DirectChat chat = alice.client().chats().startDirect(bob.address());
        OpenedMessage invitation = this.awaitMessage(bob, InboxMessageType.CHAT_INVITE);
        bob.client().chats().declineInvite(invitation);
        alice.client().chats().applyDecline(this.awaitMessage(alice, InboxMessageType.CHAT_DECLINE));
        assertEquals(DirectChat.DECLINED, alice.client().chats().direct(chat.chatUuid()).chat().state());

        TestUser carol = this.register("carol", this.home);
        DirectChat unwanted = carol.client().chats().startDirect(alice.address());
        assertNotNull(unwanted);
        assertError(StandardError.NOT_FOUND, () -> carol.client().chats().sendDirect(Uuids.generate(), ChatContent.text("Spam"), null));
    }

    @Test
    public void testMessagesSentBeforeAcceptingArriveAtOnce()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        DirectChat chat = alice.client().chats().startDirect(bob.address());
        alice.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("Are you there?"), null);
        OpenedMessage invitation = this.awaitMessage(bob, InboxMessageType.CHAT_INVITE);

        long accepted = System.currentTimeMillis();
        bob.client().chats().acceptInvite(invitation);
        this.awaitMessages(bob.client(), chat.chatUuid(), 1);
        long waited = System.currentTimeMillis() - accepted;
        assertTrue(waited < 10_000, "the message waited for its backoff (" + waited + " ms)");
    }

    @Test
    public void testAMovedAccountTakesNoEvents()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        DirectChat chat = this.start(alice, bob);
        AccountLogEntry move = AccountLogEntry.move(bob.client().resolveOwnState(), randomAddress("bob", this.remote), bob.identity().accountKeyPair());
        bob.client().settings().appendAccountLog(List.of(move));
        assertError(StandardError.RECIPIENT_NOT_FOUND, () -> alice.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("Anyone?"), null));
        assertFalse(alice.client().contacts().get(bob.address()).isGone());
    }

    private DirectChat start(TestUser alice, TestUser bob)
    {
        DirectChat chat = alice.client().chats().startDirect(bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        eventually(() ->
        {
            alice.client().chats().syncDirect();
            return alice.client().chats().direct(chat.chatUuid()).chat().state();
        }, DirectChat.ACTIVE::equals);
        return chat;
    }

    private DirectChatView awaitMessages(SocialboxClient client, UUID chatUuid, int count)
    {
        return eventually(() ->
        {
            client.chats().syncDirect();
            return client.chats().direct(chatUuid);
        }, view -> view != null && view.messages().size() >= count);
    }
}
