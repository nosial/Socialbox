package net.nosial.socialbox.server.integration.bots;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.methods.BotsMethods;
import net.nosial.socialbox.client.methods.SyncMethods;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.PeerFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.bots.BotCommand;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.bots.BotKey;
import net.nosial.socialbox.objects.bots.BotProfile;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BotTest extends SocialboxTestCase
{
    @Test
    public void testCreateAndSignIn()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        BotCreated created = alice.client().bots().create(botName("help"), "Helper");
        PeerAddress address = created.bot().address();
        assertTrue(address.isBot());

        BotKey key = BotsMethods.load(BotsMethods.export(created.key(), "secret"), "secret");
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(key).connect());
        assertEquals(address, bot.getSelf().address());
        bot.sync().put(SyncMethods.SETTINGS, "state", new byte[]{7});
        assertArrayEquals(new byte[]{7}, bot.sync().get(SyncMethods.SETTINGS, "state"));

        bot.bots().setCommands(address, List.of(new BotCommand("connect", "Links an account")));
        Peer resolved = bob.client().resolvePeer(address);
        assertTrue(resolved.flags().contains(PeerFlag.BOT));
        BotProfile profile = resolved.bot();
        assertNotNull(profile);
        assertEquals(BotProfile.CUSTODY_SERVER, profile.custody());
        assertEquals("connect", profile.commands().getFirst().command());
        assertFalse(resolved.toString().contains(alice.address().toString()), "Resolving a bot never names its owner");
        assertEquals(List.of(address), alice.client().bots().list().stream().map(info -> info.address()).toList());
    }

    @Test
    public void testFeaturesAndKeys()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        BotCreated created = alice.client().bots().create(botName("mail"), null);
        PeerAddress address = created.bot().address();
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());

        assertTrue(bot.inbox().send(MailDraft.mail(List.of(bob.address()), "Hello", "From a bot")).results().stream()
                .allMatch(result -> result.error() == 0));
        alice.client().bots().update(address, List.of(BotFeature.GROUPS));
        assertError(StandardError.BOT_REFUSED, () -> bot.inbox().send(MailDraft.mail(List.of(bob.address()), "Again", "Refused")));
        assertFalse(bot.getAllowedMethodNames().contains("inboxSend"));

        BotKey second = alice.client().bots().issueKey(address);
        SocialboxClient other = this.track(SocialboxClient.builder().bot(second).connect());
        assertEquals(address, other.getSelf().address());
        alice.client().bots().revokeKey(address, BotsMethods.identity(created.key()).signingKeyPair().publicKey());
        assertTrue(Arrays.asList(StandardError.SESSION_NOT_FOUND, StandardError.SESSION_EXPIRED, StandardError.SESSION_NOT_ACTIVE)
                .contains(assertErrorOf(bot::getSelf)));
        assertEquals(address, other.getSelf().address());
    }

    @Test
    public void testMailToBots()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        TestUser carol = this.register("carol", TestServers.TEAPOT);
        BotCreated created = alice.client().bots().create(botName("desk"), "Help desk");
        PeerAddress address = created.bot().address();

        assertNotNull(bob.client().contacts().resolve(address));
        assertNotNull(carol.client().contacts().resolve(address));
        assertTrue(bob.client().inbox().send(MailDraft.mail(List.of(address), "Hi", "From coffee")).results().stream()
                .allMatch(result -> result.error() == 0));
        assertTrue(carol.client().inbox().send(MailDraft.mail(List.of(address), "Hi", "From teapot")).results().stream()
                .allMatch(result -> result.error() == 0));

        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());
        var entries = eventually(() -> bot.inbox().sync().isEmpty() ? bot.inbox().listEntries() : bot.inbox().listEntries(), list -> list.size() >= 2);
        assertTrue(entries.stream().allMatch(entry -> entry.verification().isVerified()));
        assertTrue(entries.stream().map(entry -> bot.inbox().open(entry).mail().text()).toList().containsAll(List.of("From coffee", "From teapot")));

        PeerAddress mixed = PeerAddress.parse(address.username().substring(0, 1).toUpperCase() + address.username().substring(1) + "@" +
                address.domain().toUpperCase());
        assertEquals(address, mixed);
        assertTrue(mixed.isBot());
    }

    @Test
    public void testMixedCaseNames()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser carol = this.register("carol", TestServers.TEAPOT);
        String base = uniqueName("news");
        BotCreated created = alice.client().bots().create(base.toUpperCase() + "BoT", "News");
        PeerAddress address = created.bot().address();
        assertEquals(base + "bot", address.username());

        Peer resolved = carol.client().resolvePeer(PeerAddress.parse(base.toUpperCase() + "BOT@" + TestServers.COFFEE));
        assertTrue(resolved.flags().contains(PeerFlag.BOT));
        assertEquals(address, resolved.address());
        assertTrue(resolved.information().stream().anyMatch(field -> "News".equals(field.value())));
        assertError(StandardError.NAME_TAKEN, () -> alice.client().bots().create(base + "bot", null));
        assertTrue(carol.client().inbox().send(MailDraft.mail(List.of(address), "Hi", "Hello News")).results().stream()
                .allMatch(result -> result.error() == 0));
    }

    @Test
    public void testMailFromBots()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        BotCreated created = alice.client().bots().create(botName("news"), null);
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());
        bot.inbox().send(MailDraft.mail(List.of(bob.address()), "News", "Today"));
        var entry = eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).getFirst();
        assertTrue(entry.item().bot());
        assertTrue(entry.verification().isVerified());

        InboxSettings current = bob.client().inbox().getSettings();
        bob.client().inbox().setSettings(new InboxSettings(current.message(), current.share(), current.invitation(), current.notification(),
                current.retention(), false));
        assertTrue(bot.inbox().send(MailDraft.mail(List.of(bob.address()), "More", "Refused")).results().stream()
                .anyMatch(result -> result.recipient().equals(bob.address()) && result.error() == StandardError.RECIPIENT_REJECTED.getCode()));
    }

    @Test
    public void testBotsInSpaces()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser carol = this.register("carol", TestServers.COFFEE);
        TestUser dave = this.register("dave", TestServers.COFFEE);
        TestUser erin = this.register("erin", TestServers.COFFEE);
        BotCreated created = alice.client().bots().create(botName("chat"), null);
        PeerAddress address = created.bot().address();
        alice.client().bots().update(address, List.of(BotFeature.GROUPS));
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());
        ChatAddress chat = alice.client().chats().create(uniqueName("bots"), ChatSettings.group("Bots", null)).chat();

        carol.client().chats().join(chat);
        dave.client().chats().join(chat);
        erin.client().chats().join(chat);
        alice.client().chats().setRole(chat, carol.address(), SpaceRole.ADMIN, List.of(SpacePermission.MEMBERS));
        alice.client().chats().setRole(chat, dave.address(), SpaceRole.ADMIN, List.of(SpacePermission.BAN));
        assertRefused(() -> dave.client().chats().invite(chat, address));
        assertRefused(() -> erin.client().chats().invite(chat, address));
        assertError(StandardError.FORBIDDEN, () -> bot.chats().join(chat));

        carol.client().chats().invite(chat, address);
        bot.chats().join(chat);
        assertError(StandardError.FORBIDDEN, () -> alice.client().chats().setRole(chat, address, SpaceRole.ADMIN, List.of(SpacePermission.PIN)));
        alice.client().bots().update(address, List.of(BotFeature.GROUPS, BotFeature.ADMIN));
        eventually(() ->
        {
            try
            {
                alice.client().chats().setRole(chat, address, SpaceRole.ADMIN, List.of(SpacePermission.PIN));
                return true;
            }
            catch(RuntimeException e)
            {
                return false;
            }
        }, done -> done);
        assertRefused(() -> alice.client().chats().transfer(chat, address));
    }

    @Test
    public void testBotsCreateNoSpaces()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        BotCreated created = alice.client().bots().create(botName("maker"), null);
        PeerAddress address = created.bot().address();
        alice.client().bots().update(address, List.of(BotFeature.GROUPS, BotFeature.BOARDS, BotFeature.DIRECT_CHATS));
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());

        ChatAddress chat = new ChatAddress(uniqueName("botchat"), TestServers.COFFEE);
        ChatEntry chatEntry = ChatEntry.create(chat, null, ChatEntryType.CREATE, address, null, null, null, ChatSettings.group("Bots", null), null,
                bot.getIdentityKeyPair());
        assertError(StandardError.FORBIDDEN, () -> bot.call(StandardMethod.CHATS_CREATE, Map.of("entry", chatEntry), Object.class));
        BoardAddress board = new BoardAddress(uniqueName("botboard"), TestServers.COFFEE);
        BoardEntry boardEntry = BoardEntry.create(board, null, BoardEntryType.CREATE, address, null, null, null,
                BoardSettings.community("Bots", null), null, bot.getIdentityKeyPair());
        assertError(StandardError.FORBIDDEN, () -> bot.call(StandardMethod.BOARDS_CREATE, Map.of("entry", boardEntry), Object.class));
        assertError(StandardError.NOT_FOUND, () -> alice.client().boards().resolve(new BoardAddress(address.username(), address.domain())));

        assertNotNull(bot.chats().startDirect(alice.address()));
    }

    private static void assertRefused(Executable executable)
    {
        StandardError error = assertErrorOf(executable);
        assertTrue(error == StandardError.FORBIDDEN || error == StandardError.SPACE_LOG_INVALID, String.valueOf(error));
    }

    private static StandardError assertErrorOf(Executable executable)
    {
        try
        {
            executable.execute();
        }
        catch(SocialboxException e)
        {
            return e.getError();
        }
        catch(Throwable e)
        {
            throw new AssertionError("Unexpected failure", e);
        }

        throw new AssertionError("Expected an error");
    }

    private static String botName(String prefix)
    {
        return uniqueName(prefix) + "bot";
    }
}
