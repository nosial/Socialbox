package net.nosial.socialbox.server.integration.bots;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotCommand;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.bots.BotRequirements;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = FunctionSet.BOTS)
public class BotsManagementTest extends SocialboxTestCase
{
    @Test
    public void testLifecycle()
    {
        TestUser alice = this.register("alice", this.home);
        assertError(StandardError.INVALID_ADDRESS, () -> alice.client().bots().create(uniqueName("helper"), "Not a bot name"));
        BotCreated created = alice.client().bots().create(botName("life"), "Lifecycle");
        PeerAddress bot = created.bot().address();
        assertEquals(List.of(bot), alice.client().bots().list().stream().map(info -> info.address()).toList());
        assertEquals(bot, alice.client().bots().get(bot).address());

        SocialboxClient running = this.track(SocialboxClient.builder().bot(created.key()).connect());
        assertEquals(bot, running.getSelf().address());
        assertTrue(alice.client().bots().delete(bot));
        assertThrows(RuntimeException.class, running::getSelf);
        assertError(StandardError.NOT_FOUND, () -> alice.client().bots().get(bot));
        assertCleanAnswer("deleting twice", () -> alice.client().bots().delete(bot));
        assertTrue(alice.client().bots().list().isEmpty());
    }

    @Test
    public void testOnlyTheOwnerManages()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser mallory = this.register("mallory", this.home);
        BotCreated created = alice.client().bots().create(botName("owned"), "Owned");
        PeerAddress bot = created.bot().address();

        assertError(StandardError.NOT_FOUND, () -> mallory.client().bots().get(bot));
        assertError(StandardError.NOT_FOUND, () -> mallory.client().bots().update(bot, List.of()));
        assertError(StandardError.NOT_FOUND, () -> mallory.client().bots().setCommands(bot, List.of(new BotCommand("evil", null))));
        assertError(StandardError.NOT_FOUND, () -> mallory.client().bots().issueKey(bot));
        assertCleanAnswer("a stranger deleting the bot", () -> mallory.client().bots().delete(bot));
        assertTrue(mallory.client().bots().list().isEmpty());

        SocialboxClient visitor = this.register("visitor", this.remote).client().forDomain(this.home);
        for(SocialboxClient caller : List.of(visitor, this.anonymous(this.home, TransportType.TCP)))
        {
            assertNoAccountRefusal(() -> caller.bots().list());
            assertNoAccountRefusal(() -> caller.bots().delete(bot));
            assertNoAccountRefusal(() -> caller.bots().create(botName("visitor"), null));
        }

        SocialboxClient botClient = this.track(SocialboxClient.builder().bot(created.key()).connect());
        assertError(StandardError.BOT_REFUSED, () -> botClient.bots().create(botName("child"), null));
        assertEquals(bot, alice.client().bots().get(bot).address());
        assertTrue(alice.client().bots().get(bot).commands().isEmpty());
    }

    @Test
    public void testCommands()
    {
        TestUser alice = this.register("alice", this.home);
        PeerAddress bot = alice.client().bots().create(botName("cmd"), null).bot().address();
        List<BotCommand> kept = List.of(new BotCommand("start", "Starts"), new BotCommand("help", null));
        alice.client().bots().setCommands(bot, kept);

        for(List<BotCommand> bad : List.of(List.of(new BotCommand("Start", null)), List.of(new BotCommand("with space", null)),
                List.of(new BotCommand("", null)), List.of(new BotCommand("a".repeat(33), null)), List.of(new BotCommand("long", "x".repeat(257))),
                List.of(new BotCommand("twice", null), new BotCommand("twice", null)),
                IntStream.range(0, 101).mapToObj(i -> new BotCommand("c" + i, null)).toList()))
        {
            assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().bots().setCommands(bot, bad));
        }

        assertEquals(List.of("start", "help"), alice.client().bots().get(bot).commands().stream().map(BotCommand::command).toList());
        alice.client().bots().setCommands(bot, List.of());
        assertTrue(alice.client().bots().get(bot).commands().isEmpty());
    }

    @Test
    public void testRequirements()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser mallory = this.register("mallory", this.home);
        BotCreated created = alice.client().bots().create(botName("needs"), null);
        PeerAddress bot = created.bot().address();
        assertEquals(BotRequirements.NONE, created.bot().requirements());

        BotRequirements needs = new BotRequirements(List.of(SpacePermission.PIN), List.of("chats"));
        assertEquals(needs, alice.client().bots().setRequirements(bot, needs).requirements());
        assertEquals(needs, mallory.client().resolvePeer(bot).bot().requirements());
        assertEquals(needs, alice.client().bots().get(bot).requirements());
        assertError(StandardError.NOT_FOUND, () -> mallory.client().bots().setRequirements(bot, BotRequirements.NONE));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().bots().setRequirements(bot,
                new BotRequirements(List.of(SpacePermission.PIN, SpacePermission.PIN), List.of())));

        SocialboxClient botClient = this.track(SocialboxClient.builder().bot(created.key()).connect());
        assertEquals(BotRequirements.NONE, botClient.bots().setRequirements(bot, BotRequirements.NONE).requirements());
    }

    @Test
    public void testFeatures()
    {
        TestUser alice = this.register("alice", this.home);
        BotCreated created = alice.client().bots().create(botName("feat"), null);
        PeerAddress bot = created.bot().address();
        assertEquals(List.of(BotFeature.GROUPS), alice.client().bots().update(bot, List.of(BotFeature.GROUPS)).enabled());
        assertEquals(List.of(), alice.client().bots().update(bot, List.of()).enabled());
        SocialboxClient botClient = this.track(SocialboxClient.builder().bot(created.key()).connect());
        assertFalse(botClient.getAllowedMethodNames().contains("inboxSend"));
    }

    private static String botName(String prefix)
    {
        return uniqueName(prefix) + "bot";
    }
}
