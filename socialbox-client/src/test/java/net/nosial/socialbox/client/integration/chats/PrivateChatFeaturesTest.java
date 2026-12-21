package net.nosial.socialbox.client.integration.chats;

import java.util.ArrayList;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.objects.chats.PrivateChatView;
import java.util.HashMap;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.spaces.SpacePropertyName;
import net.nosial.socialbox.objects.spaces.SpaceProperty;
import net.nosial.socialbox.objects.chats.ChatService;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.ChatCryptography;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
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

@Servers(value = FunctionSet.INBOX, home = FunctionSet.CHATS, privateSpaces = true)
public class PrivateChatFeaturesTest extends ChatTestSupport
{
    @Test
    public void testPrivateTypists()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.home);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Hush", null));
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
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = alice.client().chats().create(uniqueName("service"), ChatSettings.group("Before", null)).chat();
        bob.client().chats().join(chat);
        ChatMessage pinned = alice.client().chats().send(chat, ChatContent.text("Rules"), null);
        alice.client().chats().append(chat, ChatEntryType.SETTINGS, null, null, null, ChatSettings.group("After", "New description"), null);
        long until = System.currentTimeMillis() + 3_600_000;
        alice.client().chats().mute(chat, bob.address(), until);
        alice.client().chats().unmute(chat, bob.address());
        alice.client().chats().append(chat, ChatEntryType.PIN, null, null, null, null, pinned.messageUuid());
        bob.client().chats().leave(chat);

        // Bob's join and leave come in batches the origin signs, one per window
        List<ChatMessageView> history = eventually(() -> alice.client().chats().listHistory(chat, null, 50).reversed(), views -> peerTypes(alice, chat, views,
                bob.address()).containsAll(List.of(ChatServiceType.JOINED, ChatServiceType.LEFT)));
        Map<Long, List<ChatServiceMessage>> says = alice.client().chats().readServiceMessages(chat, history);
        Map<ChatServiceType, ChatServiceMessage> byType = new HashMap<>();
        says.values().forEach(services -> services.forEach(service -> byType.put(service.type(), service)));
        assertEquals(List.of(new SpaceProperty(SpacePropertyName.TITLE, "After"), new SpaceProperty(SpacePropertyName.DESCRIPTION, "New description")),
                byType.get(ChatServiceType.SETTINGS_CHANGED).properties());
        assertEquals(until, byType.get(ChatServiceType.MUTED).until());
        assertEquals(List.of(bob.address()), byType.get(ChatServiceType.MUTED).peers());
        assertTrue(byType.containsKey(ChatServiceType.UNMUTED));
        assertEquals(pinned.messageUuid(), byType.get(ChatServiceType.PINNED).messageUuid());

        // An entry the log does not hold tells nothing, even signed by the owner
        ChatEntry muted = history.stream().filter(view -> view.service() != null && view.service().entry() != null && view.service().entry().type() ==
                ChatEntryType.MUTE).findFirst().orElseThrow().service().entry();
        ChatEntry invented = new ChatEntry(chat, muted.seq(), muted.prev(), ChatEntryType.BAN, muted.actor(), muted.target(), null, null, null, null, 0, null,
                muted.time(), muted.signer(), muted.signature());
        ChatEntry ahead = new ChatEntry(chat, muted.seq() + 1_000, muted.prev(), ChatEntryType.BAN, muted.actor(), muted.target(), null, null, null, null, 0,
                null, muted.time(), muted.signer(), muted.signature());
        assertTrue(alice.client().chats().readServiceMessages(chat, List.of(view(new ChatService(invented, null)), view(new ChatService(ahead, null)),
                view(new ChatService(null, null)))).isEmpty());

        ChatRosterBatch genuine = history.stream().filter(view -> view.service() != null && view.service().roster() != null).findFirst().orElseThrow()
                .service().roster();
        ChatRosterBatch forged = ChatRosterBatch.create(chat, genuine.modseq(), List.of(ChatRosterChange.create(chat, ChatRosterEventType.JOIN, alice.address(),
                SigningKeyPair.generate())), SigningKeyPair.generate());
        ChatRosterChange first = genuine.changes().getFirst();
        ChatRosterBatch altered = new ChatRosterBatch(chat, genuine.modseq(), genuine.time(), List.of(new ChatRosterChange(chat, ChatRosterEventType.LEAVE,
                first.account(), first.time(), first.signer(), first.signature())), genuine.signer(), genuine.signature());
        assertTrue(alice.client().chats().verify(view(new ChatService(null, genuine))));
        assertFalse(alice.client().chats().verify(view(new ChatService(null, forged))));
        assertFalse(alice.client().chats().verify(view(new ChatService(null, altered))));
        ChatAddress other = alice.client().chats().create(uniqueName("other"), ChatSettings.group("Other", null)).chat();
        assertTrue(alice.client().chats().readServiceMessages(other, List.of(view(new ChatService(null, genuine)))).isEmpty());

        assertEquals(1, alice.client().chats().readServiceMessages(chat, List.of(ChatMessageView.of(new ChatService(null, genuine), 1, 1),
                ChatMessageView.of(new ChatService(null, genuine), 2, 2))).size());
    }

    private static ChatMessageView view(ChatService service)
    {
        return ChatMessageView.of(service, 1, 1);
    }

    /**
     * Returns the types of the service messages about an account.
     */
    private static List<ChatServiceType> peerTypes(TestUser reader, ChatAddress chat, List<ChatMessageView> views, PeerAddress account)
    {
        return reader.client().chats().readServiceMessages(chat, views).values().stream().flatMap(List::stream).filter(service -> service.peers()
                .contains(account)).map(ChatServiceMessage::type).toList();
    }

    @Test
    public void testPrivateServiceMessages()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Hush", null));
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        ChatMessage between = bob.client().chats().send(chat, ChatContent.text("Between"), null);
        alice.client().chats().setProperty(chat, SpacePropertyName.RULES, "No spoilers\nBe kind");
        alice.client().chats().mute(chat, bob.address(), 0);

        PrivateChatView view = bob.client().chats().readPrivate(chat);
        List<Object> told = new ArrayList<>();
        for(ChatMessageView message : view.messages())
        {
            if(message.isService())
            {
                view.services().get(message.seq()).forEach(service -> told.add(service.type()));
            }
            else
            {
                told.add(message.message().messageUuid());
            }
        }

        assertEquals(List.of(ChatServiceType.CREATED, ChatServiceType.INVITED, ChatServiceType.JOINED, between.messageUuid(), ChatServiceType.SETTINGS_CHANGED,
                ChatServiceType.MUTED), told);
        assertEquals("No spoilers\nBe kind", view.state().getSettings().property(SpacePropertyName.RULES));
        assertEquals(List.of(bob.address()), view.services().values().stream().flatMap(List::stream).filter(service -> service.type() == ChatServiceType.JOINED)
                .findFirst().orElseThrow().peers());
    }

    @Test
    public void testPrivateMentions()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Hush", null));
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
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Hush", null));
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
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.home);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Hush", null));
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
