package net.nosial.socialbox.server.integration.chats;

import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.classes.UpdateStream;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.interfaces.EventListenerInterface;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.chats.ChatServiceType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatRecord;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatSignal;
import net.nosial.socialbox.objects.chats.ChatSubscription;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.objects.chats.ChatChanges;

public class ChatFeaturesTest extends ChatTestSupport
{
    @Test
    public void testPublicTypists()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("typing"), ChatSettings.group("Typing", null)).chat();
        bob.client().chats().join(chat);
        carol.client().chats().join(chat);
        alice.client().chats().subscribeLive(List.of(chat), false, live -> { }, signal -> { });

        List<PeerAddress> both = eventually(() ->
        {
            bob.client().chats().typing(chat);
            carol.client().chats().typing(chat);
            return alice.client().chats().getTypists(chat.toString());
        }, typists -> typists.containsAll(List.of(bob.address(), carol.address())));
        assertFalse(both.contains(alice.address()));

        bob.client().chats().send(chat, ChatContent.text("Done typing"), null);
        eventually(() -> alice.client().chats().getTypists(chat.toString()), typists -> !typists.contains(bob.address()) &&
                typists.contains(carol.address()));
        eventually(() -> alice.client().chats().getTypists(chat.toString()), List::isEmpty, alice.client().chats().typingTtl(chat.toString()) + 5_000);
    }

    @Test
    public void testDirectTypingAcrossServers()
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
        bob.client().chats().subscribeLive(List.of(), true, live -> { }, signal -> { });

        String key = ChatMessage.direct(chat.chatUuid());
        eventually(() ->
        {
            alice.client().chats().typingDirect(chat.chatUuid());
            return bob.client().chats().getTypists(key);
        }, typists -> typists.equals(List.of(alice.address())));

        alice.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("Typed"), null);
        eventually(() ->
        {
            bob.client().chats().syncDirect();
            return bob.client().chats().getTypists(key);
        }, List::isEmpty);
    }

    @Test
    public void testPublicMentions()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("mention"), ChatSettings.group("Mentions", null)).chat();
        bob.client().chats().join(chat);
        carol.client().chats().join(chat);
        ChatMessage hey = bob.client().chats().send(chat, ChatContent.text("Hey " + carol.address() + ", look"), null);
        ChatMessageView served = alice.client().chats().getMessages(chat, List.of(hey.messageUuid())).getFirst();
        assertEquals(List.of(carol.address()), served.content().mentions());

        NotificationEntry mention = this.awaitNotification(carol, "chats.mention");
        assertNotNull(mention.content().link());
        assertEquals(chat, mention.content().link().target());

        alice.client().contacts().block(bob.address());
        bob.client().chats().send(chat, ChatContent.text("Still here, " + alice.address()), null);
        carol.client().chats().send(chat, ChatContent.text("Ping " + alice.address()), null);
        NotificationEntry forAlice = this.awaitNotification(alice, "chats.mention");
        assertTrue(forAlice.participants().stream().noneMatch(participant -> participant.address().contains(bob.address().toString())),
                forAlice.participants().toString());
        assertTrue(alice.client().chats().listHistory(chat, null, 10).stream().anyMatch(view -> view.content() != null && view.content().text() != null &&
                view.content().text().startsWith("Still here")));
    }

    @Test
    public void testTypingOverLongPoll()
    {
        TestUser alice = this.register("alice", this.home, TransportType.HTTP);
        TestUser bob = this.register("bob", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("polled"), ChatSettings.group("Polled", null)).chat();
        bob.client().chats().join(chat);
        Map<String, Long> streams = new LinkedHashMap<>();
        streams.put(chat.toString(), null);
        List<ChatSignal> heard = new CopyOnWriteArrayList<>();
        try(UpdateStream stream = alice.client().openUpdateStream(streams))
        {
            stream.addListener(new EventListenerInterface()
            {
                @Override
                public void onEvent(Event event)
                {
                }

                @Override
                public void onUpdate(UpdatePage page)
                {
                    if(page.signal() != null)
                    {
                        heard.add(page.signal());
                    }
                }
            });

            eventually(() ->
            {
                bob.client().chats().typing(chat);
                return alice.client().chats().getTypists(chat.toString());
            }, typists -> typists.contains(bob.address()));
        }

        assertTrue(heard.stream().anyMatch(signal -> bob.address().equals(signal.from())));
        assertTrue(alice.client().updates().poll(List.of(UpdateCursor.of(chat.toString(), null)), null, null)
                .streams().stream().allMatch(page -> page.signal() == null));
    }

    @Test
    public void testRosterHistory()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("roster"), ChatSettings.group("Roster", null)).chat();
        bob.client().chats().join(chat);
        carol.client().chats().join(chat);
        carol.client().chats().leave(chat);

        List<ChatServiceMessage> history = eventually(() -> bob.client().chats().listRosterHistory(chat, null, 50), read -> read.stream().filter(service ->
                carol.address().equals(service.actor())).count() == 2);
        assertEquals(List.of(ChatServiceType.JOINED, ChatServiceType.LEFT), history.stream().filter(service -> carol.address().equals(service.actor()))
                .map(ChatServiceMessage::type).toList());
        assertTrue(history.stream().anyMatch(service -> bob.address().equals(service.actor()) && service.type() == ChatServiceType.JOINED));
        List<ChatServiceMessage> newest = bob.client().chats().listRosterHistory(chat, null, 1);
        assertFalse(newest.isEmpty());
        assertTrue(newest.size() <= history.size());
        assertTrue(newest.stream().allMatch(service -> service.position() == newest.getFirst().position()));
        assertError(StandardError.FORBIDDEN, () -> carol.client().chats().listRosterHistory(chat, null, 50));
    }

    @Test
    public void testRecordsCarryStoreTime()
    {
        TestUser alice = this.register("alice", this.home);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Stored", null));
        long before = System.currentTimeMillis();
        alice.client().chats().send(chat, ChatContent.text("Stored"), null);
        long after = System.currentTimeMillis();
        ChatSubscription subscription = alice.client().chats().listSubscriptions().stream().filter(candidate -> candidate.chat().equals(chat)).findFirst()
                .orElseThrow();
        long skew = ProtocolConstant.MAX_CLOCK_SKEW.getValue();
        try(PrivateSpaceSession<ChatRecord> session = new PrivateSpaceSession<>(alice.client(), chat, subscription.nonce(), subscription.secrets(),
                null, ChatRecord.class, record -> RecordClass.CONTENT))
        {
            PrivateSpaceSession.Opened<ChatRecord> stored = session.sync().stream().filter(opened -> opened.record().message() != null)
                    .findFirst().orElseThrow();
            assertTrue(stored.stored() >= before - skew && stored.stored() <= after + skew, String.valueOf(stored.stored()));
            assertTrue(stored.isStoredAfter(stored.record().message().time(), skew));
            assertFalse(stored.isStoredAfter(stored.stored() + skew + 1, skew));
        }
    }

;

    @Test
    public void testJoinedChatsArePushedWithoutSubscribing() throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = alice.client().chats().create(uniqueName("auto"), ChatSettings.group("Auto", null)).chat();
        bob.client().chats().join(chat);
        SocialboxClient remote = bob.client().forDomain(this.home);
        List<UpdatePage> pushed = new CopyOnWriteArrayList<>();
        remote.addUpdateListener(pushed::add);

        dropConnection(remote);
        assertTrue(remote.reconnect());
        bob.client().chats().resolve(chat);
        alice.client().chats().send(chat, ChatContent.text("Pushed by itself"), null);
        eventually(() -> pushed, pages -> pages.stream().anyMatch(page -> chat.toString().equals(page.stream()) && !page.items().isEmpty() &&
                Codec.convert(page.items().getFirst(), ChatChanges.class).messages().stream().anyMatch(message -> message.content() != null &&
                        "Pushed by itself".equals(message.content().text()))));
    }
}
