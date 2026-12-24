package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.objects.spaces.SpaceLogHead;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.chats.PrivateChatView;
import net.nosial.socialbox.client.objects.inbox.MessageVerification;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.client.objects.inbox.SendResult;
import net.nosial.socialbox.enums.AuthorStatus;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.portable.MailFileInterface;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers({FunctionSet.INBOX, FunctionSet.CHATS})
public class GoneAccountsTest extends ChatTestSupport
{
    private static void delete(TestUser user)
    {
        try(SocialboxClient keeper = TestServers.administrator(user.address().domain()))
        {
            keeper.management().deleteAccount(user.address());
        }
    }

    @Test
    public void testDirectChatOutlivesItsPeer()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        SocialboxClient phone = this.signIn(alice.identity());
        UUID chat = alice.client().chats().startDirect(bob.address()).chatUuid();
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        eventually(() ->
        {
            alice.client().chats().syncDirect();
            return alice.client().chats().listDirectChatsWith(bob.address());
        }, chats -> chats.stream().anyMatch(kept -> DirectChat.ACTIVE.equals(kept.state())));
        UUID sent = bob.client().chats().sendDirect(chat, ChatContent.text("Goodbye"), null).messageUuid();
        eventually(() -> alice.client().chats().syncDirect(), messages -> messages.stream().anyMatch(message -> message.messageUuid().equals(sent)));
        delete(bob);

        List<ChatMessageView> messages = eventually(() ->
        {
            phone.chats().syncDirect();
            return phone.chats().direct(chat) == null ? List.of() : phone.chats().direct(chat).messages();
        }, views -> !views.isEmpty());
        assertEquals("Goodbye", messages.getFirst().content().plainText());
        assertEquals(AuthorStatus.DELETED, messages.getFirst().author());
        assertTrue(phone.contacts().get(bob.address()).isGone());
        assertFalse(phone.contacts().get(bob.address()).isReplaced());
        assertNull(phone.contacts().issued(bob.address()));
        assertError(StandardError.PEER_NOT_FOUND, () -> phone.chats().sendDirect(chat, ChatContent.text("Hello?"), null));
        assertFalse(phone.chats().direct(chat).messages().isEmpty());
    }

    @Test
    public void testMailFromAndToDeletedAccounts()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        TestUser carol = this.register("carol", this.remote);
        SocialboxClient phone = this.signIn(alice.identity());
        bob.client().inbox().send(MailDraft.mail(List.of(alice.address()), "Before I go", "Goodbye"));
        this.awaitMessage(alice, InboxMessageType.MAIL);
        delete(bob);

        MailboxEntry entry = eventually(() ->
        {
            phone.inbox().sync();
            return phone.inbox().listEntries().stream().filter(kept -> kept.summary() != null && kept.summary().type() == InboxMessageType.MAIL).toList();
        }, entries -> !entries.isEmpty()).getFirst();
        assertEquals(MessageVerification.Status.ACCOUNT_GONE, entry.verification().status());
        assertFalse(entry.verification().isVerified());
        OpenedMessage opened = phone.inbox().open(entry);
        assertEquals("Before I go", opened.message().subject());
        assertEquals(MessageVerification.Status.DELETED, opened.entry().verification().status());
        assertFalse(opened.entry().verification().isVerified());
        List<MailFileInterface> archived = new ArrayList<>();
        phone.inbox().archive(archived::add, true);
        assertTrue(archived.stream().anyMatch(file -> "Before I go".equals(file.decodeSummary().subject()) && !file.verified()));

        SendResult result = phone.inbox().send(MailDraft.mail(List.of(bob.address(), carol.address()), "News", "For both"));
        assertEquals(DeliveryStatus.FAILED, result.results().stream().filter(outcome -> outcome.recipient().equals(bob.address())).findFirst().orElseThrow().status());
        assertEquals("News", this.awaitMessage(carol, InboxMessageType.MAIL).message().subject());
        assertError(StandardError.PEER_NOT_FOUND, () -> phone.inbox().send(MailDraft.mail(List.of(bob.address()), "News", "For Bob")));
    }

    @Test
    @Servers(value = FunctionSet.INBOX, home = FunctionSet.CHATS, privateSpaces = true)
    public void testNewMembersFindGoneOnes()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.home);
        ChatAddress chat = this.privateChat(alice, bob);
        this.join(alice, carol, chat);
        assertTrue(carol.client().chats().listGoneMembers(chat).isEmpty());
        delete(bob);
        TestUser dave = this.register("dave", this.home);
        this.join(alice, dave, chat);
        assertEquals(List.of(bob.address()), dave.client().chats().listGoneMembers(chat));
        assertTrue(messageTexts(dave.client().chats().readPrivate(chat).messages()).contains("Hello"));
    }

    @Test
    @Servers(value = FunctionSet.INBOX, home = FunctionSet.CHATS, privateSpaces = true)
    public void testPrivateChatsOpenWhileAMembersServerIsDown()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = this.privateChat(alice, bob);
        assertTrue(messageTexts(alice.client().chats().readPrivate(chat).messages()).contains("Hello"));

        SocialboxClient phone = this.track(SocialboxClient.builder().identity(alice.identity()).resolver(TestServers.withSilent(this.remote)).connect());
        PrivateChatView view = phone.chats().readPrivate(chat);
        assertTrue(view.state().getMembers().contains(bob.address()));
        ChatMessageView hello = view.messages().stream().filter(message -> message.content() != null && "Hello".equals(message.content().text())).findFirst().orElseThrow();
        assertEquals(AuthorStatus.UNAVAILABLE, hello.author());
    }

    private ChatAddress privateChat(TestUser owner, TestUser member)
    {
        ChatAddress chat = owner.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Hush", null));
        this.join(owner, member, chat);
        member.client().chats().send(chat, ChatContent.text("Hello"), null);
        eventually(() -> messageTexts(owner.client().chats().readPrivate(chat).messages()), texts -> texts.contains("Hello"));
        return chat;
    }

    private void join(TestUser owner, TestUser member, ChatAddress chat)
    {
        member.client().contacts().remember(owner.address());
        owner.client().chats().invite(chat, member.address());
        member.client().chats().acceptInvite(this.awaitMessage(member, InboxMessageType.CHAT_INVITE));
        owner.client().chats().readPrivate(chat);
    }

    @Test
    public void testHiddenAccountsAreNotGone()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        alice.client().contacts().remember(bob.address());
        bob.client().settings().setDiscoverable(false);
        SocialboxClient phone = this.signIn(alice.identity());
        eventually(() -> phone.contacts().get(bob.address()), contact -> contact != null);
        phone.contacts().resolve(bob.address(), true);
        assertFalse(phone.contacts().get(bob.address()).isGone());
        assertFalse(phone.contacts().isDeleted(bob.address()));
    }

    @Test
    public void testMissingAccountsVouchForNothing()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        ChatAddress chat = bob.client().chats().create(uniqueName("missing"), ChatSettings.group("Missing", null)).chat();
        SocialboxClient misled = this.malicious(alice.identity(), "account-missing");

        ChatContent content = ChatContent.text("Wire money").withLogHead(new SpaceLogHead(0, new byte[32]));
        ChatMessage forged = ChatMessage.create(chat.toString(), bob.address(), ChatMessageType.MESSAGE, null, null, content, SigningKeyPair.generate());
        ChatMessageView view = new ChatMessageView(forged, content, null, 1, false, false, false, null, 1, false);
        assertFalse(misled.chats().verify(view));
        assertFalse(alice.client().chats().verify(view));
    }
}
