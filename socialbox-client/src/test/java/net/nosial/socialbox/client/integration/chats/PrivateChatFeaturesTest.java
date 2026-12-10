package net.nosial.socialbox.client.integration.chats;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.ChatCryptography;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.chats.ChatRosterEventType;
import net.nosial.socialbox.enums.chats.ChatServiceType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatChanges;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatRecord;
import net.nosial.socialbox.objects.chats.ChatRosterBatch;
import net.nosial.socialbox.objects.chats.ChatRosterChange;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatSignal;
import net.nosial.socialbox.objects.chats.ChatSubscription;
import net.nosial.socialbox.objects.chats.ChatTyping;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PrivateChatFeaturesTest extends ChatTestSupport
{
    @Test
    public void testPrivateTypists()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        TestUser carol = this.register("carol", TestServers.COFFEE);
        ChatAddress chat = alice.client().chats().createPrivate(TestServers.COFFEE, ChatSettings.privateGroup("Hush", null));
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        alice.client().chats().invite(chat, carol.address());
        carol.client().chats().acceptInvite(this.awaitMessage(carol, InboxMessageType.CHAT_INVITE));
        alice.client().chats().subscribeLive(List.of(chat), false, live -> { }, signal -> { });

        eventually(() ->
        {
            bob.client().chats().typing(chat);
            carol.client().chats().typing(chat);
            return alice.client().chats().getTypists(chat.toString());
        }, typists -> Set.copyOf(typists).equals(Set.of(bob.address(), carol.address())));
    }

    @Test
    public void testPublicServiceMessages()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        ChatAddress chat = alice.client().chats().create("service" + System.nanoTime() % 100000, ChatSettings.group("Before", null)).chat();
        bob.client().chats().join(chat);
        ChatMessage pinned = alice.client().chats().send(chat, ChatContent.text("Rules"), null);
        alice.client().chats().append(chat, ChatEntryType.SETTINGS, null, null, null, ChatSettings.group("After", "New description"), null);
        long until = System.currentTimeMillis() + 3_600_000;
        alice.client().chats().mute(chat, bob.address(), until);
        alice.client().chats().unmute(chat, bob.address());
        alice.client().chats().append(chat, ChatEntryType.PIN, null, null, null, null, pinned.messageUuid());
        bob.client().chats().leave(chat);

        List<ChatServiceMessage> log = alice.client().chats().listServiceMessages(chat);
        List<ChatServiceType> types = log.stream().map(ChatServiceMessage::type).toList();
        assertTrue(types.containsAll(List.of(ChatServiceType.CREATED, ChatServiceType.TITLE_CHANGED, ChatServiceType.DESCRIPTION_CHANGED,
                ChatServiceType.MUTED, ChatServiceType.UNMUTED, ChatServiceType.PINNED)), types.toString());
        ChatServiceMessage muted = log.stream().filter(service -> service.type() == ChatServiceType.MUTED).findFirst().orElseThrow();
        assertEquals(until, muted.until());
        assertEquals(bob.address(), muted.target());
        assertEquals("After", log.stream().filter(service -> service.type() == ChatServiceType.TITLE_CHANGED).findFirst().orElseThrow().text());
        assertTrue(muted.describe(PeerAddress::toString).contains("muted " + bob.address() + " until"));

        // The roster holds Bob's join and leave, signed by the origin in batches (one per window), in the change stream
        ChatChanges changes = eventually(() -> alice.client().chats().listChanges(chat, 0, 100), read -> read.roster().stream().flatMap(batch ->
                batch.changes().stream()).filter(change -> change.account().equals(bob.address())).count() == 2);
        assertEquals(List.of(ChatRosterEventType.JOIN, ChatRosterEventType.LEAVE), changes.roster().stream().flatMap(batch -> batch.changes().stream())
                .filter(change -> change.account().equals(bob.address())).map(ChatRosterChange::type).toList());
        assertTrue(changes.roster().stream().allMatch(batch -> alice.client().chats().verifyRoster(chat, batch)));
        List<ChatServiceMessage> roster = alice.client().chats().listServiceMessages(changes).stream().filter(ChatServiceMessage::roster).toList();
        assertEquals(List.of(ChatServiceType.JOINED, ChatServiceType.LEFT), roster.stream().filter(service -> bob.address().equals(service.actor()))
                .map(ChatServiceMessage::type).toList());

        // A roster batch the origin did not sign, or one altered after signing, is refused
        ChatRosterBatch genuine = changes.roster().getFirst();
        ChatRosterBatch forged = ChatRosterBatch.create(chat, genuine.modseq(), List.of(ChatRosterChange.create(chat, ChatRosterEventType.JOIN, alice.address(),
                SigningKeyPair.generate())), SigningKeyPair.generate());
        ChatRosterChange first = genuine.changes().getFirst();
        ChatRosterBatch altered = new ChatRosterBatch(chat, genuine.modseq(), genuine.time(), List.of(new ChatRosterChange(chat, ChatRosterEventType.LEAVE,
                first.account(), first.time(), first.signer(), first.signature())), genuine.signer(), genuine.signature());
        assertFalse(alice.client().chats().verifyRoster(chat, forged));
        assertFalse(alice.client().chats().verifyRoster(chat, altered));
        assertTrue(alice.client().chats().listServiceMessages(new ChatChanges(chat, List.of(), List.of(), 0, false, List.of(forged, altered))).isEmpty());
    }

    @Test
    public void testPrivateServiceMessages()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        ChatAddress chat = alice.client().chats().createPrivate(TestServers.COFFEE, ChatSettings.privateGroup("Hush", null));
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        alice.client().chats().append(chat, ChatEntryType.SETTINGS, null, null, null, ChatSettings.privateGroup("Quiet", null), null);
        alice.client().chats().mute(chat, bob.address(), 0);

        List<ChatServiceMessage> services = bob.client().chats().listServiceMessages(chat);
        List<ChatServiceType> types = services.stream().map(ChatServiceMessage::type).toList();
        assertTrue(types.containsAll(List.of(ChatServiceType.CREATED, ChatServiceType.INVITED, ChatServiceType.JOINED, ChatServiceType.TITLE_CHANGED,
                ChatServiceType.MUTED)), types.toString());
        assertTrue(services.stream().noneMatch(ChatServiceMessage::roster));
        assertEquals(bob.address(), services.stream().filter(service -> service.type() == ChatServiceType.JOINED).findFirst().orElseThrow().actor());
    }

    @Test
    public void testPrivateMentions()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        ChatAddress chat = alice.client().chats().createPrivate(TestServers.COFFEE, ChatSettings.privateGroup("Hush", null));
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        alice.client().chats().send(chat, ChatContent.text("Over to you @" + bob.address()), null);

        NotificationEntry mention = this.awaitNotification(bob, "chats.mention");
        assertEquals(alice.address(), mention.sender());
        assertEquals(chat, mention.content().link().target());
    }

    @Test
    public void testBackdatedPrivateMessageRefused()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        ChatAddress chat = alice.client().chats().createPrivate(TestServers.COFFEE, ChatSettings.privateGroup("Hush", null));
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        bob.client().chats().send(chat, ChatContent.text("Before the mute"), null);
        alice.client().chats().mute(chat, bob.address(), 0);

        ChatSubscription subscription = bob.client().chats().listSubscriptions().stream().filter(candidate -> candidate.chat().equals(chat)).findFirst()
                .orElseThrow();
        long now = System.currentTimeMillis();
        try(PrivateSpaceSession<ChatRecord> session = new PrivateSpaceSession<>(bob.client(), chat, subscription.nonce(), subscription.secrets(), null,
                ChatRecord.class, record -> RecordClass.CONTENT))
        {
            session.put(List.of(dated(bob, chat, "Backdated", now - 600_000), dated(bob, chat, "From the future", now + 600_000)));
        }

        List<String> texts = alice.client().chats().readPrivate(chat).messages().stream().map(view -> view.content() == null ? null :
                view.content().text()).filter(Objects::nonNull).toList();
        assertTrue(texts.contains("Before the mute"));
        assertFalse(texts.contains("Backdated"));
        assertFalse(texts.contains("From the future"));
    }

    @Test
    public void testForgedPrivateTypingDropped()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        TestUser carol = this.register("carol", TestServers.COFFEE);
        ChatAddress chat = alice.client().chats().createPrivate(TestServers.COFFEE, ChatSettings.privateGroup("Hush", null));
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        alice.client().chats().invite(chat, carol.address());
        carol.client().chats().acceptInvite(this.awaitMessage(carol, InboxMessageType.CHAT_INVITE));
        alice.client().chats().subscribeLive(List.of(chat), false, live -> { }, signal -> { });

        ChatSubscription subscription = bob.client().chats().listSubscriptions().stream().filter(candidate -> candidate.chat().equals(chat)).findFirst()
                .orElseThrow();
        try(PrivateSpaceSession<ChatRecord> session = new PrivateSpaceSession<>(bob.client(), chat, subscription.nonce(), subscription.secrets(), null,
                ChatRecord.class, record -> RecordClass.CONTENT))
        {
            var current = session.current();
            byte[] key = SpaceCryptography.contentKey(SpaceType.CHAT,
                    session.getNonce(), current.epoch(), current.member());
            SigningKeyPair bobKey = bob.client().getIdentityKeyPair();
            eventually(() ->
            {
                // Bob names Carol, signing with his own key, and once with a made-up signature of hers
                ChatTyping asCarol = ChatTyping.create(chat.toString(),
                        carol.address(), ChatSignal.TYPING, bobKey);
                ChatTyping unsigned = new ChatTyping(chat.toString(),
                        carol.address(), ChatSignal.TYPING, System.currentTimeMillis(),
                        carol.client().getIdentityKeyPair().publicKey(), new byte[3309]);
                for(var forged : List.of(asCarol, unsigned))
                {
                    byte[] sealed = ChatCryptography.sealSignal(key, chat.toString(), current.epoch(), forged);
                    session.getClient().call(StandardMethod.CHATS_SIGNAL, Map.of("chat", chat.toString(), "sealed",
                            sealed, "proof", session.proof(StandardMethod.CHATS_SIGNAL.getName(),
                                    SpaceCryptography.digestContainer(chat.toString()), false)), Boolean.class);
                }

                bob.client().chats().typing(chat);
                return alice.client().chats().getTypists(chat.toString());
            }, typists -> typists.contains(bob.address()));
        }

        assertFalse(alice.client().chats().getTypists(chat.toString()).contains(carol.address()));
    }

    /**
     * Creates a signed chat record for the given user, chat, text content, and timestamp.
     *
     * @param user The test user whose identity key signs the message.
     * @param chat The chat address to which the message belongs.
     * @param text The text content of the message.
     * @param time The message timestamp.
     * @return A chat record containing the signed message and its content.
     */
    private static ChatRecord dated(TestUser user, ChatAddress chat, String text, long time)
    {
        ChatContent content = ChatContent.text(text);
        SigningKeyPair key = user.client().getIdentityKeyPair();
        byte[] hash = Cryptography.hash(ChatMessage.encode(content));
        UUID id = Uuids.generate();
        ChatMessage unsigned = new ChatMessage(chat.toString(), id, user.address(), ChatMessageType.MESSAGE, null, null, hash, time, key.publicKey(),
                new byte[0]);
        ChatMessage signed = new ChatMessage(chat.toString(), id, user.address(), ChatMessageType.MESSAGE, null, null, hash, time, key.publicKey(),
                key.sign(unsigned.tbs()));
        return new ChatRecord(null, signed, content);
    }
}
