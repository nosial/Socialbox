package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.UpdateStream;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.interfaces.EventListenerInterface;
import net.nosial.socialbox.client.methods.SyncMethods;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatChanges;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.objects.updates.UpdateBatch;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = FunctionSet.CHATS)
public class UpdatesTest extends SocialboxTestCase
{
    @Test
    public void testCombinedPoll()
    {
        TestUser alice = this.register("alice", this.home, TransportType.HTTP);
        TestUser bob = this.register("bob", this.home, TransportType.HTTP);
        ChatAddress chat = alice.client().chats().create(uniqueName("updates"), ChatSettings.group("Updates", null)).chat();
        bob.client().chats().join(chat);
        List<UpdateCursor> heads = List.of(UpdateCursor.of(UpdateStreams.INBOX, null), UpdateCursor.of(UpdateStreams.SYNC, null),
                UpdateCursor.of(chat.toString(), null));
        Map<String, Long> cursors = new HashMap<>();
        bob.client().updates().poll(heads, null, null).streams().forEach(page -> cursors.put(page.stream(), page.cursor()));

        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hello", "Combined"));
        bob.client().sync().put(SyncMethods.SETTINGS, "combined", new byte[]{1});
        alice.client().chats().send(chat, ChatContent.text("In the stream"), null);

        UpdateBatch batch = eventually(() -> bob.client().updates().poll(cursors.entrySet().stream().map(entry -> UpdateCursor.of(entry.getKey(),
                entry.getValue())).toList(), null, null), current -> current.streams().stream().allMatch(page -> !page.items().isEmpty()));
        for(UpdatePage page : batch.streams())
        {
            assertEquals(cursors.get(page.stream()), page.after());
            assertTrue(page.cursor() > page.after());
            switch(page.stream())
            {
                case UpdateStreams.INBOX -> assertFalse(Codec.convert(page.items().getFirst(), InboxItem.class).deleted());
                case UpdateStreams.SYNC -> assertEquals(32, Codec.convert(page.items().getFirst(), SyncRecord.class).recordId().length);
                default -> assertTrue(Codec.convert(page.items().getFirst(), ChatChanges.class).messages().stream()
                        .anyMatch(message -> "In the stream".equals(message.content().text())));
            }
        }
    }

    @Test
    public void testHttpWaitsForPushes() throws Exception
    {
        TestUser bob = this.register("bob", this.remote, TransportType.HTTP);
        SocialboxClient laptop = this.signIn(bob.identity());
        long cursor = bob.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.SYNC, null)), null, null).streams().getFirst().cursor();
        List<UpdateCursor> streams = List.of(UpdateCursor.of(UpdateStreams.ACCOUNT, 0L), UpdateCursor.of(UpdateStreams.SYNC, cursor));
        long accountCursor = bob.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.ACCOUNT, null)), null, null).streams()
                .getFirst().cursor();
        List<UpdateCursor> waiting = List.of(UpdateCursor.of(UpdateStreams.ACCOUNT, accountCursor), streams.get(1));

        java.util.concurrent.LinkedBlockingQueue<UpdatePage> pushed = new java.util.concurrent.LinkedBlockingQueue<>();
        bob.client().addUpdateListener(pushed::add);
        bob.client().updates().subscribe(waiting, null);

        long started = System.currentTimeMillis();
        CompletableFuture<Void> wait = CompletableFuture.runAsync(() -> bob.client().awaitPushes(20_000));
        Thread.sleep(1_500);
        assertFalse(wait.isDone(), "The request should wait for a push");
        laptop.sync().put(SyncMethods.SETTINGS, "settings", new byte[]{1});

        wait.get(25, TimeUnit.SECONDS);
        long elapsed = System.currentTimeMillis() - started;
        assertTrue(elapsed >= 1_500 && elapsed < 20_000, "Answered after " + elapsed + " ms");
        UpdatePage sync = null;
        while(sync == null)
        {
            UpdatePage page = pushed.poll(5, TimeUnit.SECONDS);
            assertNotNull(page, "The change should be pushed");
            sync = UpdateStreams.SYNC.equals(page.stream()) && !page.items().isEmpty() ? page : null;
        }

        byte[] expected = SyncCryptography.recordId(laptop.requireKeyRing().indexKey(), SyncMethods.SETTINGS, "settings");
        assertTrue(sync.items().stream().anyMatch(item -> Arrays.equals(expected, Codec.convert(item, SyncRecord.class).recordId())));

        UpdatePage empty = bob.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.SYNC, sync.cursor())), null, null).streams()
                .getFirst();
        assertTrue(empty.items().isEmpty());
        assertEquals(sync.cursor(), empty.cursor());
        assertTrue(bob.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.ACCOUNT, accountCursor + 1000)), null, null).streams()
                .getFirst().reset());
    }

    @Test
    public void testPushedByDefault() throws Exception
    {
        TestUser bob = this.register("bob", this.home, TransportType.WEBSOCKET);
        SocialboxClient laptop = this.signIn(bob.identity());
        CompletableFuture<UpdatePage> pushed = new CompletableFuture<>();
        bob.client().addUpdateListener(page ->
        {
            if(UpdateStreams.SYNC.equals(page.stream()) && !page.items().isEmpty())
            {
                pushed.complete(page);
            }
        });
        assertTrue(bob.client().ping());

        laptop.sync().put(SyncMethods.SETTINGS, "settings", "value".getBytes(StandardCharsets.UTF_8));
        UpdatePage page = pushed.get(10, TimeUnit.SECONDS);
        byte[] expected = SyncCryptography.recordId(laptop.requireKeyRing().indexKey(), SyncMethods.SETTINGS, "settings");
        assertTrue(page.items().stream().anyMatch(item -> Arrays.equals(expected, Codec.convert(item, SyncRecord.class).recordId())));

        UpdatePage polled = bob.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.SYNC, page.after())), null, null).streams()
                .getFirst();
        assertEquals(page.cursor(), polled.cursor());
        assertEquals(page.items().size(), polled.items().size());
    }

    @Test
    public void testUpdateStreamOnEveryTransport() throws Exception
    {
        for(TransportType transport : new TransportType[]{TransportType.HTTP, TransportType.TCP, TransportType.WEBSOCKET})
        {
            TestUser bob = this.register("bob", this.remote, transport);
            SocialboxClient laptop = this.signIn(bob.identity());
            List<UpdatePage> pages = new CopyOnWriteArrayList<>();
            try(UpdateStream stream = bob.client().openUpdateStream())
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
                        if(UpdateStreams.SYNC.equals(page.stream()))
                        {
                            pages.add(page);
                        }
                    }
                });
                Thread.sleep(500);
                laptop.sync().put(SyncMethods.SETTINGS, "first", new byte[]{1});
                laptop.sync().put(SyncMethods.SETTINGS, "second", new byte[]{2});
                eventually(() -> pages.stream().mapToInt(page -> page.items().size()).sum(), count -> count >= 4);
            }

            for(int i = 1; i < pages.size(); i++)
            {
                assertEquals(pages.get(i - 1).cursor(), pages.get(i).after(), "Pages must continue each other over " + transport.getName());
            }
        }
    }

    @Test
    public void testOptOutAndReplay() throws Exception
    {
        TestUser bob = this.register("bob", this.home, TransportType.TCP);
        SocialboxClient laptop = this.signIn(bob.identity());
        List<UpdatePage> pushed = new CopyOnWriteArrayList<>();
        bob.client().addUpdateListener(pushed::add);
        long cursor = bob.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.SYNC, null)), null, null).streams().getFirst().cursor();
        assertTrue(bob.client().updates().unsubscribe(null));

        laptop.sync().put(SyncMethods.SETTINGS, "settings", new byte[]{1});
        byte[] expected = SyncCryptography.recordId(laptop.requireKeyRing().indexKey(), SyncMethods.SETTINGS, "settings");
        Thread.sleep(1_500);
        assertFalse(carries(pushed, expected));

        bob.client().updates().subscribe(List.of(UpdateCursor.of(UpdateStreams.SYNC, cursor)), null);
        eventually(() -> carries(pushed, expected), found -> found);
    }

    private static boolean carries(List<UpdatePage> pushed, byte[] recordId)
    {
        return pushed.stream().anyMatch(page -> UpdateStreams.SYNC.equals(page.stream()) &&
                page.items().stream().anyMatch(item -> Arrays.equals(recordId, Codec.convert(item, SyncRecord.class).recordId())));
    }

    @Test
    public void testSelection() throws Exception
    {
        TestUser bob = this.register("bob", this.home, TransportType.HTTP);
        bob.client().updates().set(List.of(UpdateStreams.ACCOUNT), List.of(EventType.INBOX_SETTINGS.getName()));
        UpdateBatch selected = bob.client().updates().poll(null, null, null);
        assertEquals(List.of(UpdateStreams.ACCOUNT), selected.streams().stream().map(UpdatePage::stream).toList());
        long cursor = selected.streams().getFirst().cursor();

        bob.client().sync().put(SyncMethods.SETTINGS, "unrelated", new byte[]{1});
        bob.client().inbox().setSettings(bob.client().inbox().getSettings());
        UpdatePage page = eventually(() -> bob.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.ACCOUNT, cursor)), null, null)
                .streams().getFirst(), current -> !current.items().isEmpty());
        assertTrue(page.items().stream().allMatch(item -> Codec.convert(item, Event.class).type() == EventType.INBOX_SETTINGS));

        SocialboxClient stranger = this.anonymous(this.home, TransportType.HTTP);
        assertError(StandardError.METHOD_NOT_ALLOWED, () -> stranger.updates().poll(List.of(UpdateCursor.of(UpdateStreams.INBOX, 0L)), null, null));
        bob.client().updates().set(List.of(), List.of());
        assertTrue(bob.client().updates().poll(null, null, null).streams().size() >= 3);
    }

    /**
     * A selection names each stream once and only event types that exist. A refused selection leaves the previous
     * one in place, unsubscribing from a stream nobody has is answered cleanly, and only accounts keep a selection
     * (core section 13).
     */
    @Test
    public void testSelectionValidation()
    {
        TestUser bob = this.register("bob", this.remote);
        int defaults = bob.client().updates().poll(null, null, null).streams().size();
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> bob.client().updates().set(List.of(UpdateStreams.SYNC, UpdateStreams.SYNC), null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> bob.client().updates().set(null, List.of("notAnEvent")));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> bob.client().updates().set(null, List.of(EventType.INBOX_SETTINGS.getName(), "")));
        assertCleanAnswer("an unknown stream", () -> bob.client().updates().set(List.of("nonsense/" + uniqueName("stream")), null));
        bob.client().updates().set(List.of(), List.of());
        assertEquals(defaults, bob.client().updates().poll(null, null, null).streams().size());

        assertCleanAnswer("unsubscribing from nothing", () -> bob.client().updates().unsubscribe(List.of("nonsense/" + uniqueName("stream"))));
        assertCleanAnswer("unsubscribing twice", () -> bob.client().updates().unsubscribe(null));
        assertCleanAnswer("unsubscribing twice", () -> bob.client().updates().unsubscribe(null));
        assertNoAccountRefusal(() -> this.anonymous(this.remote, TransportType.TCP).updates().set(List.of(UpdateStreams.SYNC), null));
        assertTrue(bob.client().ping());
    }
}
