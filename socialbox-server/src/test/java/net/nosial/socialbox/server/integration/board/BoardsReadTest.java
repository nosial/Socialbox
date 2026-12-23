package net.nosial.socialbox.server.integration.board;

import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.boards.BoardSort;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardChanges;
import net.nosial.socialbox.objects.boards.BoardCursor;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardInfo;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = FunctionSet.BOARDS)
public class BoardsReadTest extends SocialboxTestCase
{
    @Test
    public void testEveryCallerReadsTheSame()
    {
        TestUser alice = this.register("alice", this.home);
        BoardAddress board = alice.client().boards().create(uniqueName("open"), BoardSettings.community("Open", null)).board();
        BoardItemView first = alice.client().boards().post(board, "First", "The first post", List.of());
        alice.client().boards().post(board, "Second", "The second post", List.of());
        alice.client().boards().comment(board, first, "A comment");

        Set<UUID> posts = uuids(alice.client().boards().listPosts(board, BoardSort.NEW, 1).items());
        assertEquals(2, posts.size());
        List<SocialboxClient> callers = List.of(this.register("reader", this.remote).client(), this.anonymous(this.home, TransportType.TCP),
                this.anonymous(this.home, TransportType.HTTP));
        List<String> names = List.of("the reader of " + this.remote, "an anonymous TCP session", "an anonymous HTTP session");
        for(SocialboxClient caller : callers)
        {
            Page<BoardItemView> raw = caller.forDomain(this.home).call(StandardMethod.BOARDS_LIST_POSTS, AbstractMethods.parameters("board", board, "sort",
                    BoardSort.NEW, "page", 1), new TypeReference<>() {});
            String who = names.get(callers.indexOf(caller));
            assertEquals(posts, uuids(raw.items()), who + ": the server hid posts");
            BoardItemView view = raw.items().getFirst();
            BoardItem sample = view.item();
            assertTrue(view.edit() != null || sample.matches(BoardItem.encode(view.content())), who + ": the post's content does not match its hash");
            assertTrue(sample.verifySignature(), who + ": the post's signature does not hold");
            caller.contacts().resolve(alice.address());
            assertTrue(caller.contacts().signedBySession(sample.author(), sample.signer(), sample.time(), true), who + ": alice's log does not vouch for the post's session");
            assertEquals(posts, uuids(caller.boards().listPosts(board, BoardSort.NEW, 1).items()), who + ": the client dropped posts as not genuine");
            assertEquals(1, caller.boards().listComments(board, first.item().itemUuid()).size());
            assertEquals(1, caller.boards().getItems(board, List.of(first.item().itemUuid(), UUID.randomUUID())).size());
            assertEquals(alice.address(), caller.boards().resolve(board).owner());
            assertEquals(log(alice.client(), board), log(caller, board));
        }
    }

    @Test
    public void testUnknownBoards()
    {
        BoardAddress ghost = BoardAddress.parse("!" + uniqueName("ghost") + "@" + this.home);
        SocialboxClient caller = this.anonymous(this.home, TransportType.TCP);
        SocialboxException resolve = assertThrows(SocialboxException.class, () -> caller.boards().resolve(ghost));
        SocialboxException posts = assertThrows(SocialboxException.class, () -> caller.boards().listPosts(ghost, BoardSort.NEW, 1));
        SocialboxException items = assertThrows(SocialboxException.class, () -> caller.boards().getItems(ghost, List.of(UUID.randomUUID())));
        assertEquals(StandardError.NOT_FOUND, resolve.getError());
        assertEquals(resolve.getError(), posts.getError());
        assertEquals(resolve.getError(), items.getError());
    }

    @Test
    public void testChangesMoveForward()
    {
        TestUser alice = this.register("alice", this.home);
        BoardAddress board = alice.client().boards().create(uniqueName("news"), BoardSettings.community("News", null)).board();
        alice.client().boards().post(board, "Before", null, List.of());
        SocialboxClient reader = this.anonymous(this.home, TransportType.HTTP);

        BoardChanges first = changes(reader, new BoardCursor(board, 0));
        assertTrue(first.items().stream().anyMatch(view -> "Before".equals(view.content().title())));
        BoardChanges nothing = changes(reader, new BoardCursor(board, first.cursor()));
        assertTrue(nothing.items().isEmpty());
        assertTrue(nothing.cursor() >= first.cursor());

        alice.client().boards().post(board, "After", null, List.of());
        BoardChanges next = changes(reader, new BoardCursor(board, first.cursor()));
        assertTrue(next.cursor() > first.cursor());
        assertEquals(List.of("After"), next.items().stream().map(view -> view.content().title()).toList());
        assertError(StandardError.LIMIT_EXCEEDED, () -> reader.call(StandardMethod.BOARDS_LIST_CHANGES, AbstractMethods.parameters("cursors", List.of()),
                BoardChanges[].class));
    }

    @Test
    public void testDirectory()
    {
        TestUser alice = this.register("alice", this.home);
        String word = uniqueName("word");
        BoardSettings listed = BoardSettings.community("Listed " + word, null);
        BoardSettings hidden = new BoardSettings("Hidden " + word, null, listed.posting(), listed.comments(), listed.votes(), listed.media(),
                listed.remote(), false, listed.cleanup(), listed.picture(), listed.newcomerWait());
        BoardAddress shown = alice.client().boards().create(uniqueName("shown"), listed).board();
        alice.client().boards().create(uniqueName("unlisted"), hidden);

        SocialboxClient anonymous = this.anonymous(this.home, TransportType.TCP);
        List<BoardInfo> found = anonymous.boards().listDirectory(this.home, word, 1).items();
        assertEquals(List.of(shown), found.stream().map(BoardInfo::board).toList());
        assertTrue(anonymous.boards().listDirectory(this.home, word, 1_000).items().isEmpty());
        assertTrue(anonymous.boards().listDirectory(this.home, "%" + word + "_", 1).items().isEmpty(), "wildcards match only themselves");
        BoardAddress underscored = alice.client().boards().create(uniqueName("a") + "_b", BoardSettings.community("Named", null)).board();
        assertEquals(List.of(underscored), anonymous.boards().listDirectory(this.home, underscored.name(), 1).items().stream().map(BoardInfo::board).toList());
        assertCleanAnswer("a query of wildcards", () -> anonymous.boards().listDirectory(this.home, "%_%", 1));
    }

    private static Set<UUID> uuids(List<BoardItemView> views)
    {
        return views.stream().map(view -> view.item().itemUuid()).collect(Collectors.toSet());
    }

    private static List<Long> log(SocialboxClient caller, BoardAddress board)
    {
        return List.of(caller.forDomain(board.domain()).call(StandardMethod.BOARDS_GET_LOG, AbstractMethods.parameters("board", board),
                BoardEntry[].class)).stream().map(BoardEntry::seq).toList();
    }

    private static BoardChanges changes(SocialboxClient caller, BoardCursor cursor)
    {
        return caller.call(StandardMethod.BOARDS_LIST_CHANGES, AbstractMethods.parameters("cursors", List.of(cursor)), BoardChanges[].class)[0];
    }
}
