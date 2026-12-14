package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.RelationshipLog;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.cryptography.ChatCryptography;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.methods.ContactsMethods;
import net.nosial.socialbox.client.objects.contacts.Relationship;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.SendResult;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.contacts.ContactTrust;
import net.nosial.socialbox.enums.contacts.GrantStatus;
import net.nosial.socialbox.enums.contacts.RelationshipEntryType;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.chats.DirectChatResult;
import net.nosial.socialbox.objects.chats.DirectEvent;
import net.nosial.socialbox.objects.contacts.GrantCheck;
import net.nosial.socialbox.objects.contacts.RelationshipEntry;
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.objects.contacts.RelationshipPage;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RelationshipsTest extends ChatTestSupport
{
    @Test
    public void testBlockInvisibleToSender()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        TestUser carol = this.register("carol", TestServers.COFFEE);
        bob.client().contacts().block(alice.address());
        assertTrue(bob.client().contacts().isBlocked(alice.address()));
        assertNull(bob.client().contacts().get(alice.address()));
        assertEquals(Relationship.Tier.BLOCKED, bob.client().contacts().relationship(alice.address()).tier());

        SendResult sent = alice.client().inbox().send(MailDraft.mail(List.of(bob.address(), carol.address()), "Hello", "Hi both"));
        DeliveryResultsShape.assertSame(sent.results().stream().filter(result -> result.recipient().equals(bob.address())).findFirst().orElseThrow(),
                sent.results().stream().filter(result -> result.recipient().equals(carol.address())).findFirst().orElseThrow());

        assertTrue(bob.client().inbox().list(0, null).items().isEmpty());
        assertFalse(eventually(() -> carol.client().inbox().sync(), entries -> !entries.isEmpty()).isEmpty());

        bob.client().contacts().unblock(alice.address());
        assertFalse(bob.client().contacts().isBlocked(alice.address()));
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Again", "Sorry"));
        assertTrue(eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).stream().anyMatch(entry ->
                "Again".equals(entry.summary().subject())));
    }

    @Test
    public void testBlockedDirectChat()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        DirectChat chat = alice.client().chats().startDirect(bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        eventually(() ->
        {
            alice.client().chats().syncDirect();
            return alice.client().chats().direct(chat.chatUuid()).chat().state();
        }, DirectChat.ACTIVE::equals);
        alice.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("Before"), null);
        eventually(() ->
        {
            bob.client().chats().syncDirect();
            return bob.client().chats().direct(chat.chatUuid());
        }, view -> view != null && !view.messages().isEmpty());

        bob.client().contacts().block(alice.address());
        long cursor = bob.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.DIRECT, 0L)), null, 500).streams().getFirst().cursor();
        alice.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("After"), null);
        alice.client().chats().syncDirect();
        assertTrue(bob.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.DIRECT, cursor)), null, 500).streams().getFirst().items()
                .isEmpty());
    }

    @Test
    public void testBlocksDoNotApplyInSharedSpaces()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        ChatAddress chat = alice.client().chats().create(uniqueName("shared"), ChatSettings.group("Shared", null)).chat();
        bob.client().chats().join(chat);
        bob.client().contacts().block(alice.address());
        alice.client().chats().send(chat, ChatContent.text("Still here"), null);
        assertTrue(bob.client().chats().listHistory(chat, null, 20).stream().anyMatch(message -> message.content() != null &&
                "Still here".equals(message.content().text())));
        assertNull(bob.client().contacts().get(alice.address()));
    }

    @Test
    public void testListsHoldNoAddresses()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        TestUser carol = this.register("carol", TestServers.TEAPOT);
        bob.client().contacts().block(alice.address());
        bob.client().inbox().send(MailDraft.mail(List.of(carol.address()), "Hi", "Hi"));
        bob.client().contacts().setTrust(carol.address(), ContactTrust.TRUSTED);
        bob.client().contacts().setTrust(carol.address(), ContactTrust.KNOWN);

        RelationshipPage blocks = bob.client().contacts().listBlocks(-1, null);
        RelationshipPage revocations = bob.client().contacts().listGrants(-1, null);
        assertEquals(1, blocks.entries().size());
        // The reach grant of the first mail, then the trusted one, each replaced
        assertEquals(2, revocations.entries().size());
        String served = new String(Codec.encode(Encoding.JSON, blocks), StandardCharsets.UTF_8) +
                new String(Codec.encode(Encoding.JSON, revocations), StandardCharsets.UTF_8);
        assertNoAddress(served, alice, carol);
        assertTrue(Arrays.equals(RelationshipLog.tag(blocks.salt(), alice.address()), blocks.entries().getFirst().tag()));
    }

    @Test
    public void testBlockedBotEventsAreTaken()
    {
        TestUser owner = this.register("owner", TestServers.COFFEE);
        TestUser user = this.register("user", TestServers.COFFEE);
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        BotCreated created = owner.client().bots().create(uniqueName("silent") + "bot", "Silent");
        PeerAddress address = created.bot().address();
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());
        user.client().contacts().grant(address, List.of(TrustScope.CONTACT, TrustScope.CHATS), 0);
        eventually(() ->
        {
            bot.inbox().sync();
            return bot.contacts().held(user.address());
        }, grant -> grant != null && grant.has(TrustScope.CHATS));
        RelationshipPage list = user.client().contacts().listBlocks(-1, null);
        RelationshipHead head = list.entries().isEmpty() ? null : list.entries().getLast().head();
        user.client().contacts().putBlock(RelationshipEntry.create(user.address(), head, RelationshipEntryType.BLOCK, RelationshipLog.tag(list.salt(),
                address), null, user.client().getIdentityKeyPair()));

        DirectChat chat = bot.chats().startDirect(user.address());
        assertEquals(DirectChat.ACTIVE, chat.state());
        assertTrue(sendRaw(bot, chat).delivered(), "Taken, and dropped");

        bob.client().contacts().block(alice.address());
        DirectChatResult waiting = sendRaw(alice.client(), alice.client().chats().startDirect(bob.address()));
        assertFalse(waiting.delivered());
        assertEquals(0, waiting.error());
    }

    private static DirectChatResult sendRaw(SocialboxClient sender, DirectChat chat)
    {
        ChatContent content = ChatContent.text("Hello");
        ChatMessage message = ChatMessage.create(
                ChatMessage.direct(chat.chatUuid()), sender.getAddress(),
                ChatMessageType.MESSAGE, null, null, content, sender.getIdentityKeyPair());
        ChatEnvelope envelope = ChatCryptography.seal(chat.current().key(),
                chat.chatUuid(), chat.current().epoch(), new DirectEvent(message, content));
        return sender.call(StandardMethod.CHATS_SEND_DIRECT, Map.of("envelopes", List.of(envelope)),
                DirectChatResult[].class)[0];
    }

    @Test
    public void testGrantAndRevocation()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hi", "Hi"));
        assertNull(bob.client().contacts().check(alice.address()));
        alice.client().contacts().setTrust(bob.address(), ContactTrust.TRUSTED);
        assertNotNull(alice.client().contacts().issued(bob.address()));
        assertEquals(Relationship.Tier.TRUSTED, alice.client().contacts().relationship(bob.address()).tier());

        // The mail carried a reach-only pass; the trusted grant may arrive after it
        TrustGrant grant = eventually(() ->
        {
            bob.client().inbox().sync();
            return bob.client().contacts().held(alice.address());
        }, held -> held != null && held.has(TrustScope.CONTACT));
        assertTrue(grant.has(TrustScope.CONTACT));
        assertTrue(bob.client().contacts().isTrustedBy(alice.address()));
        assertTrue(bob.client().inbox().listEntries().stream().noneMatch(entry -> entry.summary() != null &&
                entry.summary().type() == InboxMessageType.CONTACT_GRANT));

        alice.client().contacts().setTrust(bob.address(), ContactTrust.KNOWN);
        // A known contact keeps a reach-only grant, so bob can still write
        assertFalse(alice.client().contacts().issued(bob.address()).has(TrustScope.CONTACT));
        GrantCheck check = bob.client().contacts().check(alice.address());
        assertEquals(GrantStatus.REVOKED, check.status());
        assertEquals(grant.grantUuid(), check.revocation().grantUuid());
        assertNull(bob.client().contacts().held(alice.address()));
        assertEquals(GrantStatus.REVOKED, bob.client().contacts().checkRelationship(grant).status());
    }

    @Test
    public void testForgedGrantRefused()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        TestUser mallory = this.register("mallory", TestServers.TEAPOT);
        ContactsMethods contacts = mallory.client().contacts();

        TrustGrant forged = TrustGrant.create(alice.address(), mallory.address(), List.of(TrustScope.CHATS), 0, Cryptography.generateSigningKeyPair());
        assertEquals(GrantStatus.INVALID, contacts.checkRelationship(forged).status());
        assertEquals(GrantStatus.INVALID, forged.check(contacts.resolve(alice.address(), true), System.currentTimeMillis(), 60_000));

        TrustGrant real = alice.client().contacts().grant(bob.address(), List.of(TrustScope.CHATS), 0);
        assertEquals(GrantStatus.VALID, contacts.checkRelationship(real).status());
        TrustGrant redirected = new TrustGrant(real.grantUuid(), real.grantor(), mallory.address(), real.scopes(), real.issued(), real.expires(),
                real.signer(), real.signature());
        assertEquals(GrantStatus.INVALID, contacts.checkRelationship(redirected).status());
        TrustGrant own = mallory.client().contacts().grant(bob.address(), List.of(TrustScope.CHATS), 0);
        TrustGrant claimed = new TrustGrant(own.grantUuid(), alice.address(), bob.address(), own.scopes(), own.issued(), own.expires(), own.signer(),
                own.signature());
        assertEquals(GrantStatus.INVALID, contacts.checkRelationship(claimed).status());

        TrustGrant expiring = alice.client().contacts().grant(mallory.address(), List.of(TrustScope.CONTACT), System.currentTimeMillis() + 1_000);
        eventually(() -> contacts.checkRelationship(expiring).status(), GrantStatus.EXPIRED::equals);
        alice.client().contacts().revoke(bob.address());
        assertEquals(GrantStatus.REVOKED, contacts.checkRelationship(real).status());
    }

    private static void assertNoAddress(String text, TestUser... users)
    {
        String lower = text.toLowerCase(Locale.ROOT);
        for(TestUser user : users)
        {
            assertFalse(lower.contains(user.address().toString().toLowerCase(Locale.ROOT)), "names " + user.address());
            assertFalse(lower.contains(user.address().username().toLowerCase(Locale.ROOT)), "names " + user.address().username());
        }
    }

    private static final class DeliveryResultsShape
    {
        static void assertSame(DeliveryResult blocked, DeliveryResult accepted)
        {
            assertEquals(DeliveryStatus.DELIVERED, accepted.status());
            assertEquals(accepted.status(), blocked.status());
            assertEquals(accepted.error(), blocked.error());
            assertEquals(accepted.message(), blocked.message());
            assertEquals(accepted.receipt() == null, blocked.receipt() == null);
        }
    }
}
