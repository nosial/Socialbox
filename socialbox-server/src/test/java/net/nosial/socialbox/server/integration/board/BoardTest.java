package net.nosial.socialbox.server.integration.board;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.files.FileUpload;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.enums.ProtocolConstant;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.boards.TimelineItem;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.boards.BoardMode;
import net.nosial.socialbox.enums.boards.BoardSort;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardInfo;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.boards.BoardState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = FunctionSet.BOARDS)
public class BoardTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testCommunityBoard() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        String name = uniqueName("tech");
        BoardInfo info = alice.client().boards().create(name, BoardSettings.community("Technology", "All things tech"));
        BoardAddress board = info.board();
        assertEquals(alice.address(), info.owner());

        Path picture = this.directory.resolve("diagram.png");
        Files.write(picture, Cryptography.randomBytes(5000));
        BoardItemView post = john.client().boards().post(board, "Hello from teapot", "Cross-server post", List.of(picture));
        assertTrue(alice.client().boards().verify(post));
        assertEquals(1, post.content().media().size());
        assertArrayEquals(Files.readAllBytes(picture), alice.client().files().downloadBytes(post.content().media().getFirst()));

        BoardItemView comment = alice.client().boards().comment(board, post, "Welcome!");
        assertEquals(1, comment.depth());
        assertEquals(1, john.client().boards().vote(board, post.item().itemUuid(), 1).upvotes());
        assertEquals(2, alice.client().boards().vote(board, post.item().itemUuid(), 1).upvotes());

        Page<BoardItemView> posts = this.anonymous(this.home, TransportType.TCP).call(StandardMethod.BOARDS_LIST_POSTS,
                Map.of("board", board.toString()), new TypeReference<>() {});
        assertEquals(1, posts.items().size());
        assertEquals(1, alice.client().boards().listComments(board, post.item().itemUuid()).size());
        assertTrue(john.client().boards().listPosts(board, BoardSort.HOT, 1).items().stream().allMatch(view -> john.client().boards().verify(view)));
        for(BoardSort sort : BoardSort.values())
        {
            assertTrue(john.client().boards().listPosts(board, sort, Integer.MAX_VALUE).items().isEmpty(), sort.name());
        }
    }

    @Test
    public void testParallelUsersFromEveryServer()
    {
        int users = 2 * this.servers.size();
        TestUser alice = this.register("alice", this.home);
        BoardAddress board = alice.client().boards().create(uniqueName("busy"), BoardSettings.community("Busy", null)).board();
        BoardItemView seed = alice.client().boards().post(board, "Vote here", null, List.of());
        List<TestUser> posters = this.registerAcross("poster", users);

        List<BoardItemView> posts = parallel(users, index ->
        {
            TestUser poster = posters.get(index);
            poster.client().boards().vote(board, seed.item().itemUuid(), 1);
            poster.client().boards().comment(board, seed, "Comment " + index);
            return poster.client().boards().post(board, "Post " + index, null, List.of());
        });

        assertEquals(users, posts.stream().map(post -> post.item().itemUuid()).distinct().count());
        assertTrue(posts.stream().allMatch(post -> alice.client().boards().verify(post)));
        assertEquals(users + 1, alice.client().boards().vote(board, seed.item().itemUuid(), 1).upvotes());
    }

    @Test
    public void testBroadcastAndRoles()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        TestUser carol = this.register("carol", this.home);
        BoardAddress board = alice.client().boards().create(uniqueName("news"), BoardSettings.broadcast("News", null)).board();
        assertEquals(BoardMode.BROADCAST, alice.client().boards().resolve(board).settings().mode());
        assertError(StandardError.FORBIDDEN, () -> carol.client().boards().post(board, "Not mine", null, List.of()));

        assertError(StandardError.SPACE_LOG_INVALID, () -> alice.client().boards().setRole(board, john.address(), SpaceRole.ADMIN,
                List.of(SpacePermission.POST)));
        assertError(StandardError.FORBIDDEN, () -> alice.client().boards().act(board, BoardEntryType.INVITE, john.address(), null));
        assertError(StandardError.FORBIDDEN, () -> john.client().boards().join(board));
        alice.client().boards().invite(board, john.address(), List.of(SpacePermission.POST, SpacePermission.MODERATE));
        john.client().boards().join(board);
        BoardItemView post = john.client().boards().post(board, "Release notes", "Version 1.0 is out", List.of());
        BoardItemView comment = carol.client().boards().comment(board, post, "Nice");
        assertEquals(1, carol.client().boards().vote(board, post.item().itemUuid(), 1).upvotes());
        assertTrue(carol.client().boards().verify(comment));
        assertError(StandardError.SPACE_LOG_INVALID, () -> john.client().boards().setRole(board, carol.address(), SpaceRole.ADMIN, List.of()));

        BoardSettings quiet = new BoardSettings("News", null, BoardSettings.broadcast("x", null).posting(), false, false, true, true, true);
        alice.client().boards().setSettings(board, quiet);
        assertError(StandardError.FEATURE_DISABLED, () -> carol.client().boards().comment(board, post, "Again"));

        alice.client().boards().act(board, BoardEntryType.PIN, null, post.item().itemUuid());
        BoardState state = carol.client().boards().getState(board);
        assertTrue(state.isPinned(post.item().itemUuid()));
        assertEquals(SpaceRole.ADMIN, state.roleOf(john.address()));
        assertEquals(SpaceRole.VISITOR, state.roleOf(carol.address()));
        assertTrue(state.getMembers().isEmpty());

        alice.client().boards().setRole(board, john.address(), SpaceRole.VISITOR, List.of());
        assertError(StandardError.FORBIDDEN, () -> john.client().boards().post(board, "Still here?", null, List.of()));
    }

    @Test
    public void testNoMembership()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BoardAddress board = alice.client().boards().create(uniqueName("open"), BoardSettings.community("Open", null)).board();
        BoardItemView post = john.client().boards().post(board, "No joining needed", null, List.of());
        alice.client().boards().comment(board, post, "Welcome");
        john.client().boards().vote(board, post.item().itemUuid(), 1);
        john.client().boards().subscribe(board);
        assertEquals(1, john.client().boards().listSubscriptions().stream().filter(subscription -> subscription.board().equals(board)).count());

        assertEquals(1, alice.client().boards().getState(board).getSeq() + 1);
        assertError(StandardError.FORBIDDEN, () -> john.client().boards().act(board, BoardEntryType.LEAVE, null, null));

        alice.client().boards().ban(board, john.address(), 0);
        assertError(StandardError.FORBIDDEN, () -> john.client().boards().listPosts(board, BoardSort.NEW, 1));
        assertError(StandardError.FORBIDDEN, () -> john.client().boards().comment(board, post, "Let me back"));
    }

    @Test
    public void testPersonalBoardAndTimeline()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BoardAddress personal = BoardAddress.personal(alice.address());
        assertEquals(0, john.client().boards().resolve(personal).posts());
        BoardItemView post = alice.client().boards().post(personal, "My first post", "Hello world", List.of());
        assertError(StandardError.FORBIDDEN, () -> john.client().boards().post(personal, "Not my board", null, List.of()));
        john.client().boards().comment(personal, post, "Hi Alice");

        assertEquals(BoardMode.BROADCAST, john.client().boards().resolve(personal).settings().mode());
        alice.client().boards().invite(personal, john.address(), List.of(SpacePermission.POST));
        john.client().boards().join(personal);
        assertTrue(john.client().boards().listSubscriptions().stream().anyMatch(subscription -> subscription.board().equals(personal)), "a joined board is not followed");
        BoardItemView guest = john.client().boards().post(personal, "Guest post", null, List.of());
        assertEquals(john.address(), guest.item().author());
        assertEquals(SpaceRole.ADMIN, alice.client().boards().getState(personal).roleOf(john.address()));

        BoardAddress community = alice.client().boards().create(uniqueName("misc"), BoardSettings.community("Misc", null)).board();
        assertTrue(alice.client().boards().listSubscriptions().stream().anyMatch(subscription -> subscription.board().equals(community)), "a created board is not followed");
        john.client().boards().post(community, "Second board", null, List.of());
        john.client().boards().subscribe(personal);
        john.client().boards().subscribe(community);
        List<TimelineItem> timeline = john.client().boards().getTimeline(50);
        assertEquals(3, timeline.size());
        assertTrue(timeline.stream().allMatch(TimelineItem::verified));
        assertEquals("Second board", timeline.getFirst().view().content().title());
    }

    @Test
    public void testFilesAreAttached() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BoardAddress board = alice.client().boards().create(uniqueName("files"), BoardSettings.community("Files", null)).board();

        Path manual = this.directory.resolve("manual.pdf");
        Files.write(manual, Cryptography.randomBytes(7000));
        FileReference loose = john.client().boards().uploadFile(board, manual, "loose.pdf", "application/pdf");
        assertArrayEquals(Files.readAllBytes(manual), john.client().boards().downloadFile(board, loose));
        assertError(StandardError.NOT_FOUND, () -> alice.client().boards().downloadFile(board, loose));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().boards().post(board, BoardContent.of("Stolen", null, List.of(loose))));
        assertTrue(alice.client().boards().listFiles(board, 1).items().isEmpty());

        BoardItemView first = john.client().boards().post(board, BoardContent.of("The manual", null, List.of(loose)));
        BoardItemView second = john.client().boards().post(board, BoardContent.of("Again", null, List.of(loose)));
        Page<BoardItemView> files = alice.client().boards().listFiles(board, 1);
        assertEquals(2, files.items().size());
        var copy = alice.client().boards().saveFile(board, files.items().getFirst().content().media().getFirst(), null);
        assertEquals(this.home, copy.reference().host());
        assertArrayEquals(Files.readAllBytes(manual), alice.client().files().downloadBytes(copy.reference()));

        john.client().boards().edit(board, first, BoardContent.of("No manual", null, List.of()));
        assertEquals(1, alice.client().boards().listFiles(board, 1).items().size());
        assertArrayEquals(Files.readAllBytes(manual), alice.client().boards().downloadFile(board, loose));
        john.client().boards().edit(board, second, BoardContent.of("None left", null, List.of()));
        eventually(() -> isGone(john, loose), gone -> gone);

        BoardSettings noMedia = new BoardSettings("Files", null, BoardSettings.community("x", null).posting(), true, true, false, true, true);
        alice.client().boards().setSettings(board, noMedia);
        assertError(StandardError.FORBIDDEN, () -> john.client().boards().post(board, "With a file", null, List.of(manual)));
        john.client().boards().post(board, "Still posting", null, List.of());
    }

    @Test
    public void testUnattachedUploadsAreBounded()
    {
        TestUser alice = this.register("alice", this.home);
        BoardAddress board = alice.client().boards().create(uniqueName("loose"), BoardSettings.community("Loose", null)).board();
        int chunk = ProtocolConstant.FILES_CHUNK_SIZE.getInt();
        for(int i = 0; i < SealedRecord.MAX_FILES; i++)
        {
            FileUpload upload = alice.client().files().create(chunk, 1, 284, board.container());
            alice.client().files().data().put(upload.transfer(), 0, new byte[284], sent -> {});
            alice.client().files().complete(upload.file().fileUuid());
        }

        assertError(StandardError.LIMIT_EXCEEDED, () -> alice.client().files().create(chunk, 1, 284, board.container()));
        // Its own files are another matter
        alice.client().files().create(chunk, 1, 284, null);
    }

    private static boolean isGone(TestUser user, FileReference file)
    {
        try
        {
            user.client().files().downloadBytes(file);
            return false;
        }
        catch(SocialboxException e)
        {
            return e.is(StandardError.NOT_FOUND);
        }
    }

    @Test
    public void testTransfer()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BoardAddress board = alice.client().boards().create(uniqueName("own"), BoardSettings.community("Owned", null)).board();
        assertError(StandardError.SPACE_LOG_INVALID, () -> alice.client().boards().act(board, BoardEntryType.LEAVE, null, null));
        assertError(StandardError.SPACE_LOG_INVALID, () -> alice.client().boards().transfer(board, john.address()));

        alice.client().boards().invite(board, john.address(), List.of());
        john.client().boards().join(board);
        alice.client().boards().transfer(board, john.address());
        assertEquals(john.address(), alice.client().boards().resolve(board).owner());
        assertEquals(SpaceRole.ADMIN, john.client().boards().getState(board).roleOf(alice.address()));
        alice.client().boards().act(board, BoardEntryType.LEAVE, null, null);
    }
}
