package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = {FunctionSet.MANAGEMENT, FunctionSet.BOARDS, FunctionSet.CHATS, FunctionSet.BOTS, FunctionSet.P2P}, privateSpaces = true)
public class ManagementActionsTest extends SocialboxTestCase
{
    @Test
    public void testWithheldPrivateSpaceAnswersNothing()
    {
        SocialboxClient operator = this.track(TestServers.operator(this.home));
        SocialboxClient member = this.anonymous(this.home, TransportType.TCP);
        SpaceFixture space = SpaceFixture.of(this.home);
        space.create(member);
        space.put(member, List.of(space.record()));
        assertEquals(1, space.get(member, 0, 10).items().size());

        assertTrue(operator.management().withholdSpace(space.space));
        assertError(StandardError.SPACE_WITHHELD, () -> space.get(member, 0, 10));
        assertError(StandardError.SPACE_WITHHELD, () -> space.put(member, List.of(space.record())));
        assertError(StandardError.SPACE_WITHHELD, () -> call(space, member));
        assertError(StandardError.SPACE_WITHHELD, () -> operator.management().withholdSpace(space.space));
    }

    @Test
    public void testDeletedPrivateSpaceTakesNoCalls()
    {
        SocialboxClient member = this.anonymous(this.home, TransportType.TCP);
        SpaceFixture space = SpaceFixture.of(this.home);
        space.create(member);
        assertNull(call(space, member));
        space.delete(member, space.ownerProof(member, StandardMethod.SPACES_DELETE, SpaceCryptography.digestDelete(space.space.toString())));
        assertError(StandardError.FORBIDDEN, () -> call(space, member));
    }

    @Test
    public void testWithheldChatStaysWithheld()
    {
        SocialboxClient operator = this.track(TestServers.operator(this.home));
        TestUser alice = this.register("alice", this.home);
        ChatAddress chat = alice.client().chats().create(uniqueName("gone"), ChatSettings.group("Gone", null)).chat();
        alice.client().chats().send(chat, ChatContent.text("Illegal"), null);
        assertTrue(operator.management().withholdSpace(chat));
        for(int i = 0; i < 2; i++)
        {
            assertError(StandardError.SPACE_WITHHELD, () -> alice.client().chats().send(chat, ChatContent.text("Again"), null));
            assertError(StandardError.SPACE_WITHHELD, () -> alice.client().chats().listHistory(chat, null, 10));
        }
    }

    @Test
    public void testDeletedBoardHasNoOwnerToCount()
    {
        SocialboxClient operator = this.track(TestServers.operator(this.home));
        TestUser alice = this.register("alice", this.home);
        BoardAddress board = alice.client().boards().create(uniqueName("brief"), BoardSettings.community("Brief", null)).board();
        assertEquals(alice.address(), operator.management().listSpaces(FunctionSet.BOARDS, false, board.name(), 1).items().getFirst().owner());
        alice.client().boards().deleteBoard(board);
        assertNull(operator.management().listSpaces(FunctionSet.BOARDS, false, board.name(), 1).items().getFirst().owner());
        assertError(StandardError.NAME_TAKEN, () -> alice.client().boards().create(board, BoardSettings.community("Again", null)));
    }

    @Test
    public void testTransferredBotLeavesItsOwner()
    {
        SocialboxClient operator = this.track(TestServers.operator(this.home));
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        BotCreated created = alice.client().bots().create(uniqueName("moved") + "bot", null);
        PeerAddress bot = created.bot().address();
        operator.management().transferBot(bot, bob.address());

        assertThrows(RuntimeException.class, () -> this.track(SocialboxClient.builder().bot(created.key()).connect()).getSelf());
        assertError(StandardError.NOT_FOUND, () -> alice.client().bots().issueKey(bot));
        assertError(StandardError.NOT_FOUND, () -> alice.client().bots().delete(bot));
        assertEquals(bot, this.track(SocialboxClient.builder().bot(bob.client().bots().issueKey(bot)).connect()).getSelf().address());
    }

    @Test
    public void testParallelTransfersShareOneLimit()
    {
        SocialboxClient operator = this.track(TestServers.operator(this.home));
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        // One less than bots.max_per_account, so only one of the two transfers fits
        for(int i = 0; i < 9; i++)
        {
            bob.client().bots().create(uniqueName("own") + "bot", null);
        }

        List<PeerAddress> moved = List.of(alice.client().bots().create(uniqueName("first") + "bot", null).bot().address(),
                alice.client().bots().create(uniqueName("second") + "bot", null).bot().address());
        List<Boolean> transferred = parallel(2, index ->
        {
            try
            {
                operator.management().transferBot(moved.get(index), bob.address());
                return true;
            }
            catch(SocialboxException e)
            {
                assertEquals(StandardError.BOT_LIMIT_REACHED, e.getError());
                return false;
            }
        });
        assertEquals(1, transferred.stream().filter(done -> done).count());
        assertEquals(10, bob.client().bots().list().size());
        assertEquals(1, alice.client().bots().list().size());
    }

    @Test
    public void testABotIsTransferredToTheHost()
    {
        SocialboxClient operator = this.track(TestServers.operator(this.home));
        TestUser alice = this.register("alice", this.home);
        BotCreated created = alice.client().bots().create(uniqueName("given") + "bot", null);
        PeerAddress bot = created.bot().address();
        operator.management().transferBot(bot, PeerAddress.host(this.home));
        try
        {
            assertEquals(PeerAddress.host(this.home), operator.management().getAccount(bot).owner());
            assertThrows(RuntimeException.class, () -> this.track(SocialboxClient.builder().bot(created.key()).connect()).getSelf());
            assertError(StandardError.NOT_FOUND, () -> alice.client().bots().issueKey(bot));
            assertEquals(bot, this.track(SocialboxClient.builder().bot(operator.bots().issueKey(bot)).connect()).getSelf().address());
        }
        finally
        {
            operator.bots().delete(bot);
        }
    }

    private static Object call(SpaceFixture space, SocialboxClient client)
    {
        String scope = space.space.toString();
        return client.call(StandardMethod.P2P_GET_CALL, AbstractMethods.parameters("scope", scope, "proof", space.proof(client,
                StandardMethod.P2P_GET_CALL, SpaceCryptography.digestContainer(scope), false)), Object.class);
    }
}
