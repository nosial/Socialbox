package net.nosial.socialbox.server.integration.board;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.boards.BoardVote;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = FunctionSet.BOARDS)
public class BoardsWriteTest extends SocialboxTestCase
{
    @Test
    public void testVotesCountOnce()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        BoardAddress board = this.board(alice);
        BoardItemView post = alice.client().boards().post(board, "Vote on me", null, List.of());
        UUID item = post.item().itemUuid();

        bob.client().boards().vote(board, item, 1);
        BoardItemView twice = bob.client().boards().vote(board, item, 1);
        assertEquals(1, twice.upvotes());
        BoardItemView changed = bob.client().boards().vote(board, item, -1);
        assertEquals(0, changed.upvotes());
        assertEquals(1, changed.downvotes());
        assertEquals(-1, bob.client().boards().getMyVotes(board, List.of(item)).getFirst().value());
        assertTrue(alice.client().boards().getMyVotes(board, List.of(item)).isEmpty());

        BoardItemView withdrawn = bob.client().boards().vote(board, item, 0);
        assertEquals(0, withdrawn.upvotes());
        assertEquals(0, withdrawn.downvotes());
    }

    @Test
    public void testOnlyCurrentWellFormedVotes()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.remote);
        BoardAddress board = this.board(alice);
        BoardAddress other = this.board(alice);
        UUID item = alice.client().boards().post(board, "Order", null, List.of()).item().itemUuid();
        SigningKeyPair session = bob.client().getIdentityKeyPair();

        BoardVote older = BoardVote.create(board, item, bob.address(), -1, session);
        BoardVote newer = new BoardVote(board, item, bob.address(), 1, older.time() + 1, session.publicKey(), new byte[0]);
        newer = new BoardVote(board, item, bob.address(), 1, newer.time(), session.publicKey(), session.sign(newer.tbs()));
        send(bob.client(), board, newer);
        BoardItemView after = send(bob.client(), board, older);
        assertEquals(1, after.upvotes());
        assertEquals(0, after.downvotes());

        assertError(StandardError.INVALID_SIGNATURE, () -> send(bob.client(), board, BoardVote.create(board, item, bob.address(), 2, session)));
        assertError(StandardError.INVALID_SIGNATURE, () -> send(bob.client(), board, BoardVote.create(board, item, bob.address(), Integer.MIN_VALUE,
                session)));
        assertError(StandardError.INVALID_SIGNATURE, () -> send(bob.client(), board, BoardVote.create(board, item, carol.address(), 1, session)));
        assertError(StandardError.INVALID_SIGNATURE, () -> send(bob.client(), board, BoardVote.create(other, item, bob.address(), 1, session)));

        long hourAgo = System.currentTimeMillis() - 3_600_000L;
        BoardVote stale = new BoardVote(board, item, bob.address(), -1, hourAgo, session.publicKey(), new byte[0]);
        BoardVote signedStale = new BoardVote(board, item, bob.address(), -1, hourAgo, session.publicKey(), session.sign(stale.tbs()));
        assertError(StandardError.EXPIRED, () -> send(bob.client(), board, signedStale));
        assertEquals(1, bob.client().boards().getMyVotes(board, List.of(item)).getFirst().value());
    }

    @Test
    public void testVotesNeedAnItem()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        BoardAddress board = this.board(alice);
        BoardItemView post = alice.client().boards().post(board, "Short lived", null, List.of());
        alice.client().boards().deleteItem(board, post);
        assertError(StandardError.NOT_FOUND, () -> bob.client().boards().vote(board, post.item().itemUuid(), 1));
        assertError(StandardError.NOT_FOUND, () -> bob.client().boards().vote(board, UUID.randomUUID(), 1));

        BoardSettings quiet = BoardSettings.community("Quiet", null);
        quiet = new BoardSettings(quiet.title(), quiet.description(), quiet.posting(), quiet.comments(), false, quiet.media(), quiet.remote(),
                quiet.listed(), quiet.cleanup(), quiet.picture(), quiet.newcomerWait());
        BoardAddress silent = alice.client().boards().create(uniqueName("silent"), quiet).board();
        UUID item = alice.client().boards().post(silent, "No votes here", null, List.of()).item().itemUuid();
        assertError(StandardError.FEATURE_DISABLED, () -> bob.client().boards().vote(silent, item, 1));
    }

    @Test
    public void testParallelVoters()
    {
        TestUser alice = this.register("alice", this.home);
        BoardAddress board = this.board(alice);
        UUID item = alice.client().boards().post(board, "Popular", null, List.of()).item().itemUuid();
        List<TestUser> voters = this.registerAcross("voter", 8);
        parallel(voters.size(), index -> voters.get(index).client().boards().vote(board, item, 1));

        TestUser bob = this.register("bob", this.remote);
        List<SocialboxClient> sessions = parallel(4, index -> index == 0 ? bob.client() : this.signIn(bob.identity()));
        parallel(4, index -> sessions.get(index).boards().vote(board, item, 1));
        BoardItemView counted = alice.client().boards().getItems(board, List.of(item)).getFirst();
        assertEquals(9, counted.upvotes());
        assertEquals(0, counted.downvotes());
    }

    private BoardAddress board(TestUser owner)
    {
        return owner.client().boards().create(uniqueName("votes"), BoardSettings.community("Votes", null)).board();
    }

    private static BoardItemView send(SocialboxClient voter, BoardAddress board, BoardVote vote)
    {
        return voter.forDomain(board.domain()).call(StandardMethod.BOARDS_VOTE, AbstractMethods.parameters("board", board, "vote", vote),
                BoardItemView.class);
    }
}
