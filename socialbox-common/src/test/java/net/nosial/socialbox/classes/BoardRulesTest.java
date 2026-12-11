package net.nosial.socialbox.classes;

import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.enums.boards.BoardMode;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.boards.BoardState;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BoardRulesTest
{
    private static final BoardAddress BOARD = BoardAddress.parse("!technology@coffee.com");
    private static final PeerAddress OWNER = PeerAddress.parse("alice@coffee.com");
    private static final PeerAddress ADMIN = PeerAddress.parse("bob@teapot.com");
    private static final PeerAddress VISITOR = PeerAddress.parse("carol@coffee.com");
    private static final PeerAddress REMOTE = PeerAddress.parse("dave@teapot.com");
    private static final SigningKeyPair KEY = SigningKeyPair.generate();

    @Test
    public void testBroadcast()
    {
        BoardState state = admin(created(BoardSettings.broadcast("Tech news", null)), ADMIN, List.of(SpacePermission.POST));
        assertEquals(BoardMode.BROADCAST, state.getSettings().mode());
        assertTrue(BoardRules.canPost(state, OWNER));
        assertTrue(BoardRules.canPost(state, ADMIN));
        assertFalse(BoardRules.canPost(state, VISITOR));
        assertTrue(BoardRules.canComment(state, VISITOR));
        assertTrue(BoardRules.canVote(state, VISITOR));

        BoardSettings quiet = new BoardSettings("Tech news", null, state.getSettings().posting(), false, false, true, true, true);
        state = append(state, OWNER, BoardEntryType.SETTINGS, null, null, null, quiet);
        assertFalse(BoardRules.canComment(state, OWNER));
        assertFalse(BoardRules.canVote(state, VISITOR));
        assertEquals(SpacePosting.EVERYONE, state.getSettings().withMode(BoardMode.DISCUSSION).posting());
        assertEquals(BoardMode.DISCUSSION, BoardSettings.community("x", null).mode());
    }

    @Test
    public void testCommunity()
    {
        BoardState state = created(BoardSettings.community("Technology", "All things tech"));
        assertTrue(BoardRules.canPost(state, VISITOR));
        assertTrue(BoardRules.canPost(state, REMOTE));
        assertTrue(BoardRules.canComment(state, REMOTE));
        state = append(state, OWNER, BoardEntryType.BAN, VISITOR, null, null, null);
        assertEquals(SpaceRole.BANNED, state.roleOf(VISITOR));
        assertFalse(BoardRules.canPost(state, VISITOR));

        BoardSettings local = new BoardSettings("Technology", null, state.getSettings().posting(), true, true, true, false, true);
        state = append(state, OWNER, BoardEntryType.SETTINGS, null, null, null, local);
        assertFalse(BoardRules.canPost(state, REMOTE));
        BoardItem post = BoardItem.create(BOARD, BoardItemType.POST, null, null, REMOTE, BoardContent.of("Hi", null, null, null), KEY);
        assertNotNull(BoardRules.checkItem(state, post, null, 0));
    }

    @Test
    public void testNoMembers()
    {
        BoardState state = created(BoardSettings.community("Technology", null));
        BoardEntry join = entry(state, VISITOR, BoardEntryType.JOIN, null, null, null, null);
        assertNotNull(BoardRules.checkEntry(state, join));
        assertNotNull(BoardRules.checkPublic(state, join));
        assertThrows(VerificationException.class, () -> state.apply(join));
        assertNotNull(BoardRules.checkEntry(state, entry(state, VISITOR, BoardEntryType.LEAVE, null, null, null, null)));

        BoardEntry inviteMember = entry(state, OWNER, BoardEntryType.INVITE, VISITOR, null, null, null);
        assertNotNull(BoardRules.checkEntry(state, inviteMember));
        assertThrows(VerificationException.class, () -> state.apply(inviteMember));

        BoardEntry inviteAdmin = entry(state, OWNER, BoardEntryType.INVITE, ADMIN, SpaceRole.ADMIN, List.of(SpacePermission.POST), null);
        assertNull(BoardRules.checkEntry(state, inviteAdmin));
        BoardState offered = state.apply(inviteAdmin);
        BoardEntry accept = entry(offered, ADMIN, BoardEntryType.JOIN, null, null, null, null);
        assertNull(BoardRules.checkEntry(offered, accept));
        BoardState administered = offered.apply(accept);
        assertEquals(SpaceRole.ADMIN, administered.roleOf(ADMIN));
        assertNull(BoardRules.checkEntry(administered, entry(administered, ADMIN, BoardEntryType.LEAVE, null, null, null, null)));
        assertNotNull(BoardRules.checkEntry(administered, entry(administered, OWNER, BoardEntryType.ROLE, ADMIN, SpaceRole.MEMBER, List.of(), null)));
        BoardState demoted = administered.apply(entry(administered, OWNER, BoardEntryType.ROLE, ADMIN, SpaceRole.VISITOR, List.of(), null));
        assertEquals(SpaceRole.VISITOR, demoted.roleOf(ADMIN));

        BoardSettings members = new BoardSettings("Club", null, SpacePosting.MEMBERS, true, true, true, true, false);
        assertNotNull(BoardRules.checkEntry(state, entry(state, OWNER, BoardEntryType.SETTINGS, null, null, null, members)));
        assertThrows(VerificationException.class, () -> append(state, OWNER, BoardEntryType.ROLE, VISITOR,
                SpaceRole.ADMIN, List.of(), null));
    }

    @Test
    public void testRoles()
    {
        BoardState state = admin(created(BoardSettings.community("Technology", null)), ADMIN, List.of(SpacePermission.MEMBERS, SpacePermission.BAN));
        BoardState withAdmin = state;
        assertThrows(VerificationException.class, () -> append(withAdmin, OWNER, BoardEntryType.ROLE, ADMIN, SpaceRole.OWNER, List.of(), null));
        assertThrows(VerificationException.class, () -> append(withAdmin, ADMIN, BoardEntryType.INVITE, VISITOR, SpaceRole.ADMIN, List.of(), null));
        assertThrows(VerificationException.class, () -> append(withAdmin, ADMIN, BoardEntryType.BAN, OWNER, null, null, null));
        assertThrows(VerificationException.class, () -> append(withAdmin, OWNER, BoardEntryType.ROLE, OWNER, SpaceRole.VISITOR, List.of(), null));
        assertThrows(VerificationException.class, () -> append(withAdmin, OWNER, BoardEntryType.LEAVE, null, null, null, null));
        BoardState banned = append(state, ADMIN, BoardEntryType.BAN, VISITOR, null, null, null);
        assertEquals(SpaceRole.BANNED, banned.roleOf(VISITOR));
        assertTrue(SpaceRoles.has(state, ADMIN, SpacePermission.BAN));
        assertFalse(SpaceRoles.has(state, ADMIN, SpacePermission.SETTINGS));
        assertEquals(OWNER, state.getOwner());
    }

    @Test
    public void testMembershipNeedsConsent()
    {
        BoardAddress board = BoardAddress.parse("!" + "cd".repeat(32) + "@coffee.com");
        BoardState state = BoardState.empty(board, BoardType.PRIVATE).apply(BoardEntry.create(board, null, BoardEntryType.CREATE, OWNER, null, null,
                null, new BoardSettings("Club", null, SpacePosting.MEMBERS, true, true, true, true, false), null, 0,
                SpaceCryptography.epochKeys(1, KEY.publicKey(), KEY.publicKey()), KEY));
        BoardState empty = state;
        assertThrows(VerificationException.class, () -> empty.apply(BoardEntry.create(board, empty, BoardEntryType.ROLE,
                OWNER, VISITOR, SpaceRole.MEMBER, List.of(), null, null, KEY)));
        assertThrows(VerificationException.class, () -> empty.apply(BoardEntry.create(board, empty, BoardEntryType.JOIN,
                VISITOR, null, null, null, null, null, KEY)));

        state = state.apply(BoardEntry.create(board, state, BoardEntryType.INVITE, OWNER, VISITOR, null, null, null, null, KEY));
        BoardState declined = state.apply(BoardEntry.create(board, state, BoardEntryType.DECLINE, VISITOR, null, null, null, null, null, KEY));
        assertFalse(declined.getInvited().contains(VISITOR));
        BoardState withdrawn = state.apply(BoardEntry.create(board, state, BoardEntryType.WITHDRAW, OWNER, VISITOR, null, null, null, null, KEY));
        assertFalse(withdrawn.getInvited().contains(VISITOR));
        assertThrows(VerificationException.class, () -> withdrawn.apply(BoardEntry.create(board, withdrawn,
                BoardEntryType.JOIN, VISITOR, null, null, null, null, null, KEY)));

        state = state.apply(BoardEntry.create(board, state, BoardEntryType.JOIN, VISITOR, null, null, null, null, null, KEY));
        assertEquals(SpaceRole.MEMBER, state.roleOf(VISITOR));
    }

    @Test
    public void testTransfer()
    {
        BoardState state = admin(created(BoardSettings.community("Technology", null)), ADMIN, List.of());
        BoardState before = state;
        assertThrows(VerificationException.class, () -> append(before, OWNER, BoardEntryType.TRANSFER, REMOTE, null, null, null));
        assertThrows(VerificationException.class, () -> append(before, ADMIN, BoardEntryType.TRANSFER, ADMIN, null, null, null));

        state = append(state, OWNER, BoardEntryType.TRANSFER, ADMIN, null, null, null);
        assertEquals(ADMIN, state.getOwner());
        assertEquals(SpaceRole.OWNER, state.roleOf(ADMIN));
        assertEquals(SpaceRole.ADMIN, state.roleOf(OWNER));
        assertTrue(SpaceRoles.has(state, OWNER, SpacePermission.PROMOTE));

        BoardState personal = BoardState.personal(BoardAddress.parse("!alice@coffee.com"));
        assertNotNull(BoardRules.checkEntry(personal, BoardEntry.create(personal.getBoard(), personal, BoardEntryType.TRANSFER, OWNER, VISITOR, null,
                null, null, null, KEY)));
    }

    @Test
    public void testPromote()
    {
        BoardState state = admin(created(BoardSettings.community("Technology", null)), ADMIN, List.of(SpacePermission.PROMOTE, SpacePermission.MEMBERS,
                SpacePermission.PIN));
        BoardState promoter = state;
        assertThrows(VerificationException.class, () -> append(promoter, ADMIN, BoardEntryType.INVITE, VISITOR, SpaceRole.ADMIN,
                List.of(SpacePermission.BAN), null));
        assertThrows(VerificationException.class, () -> append(promoter, ADMIN, BoardEntryType.INVITE, VISITOR, SpaceRole.ADMIN,
                List.of(SpacePermission.PROMOTE), null));

        state = append(state, ADMIN, BoardEntryType.INVITE, VISITOR, SpaceRole.ADMIN, List.of(SpacePermission.PIN), null);
        state = append(state, VISITOR, BoardEntryType.JOIN, null, null, null, null);
        assertEquals(SpaceRole.ADMIN, state.roleOf(VISITOR));
        BoardState promoted = state;
        assertThrows(VerificationException.class, () -> append(promoted, VISITOR, BoardEntryType.ROLE, ADMIN, SpaceRole.VISITOR, List.of(), null));
        state = append(state, ADMIN, BoardEntryType.ROLE, VISITOR, SpaceRole.VISITOR, List.of(), null);
        assertEquals(SpaceRole.VISITOR, state.roleOf(VISITOR));
    }

    @Test
    public void testRemoteAdminInvitation()
    {
        BoardState state = created(BoardSettings.community("Technology", null));
        state = append(state, OWNER, BoardEntryType.SETTINGS, null, null, null,
                new BoardSettings("Technology", null, state.getSettings().posting(), true, true, true, false, true));
        assertFalse(BoardRules.canWrite(state, REMOTE));
        state = append(state, OWNER, BoardEntryType.INVITE, REMOTE, SpaceRole.ADMIN, List.of(SpacePermission.PIN), null);
        state = append(state, REMOTE, BoardEntryType.JOIN, null, null, null, null);
        assertEquals(SpaceRole.ADMIN, state.roleOf(REMOTE));
    }

    @Test
    public void testRanks()
    {
        BoardState state = admin(created(BoardSettings.community("Technology", null)), ADMIN, List.of(SpacePermission.BAN, SpacePermission.MODERATE));
        state = append(state, OWNER, BoardEntryType.BAN, VISITOR, null, null, null);
        BoardState ownerBan = state;
        assertThrows(VerificationException.class, () -> append(ownerBan, ADMIN, BoardEntryType.UNBAN, VISITOR, null, null, null));
        state = append(state, ADMIN, BoardEntryType.BAN, REMOTE, null, null, null);
        state = append(state, ADMIN, BoardEntryType.UNBAN, REMOTE, null, null, null);
        assertEquals(SpaceRole.VISITOR, state.roleOf(REMOTE));

        BoardState moderated = state;
        UUID item = Uuids.generate();
        assertThrows(VerificationException.class, () -> moderated.apply(BoardEntry.create(BOARD, moderated, BoardEntryType.REMOVE_ITEM, ADMIN, OWNER, null, null, null, item, KEY)));
        assertNotNull(moderated.apply(BoardEntry.create(BOARD, moderated, BoardEntryType.REMOVE_ITEM, ADMIN, REMOTE, null, null, null, item, KEY)));

        BoardEntry pin = BoardEntry.create(BOARD, moderated, BoardEntryType.PIN, OWNER, REMOTE, null, null, null, item, KEY);
        assertNotNull(BoardRules.checkItemEntry(pin, null));
        assertNotNull(BoardRules.checkItemEntry(pin, new BoardRules.Target(VISITOR, BoardItemType.POST, false)));
        assertNotNull(BoardRules.checkItemEntry(pin, new BoardRules.Target(REMOTE, BoardItemType.COMMENT, false)));
        assertNull(BoardRules.checkItemEntry(pin, new BoardRules.Target(REMOTE, BoardItemType.POST, false)));
    }

    @Test
    public void testPrivateMembers()
    {
        BoardAddress board = BoardAddress.parse("!" + "ab".repeat(32) + "@coffee.com");
        BoardState state = BoardState.empty(board, BoardType.PRIVATE).apply(BoardEntry.create(board, null, BoardEntryType.CREATE, OWNER, null, null,
                null, BoardSettings.community("Secret", null), null, 0,
                SpaceCryptography.epochKeys(1, KEY.publicKey(), KEY.publicKey()), KEY));
        for(PeerAddress account : List.of(ADMIN, VISITOR))
        {
            state = state.apply(BoardEntry.create(board, state, BoardEntryType.INVITE, OWNER, account, null, null, null, null, KEY));
            state = state.apply(BoardEntry.create(board, state, BoardEntryType.JOIN, account, null, null, null, null, null, KEY));
        }

        assertTrue(SpaceRoles.has(state, VISITOR, SpacePermission.MODERATE));
        assertFalse(SpaceRoles.has(state, VISITOR, SpacePermission.MEMBERS));
        assertTrue(SpaceRoles.canModerate(state, VISITOR, ADMIN));
        assertFalse(SpaceRoles.canModerate(state, VISITOR, OWNER));
        BoardState members = state;
        assertThrows(VerificationException.class, () -> members.apply(BoardEntry.create(board, members, BoardEntryType.INVITE, VISITOR, REMOTE, null,
                null, null, null, KEY)));
        assertThrows(VerificationException.class, () -> members.apply(BoardEntry.create(board, members, BoardEntryType.SETTINGS, VISITOR, null, null,
                null, BoardSettings.broadcast("Mine", null), null, KEY)));
    }

    @Test
    public void testLibrary()
    {
        BoardState state = created(BoardSettings.community("Technology", null));
        BoardItem file = BoardItem.create(BOARD, BoardItemType.FILE, null, null, VISITOR, BoardContent.of(null, null, null, null), KEY);
        assertNull(BoardRules.checkItem(state, file, null, 1));
        assertNotNull(BoardRules.checkItem(state, file, null, 2));

        BoardSettings noMedia = new BoardSettings("Technology", null, state.getSettings().posting(), true, true, false, true, true);
        state = append(state, OWNER, BoardEntryType.SETTINGS, null, null, null, noMedia);
        assertNotNull(BoardRules.checkItem(state, file, null, 1));
        BoardItem post = BoardItem.create(BOARD, BoardItemType.POST, null, null, VISITOR, BoardContent.of("Hi", null, null, null), KEY);
        assertNull(BoardRules.checkItem(state, post, null, 0));
    }

    @Test
    public void testPersonal()
    {
        BoardState state = BoardState.personal(BoardAddress.parse("!alice@coffee.com"));
        assertEquals(BoardType.PERSONAL, state.getType());
        assertEquals(SpaceRole.OWNER, state.roleOf(OWNER));
        assertTrue(BoardRules.canPost(state, OWNER));
        assertFalse(BoardRules.canPost(state, VISITOR));
        assertTrue(BoardRules.canComment(state, VISITOR));
        assertEquals(BoardMode.BROADCAST, state.getSettings().mode());
        // The owner invites administrators who post under their own name
        BoardState withAdmin = state.apply(BoardEntry.create(state.getBoard(), state, BoardEntryType.INVITE, OWNER, ADMIN, SpaceRole.ADMIN,
                List.of(SpacePermission.POST), null, null, KEY));
        withAdmin = withAdmin.apply(BoardEntry.create(withAdmin.getBoard(), withAdmin, BoardEntryType.JOIN, ADMIN, null, null, null, null, null, KEY));
        assertTrue(BoardRules.canPost(withAdmin, ADMIN));
        BoardEntry demote = BoardEntry.create(state.getBoard(), state, BoardEntryType.ROLE, OWNER, OWNER, SpaceRole.MEMBER, null, null, null, KEY);
        assertThrows(VerificationException.class, () -> state.apply(demote));
    }

    @Test
    public void testChain()
    {
        BoardState state = created(BoardSettings.community("Technology", null));
        BoardEntry stale = BoardEntry.create(BOARD, null, BoardEntryType.SETTINGS, OWNER, null, null, null, BoardSettings.broadcast("x", null), null, KEY);
        assertThrows(VerificationException.class, () -> state.apply(stale));
        assertNull(BoardRules.checkEntry(state, BoardEntry.create(BOARD, state, BoardEntryType.PIN, OWNER, VISITOR, null, null, null, Uuids.generate(), KEY)));
    }

    /**
     * Adds an administrator to the board state by applying an owner invitation and the account's join entry.
     *
     * @param state The board state to update.
     * @param account The account to add as an administrator.
     * @param permissions The permissions assigned with the administrator role.
     * @return The updated board state.
     */
    private static BoardState admin(BoardState state, PeerAddress account, List<SpacePermission> permissions)
    {
        state = append(state, OWNER, BoardEntryType.INVITE, account, SpaceRole.ADMIN, permissions, null);
        return append(state, account, BoardEntryType.JOIN, null, null, null, null);
    }

    /**
     * Creates a signed board entry for the test board using the supplied state, actor, entry type, target, role,
     * permissions, and settings.
     *
     * @param state The current board state used as the log head.
     * @param actor The account creating the entry.
     * @param type The type of board entry to create.
     * @param target The account acted on, may be null.
     * @param role The role assigned or offered, may be null.
     * @param permissions The permissions assigned or offered, may be null.
     * @param settings The board settings for create or settings entries, may be null.
     * @return The signed board entry.
     */
    private static BoardEntry entry(BoardState state, PeerAddress actor, BoardEntryType type, PeerAddress target, SpaceRole role,
                                    List<SpacePermission> permissions, BoardSettings settings)
    {
        return BoardEntry.create(BOARD, state, type, actor, target, role, permissions, settings, null, KEY);
    }

    /**
     * Creates an initial community board state by applying a CREATE entry with the supplied settings.
     *
     * @param settings The board settings to apply to the created state.
     * @return The created board state.
     */
    /**
     * An author's items carry no URLs or shared items until the newcomer wait after its first item passed; the owner
     * never waits.
     */
    @Test
    public void testNewcomerWait()
    {
        BoardState state = created(new BoardSettings("Technology", null, SpacePosting.EVERYONE, true, true, true, true, true,
                BoardSettings.DEFAULT_CLEANUP, null, 60));
        BoardContent link = BoardContent.of(null, "see https://example.com", null, List.of());
        long now = 1_000_000;

        assertEquals(0, BoardRules.newcomerWait(state, VISITOR, BoardContent.of(null, "hello", null, List.of()), null, now));
        assertEquals(60_000, BoardRules.newcomerWait(state, VISITOR, link, null, now));
        assertEquals(60_000, BoardRules.newcomerWait(state, VISITOR, BoardContent.of(null, null, "<a href=\"x\">x</a>", List.of()), null, now));
        assertEquals(0, BoardRules.newcomerWait(state, VISITOR, link, now - 60_000, now));
        assertEquals(0, BoardRules.newcomerWait(state, OWNER, link, null, now));
    }

    private static BoardState created(BoardSettings settings)
    {
        return BoardState.empty(BOARD, BoardType.COMMUNITY).apply(BoardEntry.create(BOARD, null, BoardEntryType.CREATE, OWNER, null, null, null, settings, null, KEY));
    }

    /**
     * Creates a board entry for the test board and applies it to the supplied state.
     *
     * @param state The current board state to update.
     * @param actor The account creating the entry.
     * @param type The type of board entry to append.
     * @param target The account acted on, may be null.
     * @param role The role assigned or offered, may be null.
     * @param permissions The permissions assigned or offered, may be null.
     * @param settings The board settings for create or settings entries, may be null.
     * @return The updated board state after applying the created entry.
     */
    private static BoardState append(BoardState state, PeerAddress actor, BoardEntryType type, PeerAddress target, SpaceRole role,
                                     List<SpacePermission> permissions, BoardSettings settings)
    {
        return state.apply(BoardEntry.create(BOARD, state, type, actor, target, role, permissions, settings, null, KEY));
    }
}
