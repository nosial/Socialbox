package net.nosial.socialbox.server.integration.chats;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.spaces.SpaceJoin;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatChanges;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatLive;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.shareables.Shareable;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PublicChatTest extends ChatTestSupport
{
    @TempDir
    private Path directory;

    @Test
    public void testConversation()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        ChatAddress chat = alice.client().chats().create(uniqueName("lounge"), ChatSettings.group("Lounge", null)).chat();
        assertError(StandardError.FORBIDDEN, () -> bob.client().chats().send(chat, ChatContent.text("Not joined"), null));

        bob.client().chats().join(chat);
        ChatMessage hello = bob.client().chats().send(chat, ChatContent.text("Hello from teapot"), null);
        ChatMessage reply = alice.client().chats().send(chat, ChatContent.text("Welcome!"), hello.messageUuid());
        bob.client().chats().edit(chat, hello.messageUuid(), ChatContent.text("Hello from teapot.com"));
        alice.client().chats().react(chat, hello.messageUuid(), "👋");
        bob.client().chats().react(chat, hello.messageUuid(), "👋");
        ChatMessage oops = bob.client().chats().send(chat, ChatContent.text("Oops"), null);
        bob.client().chats().deleteMessage(chat, oops.messageUuid());

        List<ChatMessageView> history = alice.client().chats().listHistory(chat, null, 50);
        assertEquals(3, history.size());
        ChatMessageView first = history.getLast();
        assertEquals("Hello from teapot.com", first.content().text());
        assertEquals(Map.of("👋", 2L), first.reactions());
        assertTrue(alice.client().chats().verify(first));
        assertTrue(history.getFirst().deleted());
        assertEquals(hello.messageUuid(), history.get(1).message().replyToUuid());
        assertTrue(alice.client().chats().verify(history.get(1)));
        assertEquals(reply.messageUuid(), history.get(1).message().messageUuid());
        assertEquals(2, alice.client().chats().listMembers(chat, 1).items().size());
    }

    @Test
    public void testParallelMembersFromEveryServer()
    {
        int members = 2 * TestServers.ALL.size();
        int messages = 4;
        TestUser alice = this.register("alice", TestServers.COFFEE);
        ChatAddress chat = alice.client().chats().create(uniqueName("busy"), ChatSettings.group("Busy", null)).chat();
        ChatMessage seed = alice.client().chats().send(chat, ChatContent.text("Say hello"), null);
        List<TestUser> users = parallel(members, index -> this.register("member", TestServers.ALL.get(index % TestServers.ALL.size())));

        parallel(members, index ->
        {
            users.get(index).client().chats().join(chat);
            return null;
        });
        parallel(members, index ->
        {
            TestUser user = users.get(index);
            user.client().chats().react(chat, seed.messageUuid(), "👍");
            for(int i = 0; i < messages; i++)
            {
                user.client().chats().send(chat, ChatContent.text(index + ":" + i), null);
            }

            return null;
        });

        List<ChatMessageView> history = alice.client().chats().listHistory(chat, null, 50);
        assertEquals(members * messages + 1, history.size());
        assertEquals(members * messages + 1, history.stream().map(view -> view.message().messageUuid()).distinct().count());
        assertTrue(history.stream().allMatch(view -> alice.client().chats().verify(view)));
        assertEquals(Map.of("👍", (long) members), history.getLast().reactions());
        assertEquals(members + 1, alice.client().chats().listMembers(chat, 1).items().size());

        List<?> order = history.stream().map(view -> view.message().messageUuid()).toList();
        parallel(members, index ->
        {
            assertEquals(order, users.get(index).client().chats().listHistory(chat, null, 50).stream().map(view -> view.message().messageUuid()).toList());
            return null;
        });
    }

    @Test
    public void testMentions()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        TestUser carol = this.register("carol", TestServers.COFFEE);
        ChatAddress chat = alice.client().chats().create(uniqueName("talk"), ChatSettings.group("Talk", null)).chat();
        bob.client().chats().join(chat);
        bob.client().chats().send(chat, new ChatContent("Hey alice and carol", List.of(alice.address(), carol.address()),
                null, null, null, null, 0, null), null);

        NotificationEntry entry = eventually(() ->
        {
            alice.client().notifications().sync();
            return alice.client().notifications().listEntries();
        }, entries -> entries.stream().anyMatch(candidate -> candidate.content() != null && "chats.mention".equals(candidate.content().category())))
                .stream().filter(candidate -> "chats.mention".equals(candidate.content().category())).findFirst().orElseThrow();
        assertEquals(List.of(bob.address().toString()), entry.participants().stream().map(Alias::address).toList());
        carol.client().notifications().sync();
        assertTrue(carol.client().notifications().listEntries().stream().noneMatch(candidate -> candidate.content() != null &&
                "chats.mention".equals(candidate.content().category())));
    }

    @Test
    public void testRules()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        ChatSettings slow = new ChatSettings("Slow", null, SpacePosting.MEMBERS, SpaceJoin.OPEN, true, true, 60, true, true, true);
        ChatAddress chat = alice.client().chats().create(uniqueName("slow"), slow).chat();
        bob.client().chats().join(chat);
        bob.client().chats().send(chat, ChatContent.text("First"), null);
        assertError(StandardError.CHAT_SLOW_MODE, () -> bob.client().chats().send(chat, ChatContent.text("Second"), null));
        alice.client().chats().send(chat, ChatContent.text("Owners never wait"), null);
        ChatMessage owners = alice.client().chats().send(chat, ChatContent.text("Really"), null);

        alice.client().chats().setRole(chat, bob.address(), SpaceRole.ADMIN, List.of(SpacePermission.MODERATE));
        assertError(StandardError.SPACE_LOG_INVALID, () -> bob.client().chats().append(chat, ChatEntryType.REMOVE_MESSAGE, null, null, null, null,
                owners.messageUuid()));
        assertError(StandardError.SPACE_LOG_INVALID, () -> bob.client().chats().setRole(chat, bob.address(), SpaceRole.ADMIN,
                List.of(SpacePermission.SETTINGS)));
    }

    @Test
    public void testLive()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser carol = this.register("carol", TestServers.COFFEE);
        ChatAddress chat = alice.client().chats().create(uniqueName("live"), ChatSettings.group("Live", null)).chat();
        List<ChatLive> pushed = new CopyOnWriteArrayList<>();
        carol.client().chats().join(chat);
        carol.client().chats().subscribeLive(List.of(chat), false, pushed::add);
        alice.client().chats().send(chat, ChatContent.text("Live!"), null);
        eventually(() -> pushed, list -> list.stream().anyMatch(live -> live.messages().stream().anyMatch(message -> message.content() != null &&
                "Live!".equals(message.content().text()))));

        SocialboxClient outsider = this.anonymous(TestServers.COFFEE, TransportType.HTTP);
        assertTrue(outsider.updates().poll(List.of(UpdateCursor.of(chat.toString(), 0L)), null, null).streams().stream()
                .allMatch(page -> page.items().isEmpty()));
        TestUser dave = this.register("dave", TestServers.COFFEE, TransportType.HTTP);
        dave.client().chats().join(chat);
        UpdatePage result = dave.client().updates().poll(List.of(UpdateCursor.of(chat.toString(), 0L)), null, null).streams().getFirst();
        assertFalse(result.items().isEmpty());
        assertTrue(Codec.convert(result.items().getFirst(), ChatChanges.class).messages().stream().anyMatch(message -> "Live!".equals(
                message.content().text())));
    }

    @Test
    public void testFiles() throws IOException
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        ChatAddress chat = alice.client().chats().create(uniqueName("files"), ChatSettings.group("Files", null)).chat();
        bob.client().chats().join(chat);
        Path photo = this.directory.resolve("photo.png");
        Files.write(photo, Cryptography.randomBytes(3000));
        FileReference file = bob.client().chats().uploadFile(chat, photo, "photo.png", "image/png");
        bob.client().chats().send(chat, new ChatContent("A photo", null, Shareable.files(List.of(file)), null, null, null, 0, null), null);
        ChatMessageView view = alice.client().chats().listHistory(chat, null, 10).getFirst();
        assertArrayEquals(Files.readAllBytes(photo), alice.client().chats().downloadFile(chat, view.content().files().getFirst()));
        assertEquals(view.message().messageUuid(), alice.client().chats().listFiles(chat, null, 10).getFirst().message().messageUuid());
        assertEquals(TestServers.COFFEE, alice.client().chats().saveFile(chat, view.content().files().getFirst(), null).reference().host());
    }
}
