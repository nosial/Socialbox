package net.nosial.socialbox.client.integration.history;

import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.chats.ChatContent;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.client.methods.ChatsMethods;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.LocalHistory;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.InboxMethods;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.chats.KeptDirectEvent;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers({FunctionSet.INBOX, FunctionSet.CHATS})
public class LocalHistoryTest extends ChatTestSupport
{
    @Test
    public void testKeptMail(@TempDir Path directory) throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        var settings = bob.client().inbox().getSettings();
        bob.client().inbox().setSettings(new InboxSettings(settings.message(), settings.share(),
                settings.invitation(), settings.notification(), 2000, settings.bots()));
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Kept", "Still here later"));
        try(LocalHistory history = bob.client().openHistory(directory))
        {
            MailboxEntry entry = eventually(() ->
            {
                bob.client().inbox().sync();
                return bob.client().inbox().listEntries();
            }, entries -> !entries.isEmpty()).getFirst();
            assertEquals(1, history.keepMail(false));
            assertEquals(0, history.keepMail(false));

            // The server lets it go after the retention, but the device still has it
            eventually(() ->
            {
                bob.client().inbox().sync();
                return bob.client().inbox().listEntries();
            }, List::isEmpty);
            assertEquals(entry.item().deliveryUuid(), bob.client().inbox().listKeptEntries().getFirst().item().deliveryUuid());
            List<MailboxEntry> kept = bob.client().inbox().listKeptEntries();
            assertEquals(1, kept.size());
            assertTrue(InboxMethods.isKept(kept.getFirst()));
            assertTrue(kept.getFirst().verification().isVerified());
            assertEquals("Kept", kept.getFirst().summary().subject());
            OpenedMessage opened = bob.client().inbox().open(kept.getFirst());
            assertEquals("Still here later", opened.mail().text());
            assertNotNull(bob.client().inbox().toMailFile(kept.getFirst(), false));

            bob.client().inbox().deleteForGood(kept);
            assertTrue(bob.client().inbox().listKeptEntries().isEmpty());
        }
    }

    @Test
    public void testKeptObjectsAndState(@TempDir Path directory) throws Exception
    {
        TestUser bob = this.register("bob", this.home);
        String space = "#" + uniqueName("lounge") + "@" + this.home;
        try(LocalHistory history = bob.client().openHistory(directory))
        {
            for(int i = 1; i <= 5; i++)
            {
                history.keep(space, "m" + i, i * 1000L, Map.of("text", "message " + i));
            }

            history.keep(space, "m3", 3000L, Map.of("text", "message 3, edited"));
            history.forget(space, "m2");
            assertEquals(List.of("message 5", "message 4"), texts(history.before(space, Long.MAX_VALUE, 2, Map.class)));
            assertEquals(List.of("message 3, edited", "message 1"), texts(history.before(space, 4000L, 10, Map.class)));
            assertTrue(history.before("#" + uniqueName("empty") + "@" + this.home, Long.MAX_VALUE, 10, Map.class).isEmpty());
            history.saveState("direct-chats", Map.of("answer", 42));
        }

        SocialboxClient laptop = this.signIn(bob.identity());
        try(LocalHistory history = laptop.openHistory(directory))
        {
            assertEquals(42, ((Number) history.loadState("direct-chats", Map.class).get("answer")).intValue());
            assertEquals("message 3, edited", history.get(space, "m3", Map.class).get("text"));
        }
    }

    @Test
    public void testDamagedCursorsRecover(@TempDir Path directory) throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        String space = "#" + uniqueName("lounge") + "@" + this.home;
        try(LocalHistory history = bob.client().openHistory(directory))
        {
            var stream = history.follow();
            alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "One", "First"));
            eventually(() -> history.getCursors().getOrDefault(UpdateStreams.INBOX, 0L), cursor -> cursor > 0);
            history.keep(space, "m1", 1000L, Map.of("text", "kept"));
            stream.close();
        }

        Path cursors = directory.resolve("cursors.sbx");
        byte[] bytes = Files.readAllBytes(cursors);
        // Altered inside the sealed part, the header still names the right key but the contents no longer open
        bytes[bytes.length - 3] ^= 0x5a;
        Files.write(cursors, bytes);
        try(LocalHistory history = bob.client().openHistory(directory))
        {
            assertTrue(history.isUnlocked());
            assertEquals(null, history.getSetAside());
            assertTrue(history.getCursors().isEmpty());
            assertEquals("kept", history.get(space, "m1", Map.class).get("text"));
            var stream = history.follow();
            // Read again from the start, the mail is delivered again and supersedes its own record
            eventually(() -> history.getCursors().getOrDefault(UpdateStreams.INBOX, 0L), cursor -> cursor > 0);
            stream.close();
        }

        try(var files = Files.list(directory))
        {
            assertEquals(1, files.filter(path -> path.getFileName().toString().startsWith("cursors.sbx.damaged-")).count());
        }

        // Cut short, not even its header reads
        Files.write(cursors, Arrays.copyOf(Files.readAllBytes(cursors), 10));
        try(LocalHistory history = bob.client().openHistory(directory))
        {
            assertTrue(history.isUnlocked());
            assertEquals("kept", history.get(space, "m1", Map.class).get("text"));
            assertTrue(history.has(space));
        }

        // The cursors saved since open normally
        try(LocalHistory history = bob.client().openHistory(directory))
        {
            assertTrue(history.isUnlocked());
            assertEquals(null, history.getSetAside());
        }
    }

    @Test
    public void testInvitationRules()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        DirectChat chat = alice.client().chats().startDirect(bob.address());
        OpenedMessage invite = this.awaitMessage(bob, InboxMessageType.CHAT_INVITE);
        assertNotNull(bob.client().chats().readInvite(invite));
        assertFalse(bob.client().chats().isAnswered(invite));
        assertFalse(bob.client().chats().answersItself(invite));

        String joined = bob.client().chats().answer(invite, true);
        assertEquals("direct:" + chat.chatUuid(), joined);
        assertTrue(bob.client().chats().isAnswered(invite));
        eventually(() ->
        {
            bob.client().chats().syncDirect();
            return bob.client().chats().listDirectChatsWith(alice.address());
        }, chats -> chats.stream().anyMatch(candidate -> DirectChat.ACTIVE.equals(candidate.state())));
        // Once answered, it is never applied again
        assertFalse(bob.client().chats().answersItself(invite));
    }

    @SuppressWarnings("rawtypes")
    private static List<Object> texts(List<Map> objects)
    {
        return objects.stream().map(object -> object.get("text")).toList();
    }

    @Test
    public void testMailForgottenByTheServer(@TempDir Path phoneHistory, @TempDir Path laptopHistory) throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        InboxSettings settings = bob.client().inbox().getSettings();
        bob.client().inbox().setSettings(new InboxSettings(settings.message(), settings.share(), settings.invitation(), settings.notification(), 2000, settings.bots()));

        try(LocalHistory phone = bob.client().openHistory(phoneHistory))
        {
            alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Remember this", "Kept by the phone"));
            eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty());
            assertEquals(1, phone.keepMail(false));

            eventually(() ->
            {
                bob.client().inbox().sync();
                return bob.client().inbox().listEntries();
            }, List::isEmpty);
            assertEquals(1, bob.client().inbox().listKeptEntries().size());

            SocialboxClient laptop = this.signIn(bob.identity());
            try(LocalHistory late = laptop.openHistory(laptopHistory))
            {
                laptop.inbox().sync();
                assertTrue(laptop.inbox().listKeptEntries().isEmpty());
                bob.client().sync().pull();
                assertEquals(1, phone.answerHandoffs());

                laptop.sync().pull();
                assertEquals(1, late.completeHandoffs());
                List<MailboxEntry> kept = laptop.inbox().listKeptEntries();
                assertEquals(1, kept.size());
                assertEquals("Kept by the phone", laptop.inbox().open(kept.getFirst()).mail().text());
                assertTrue(kept.getFirst().verification().isVerified());
            }
        }
    }

    @Test
    public void testHiddenDirectEventsAreFound(@TempDir Path directory) throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        UUID chat = alice.client().chats().startDirect(bob.address()).chatUuid();
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        SocialboxClient deceived = this.malicious(bob.identity(), "events-hide");
        try(LocalHistory history = deceived.openHistory(directory))
        {
            // A first page starts the history's position, and the server hides every event of it and after it
            alice.client().chats().sendDirect(chat, ChatContent.text("Hello"), null);
            history.onUpdate(eventually(() -> deceived.updates().poll(List.of(UpdateCursor.of(UpdateStreams.DIRECT, 0L)), null, null).streams().getFirst(),
                    page -> page.cursor() > 0));
            history.checkDirectArrivals();
            // What this device could open is kept opened, since the chat's older keys are deleted
            List<KeptDirectEvent> kept = new ArrayList<>();
            history.archive(UpdateStreams.DIRECT).latest().forEach(item -> kept.add(Codec.decode(Encoding.MSGPACK, item.object(), KeptDirectEvent.class)));
            assertTrue(kept.stream().allMatch(event -> (event.event() == null) != (event.envelope().sealed() == null)));
            assertTrue(kept.stream().anyMatch(event -> event.event() != null));
            alice.client().chats().sendDirect(chat, ChatContent.text("Can you see this?"), null);
            eventually(() ->
            {
                bob.client().chats().syncDirect();
                return bob.client().chats().direct(chat).messages();
            }, messages -> messageTexts(messages).contains("Can you see this?"));

            // Only days after a device started keeping chats count, so today's record stands for tomorrow's
            String today = InboxMethods.arrivalDay(System.currentTimeMillis());
            byte[] arrived = bob.client().sync().get(ChatsMethods.ARRIVALS, today);
            assertNotNull(arrived);
            bob.client().sync().put(ChatsMethods.ARRIVALS, Long.toString(Long.parseLong(today) + 1), arrived);
            deceived.sync().pull();
            assertVerification(VerificationException.Reason.CHATS_WITHHELD, history::checkDirectArrivals);

            bob.client().sync().pull();
            assertEquals(1, bob.client().chats().answerHandoffs());
            deceived.sync().pull();
            assertTrue(deceived.chats().completeHandoffs().stream().anyMatch(message -> message.author().equals(alice.address())));
            assertDoesNotThrow(history::checkDirectArrivals);
        }
    }
}
