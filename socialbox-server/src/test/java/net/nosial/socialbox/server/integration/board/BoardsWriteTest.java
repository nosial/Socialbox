package net.nosial.socialbox.server.integration.board;

import net.nosial.socialbox.objects.spaces.SpaceState;
import net.nosial.socialbox.objects.spaces.SpaceLogHead;
import java.util.HashSet;
import java.util.Set;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardItem;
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

import java.util.ArrayList;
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

    @Test
    public void testOlderEditDoesNotReplaceNewer()
    {
        TestUser alice = this.register("alice", this.home);
        BoardAddress board = this.board(alice);
        BoardItemView post = alice.client().boards().post(board, "First words", null, List.of());
        SigningKeyPair session = alice.client().getIdentityKeyPair();
        UUID root = post.item().itemUuid();

        SpaceState<?, ?, ?> state = alice.client().boards().getState(board);
        SpaceLogHead head = new SpaceLogHead(state.getSeq(), state.getHash());
        BoardContent olderContent = BoardContent.of("Older words", null, null).withLogHead(head);
        BoardContent newerContent = BoardContent.of("Newer words", null, null).withLogHead(head);
        BoardItem older = BoardItem.create(board, BoardItemType.EDIT, root, root, alice.address(), olderContent, session);
        BoardItem unsigned = new BoardItem(board, Uuids.generate(), BoardItemType.EDIT, root, root, alice.address(), Cryptography.hash(BoardItem.encode(newerContent)),
                older.time() + 1, session.publicKey(), new byte[0]);
        BoardItem newer = new BoardItem(board, unsigned.itemUuid(), BoardItemType.EDIT, root, root, alice.address(), unsigned.contentSha256(), unsigned.time(),
                session.publicKey(), session.sign(unsigned.tbs()));

        assertEquals("Newer words", submit(alice.client(), board, newer, newerContent).content().title());
        assertEquals("Newer words", submit(alice.client(), board, older, olderContent).content().title());
        BoardItemView stored = alice.client().boards().getItems(board, List.of(root)).getFirst();
        assertEquals("Newer words", stored.content().title());
        assertTrue(alice.client().boards().verify(stored));
    }

    @Test
    public void testItemIdListsAreBounded()
    {
        TestUser alice = this.register("alice", this.home);
        BoardAddress board = this.board(alice);
        UUID item = alice.client().boards().post(board, "Asked for", null, List.of()).item().itemUuid();
        long max = ProtocolConstant.MAX_PAGE.getValue();
        List<UUID> tooMany = new ArrayList<>();
        for(long i = 0; i <= max; i++)
        {
            tooMany.add(UUID.randomUUID());
        }

        assertError(StandardError.LIMIT_EXCEEDED, () -> alice.client().boards().getItems(board, tooMany));
        assertError(StandardError.LIMIT_EXCEEDED, () -> alice.client().boards().getMyVotes(board, tooMany));
        assertEquals(1, alice.client().boards().getItems(board, List.of(item)).size());
    }

    private static BoardItemView submit(SocialboxClient author, BoardAddress board, BoardItem item, BoardContent content)
    {
        return author.forDomain(board.domain()).call(StandardMethod.BOARDS_SEND, AbstractMethods.parameters("board", board, "item", item, "content",
                Capnp.encode(content)), BoardItemView.class);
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

    @Test
    public void testCommentsOfOneMomentAreAllListed()
    {
        TestUser alice = this.register("alice", this.home);
        BoardAddress board = this.board(alice);
        UUID root = alice.client().boards().post(board, "Busy", null, List.of()).item().itemUuid();
        SigningKeyPair session = alice.client().getIdentityKeyPair();
        SpaceState<?, ?, ?> state = alice.client().boards().getState(board);
        SpaceLogHead head = new SpaceLogHead(state.getSeq(), state.getHash());
        long time = System.currentTimeMillis();
        for(int i = 0; i < 5; i++)
        {
            BoardContent content = BoardContent.of(null, "Comment " + i, null).withLogHead(head);
            BoardItem unsigned = new BoardItem(board, Uuids.generate(), BoardItemType.COMMENT, root, root, alice.address(), Cryptography.hash(BoardItem.encode(content)),
                    time, session.publicKey(), new byte[0]);
            submit(alice.client(), board, new BoardItem(board, unsigned.itemUuid(), BoardItemType.COMMENT, root, root, alice.address(), unsigned.contentSha256(), time,
                    session.publicKey(), session.sign(unsigned.tbs())), content);
        }

        Set<UUID> seen = new HashSet<>();
        long after = 0;
        UUID last = null;
        for(int page = 0; page < 5; page++)
        {
            List<BoardItemView> comments = List.of(alice.client().call(StandardMethod.BOARDS_LIST_COMMENTS, AbstractMethods.parameters("board", board, "post_uuid", root,
                    "after", after, "after_uuid", last, "limit", 2), BoardItemView[].class));
            if(comments.isEmpty())
            {
                break;
            }

            comments.forEach(view -> assertTrue(seen.add(view.item().itemUuid()), "a comment is listed twice"));
            after = comments.getLast().item().time();
            last = comments.getLast().item().itemUuid();
        }

        assertEquals(5, seen.size());
        assertEquals(5, alice.client().boards().listComments(board, root).size());
    }
}
