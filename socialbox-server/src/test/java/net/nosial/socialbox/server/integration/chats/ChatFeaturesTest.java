package net.nosial.socialbox.server.integration.chats;

import java.util.HashMap;
import java.util.ArrayList;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.objects.spaces.SpaceProperty;
import net.nosial.socialbox.enums.spaces.SpacePropertyName;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.classes.UpdateStream;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.Servers;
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

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.objects.chats.ChatChanges;

@Servers(value = {FunctionSet.INBOX, FunctionSet.CHATS}, privateSpaces = true)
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
    public void testServiceMessagesStandAmongTheMessages()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("service"), ChatSettings.group("Service", null)).chat();
        bob.client().chats().join(chat);
        carol.client().chats().join(chat);
        ChatMessage first = alice.client().chats().send(chat, ChatContent.text("First"), null);
        alice.client().chats().setRole(chat, bob.address(), SpaceRole.ADMIN, List.of(SpacePermission.SETTINGS));
        bob.client().chats().setProperty(chat, SpacePropertyName.TOPIC, "Harvest");
        ChatMessage second = alice.client().chats().send(chat, ChatContent.text("Second"), null);
        long until = System.currentTimeMillis() + 3_600_000;
        alice.client().chats().ban(chat, carol.address(), until);
        assertError(StandardError.SPACE_LOG_INVALID, () -> carol.client().chats().setProperty(chat, SpacePropertyName.TOPIC, "Mine"));

        List<ChatMessageView> history = eventually(() -> bob.client().chats().listHistory(chat, null, 50).reversed(), views -> bob.client().chats()
                .readServiceMessages(chat, views).values().stream().flatMap(List::stream).filter(service -> service.type() == ChatServiceType.JOINED)
                .flatMap(service -> service.peers().stream()).toList().containsAll(List.of(bob.address(), carol.address())));
        Map<Long, List<ChatServiceMessage>> says = bob.client().chats().readServiceMessages(chat, history);
        List<Object> told = new ArrayList<>();
        for(ChatMessageView view : history)
        {
            if(!view.isService())
            {
                told.add(view.message().messageUuid());
                continue;
            }

            assertNull(view.message());
            says.get(view.seq()).stream().filter(service -> service.type() != ChatServiceType.JOINED && service.type() != ChatServiceType.LEFT)
                    .forEach(service -> told.add(service.type()));
        }

        assertEquals(List.of(ChatServiceType.CREATED, first.messageUuid(), ChatServiceType.PROMOTED, ChatServiceType.SETTINGS_CHANGED, second.messageUuid(),
                ChatServiceType.BANNED), told);
        Map<ChatServiceType, ChatServiceMessage> byType = new HashMap<>();
        says.values().forEach(services -> services.forEach(service -> byType.put(service.type(), service)));
        assertEquals(alice.address(), byType.get(ChatServiceType.PROMOTED).actor());
        assertEquals(List.of(bob.address()), byType.get(ChatServiceType.PROMOTED).peers());
        assertEquals(bob.address(), byType.get(ChatServiceType.SETTINGS_CHANGED).actor());
        assertEquals(List.of(new SpaceProperty(SpacePropertyName.TOPIC, "Harvest")), byType.get(ChatServiceType.SETTINGS_CHANGED).properties());
        assertEquals(until, byType.get(ChatServiceType.BANNED).until());

        NotificationEntry promoted = this.awaitNotification(bob, NotificationCategory.CHAT_ROLE.getName());
        assertEquals("Service", promoted.content().title());
        assertNull(promoted.content().text());
        assertEquals(SpaceRole.ADMIN, promoted.content().details().role());
        assertTrue(promoted.content().actions().stream().allMatch(action -> action.label() == null));
        NotificationEntry banned = this.awaitNotification(carol, NotificationCategory.CHAT_BANNED.getName());
        assertNull(banned.content().text());
        assertEquals(until, banned.content().details().until());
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
