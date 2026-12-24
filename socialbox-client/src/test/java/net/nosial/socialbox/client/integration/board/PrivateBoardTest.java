package net.nosial.socialbox.client.integration.board;

import net.nosial.socialbox.objects.spaces.SpaceLogHead;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.boards.PrivateBoardView;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.boards.BoardRecord;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.boards.BoardVote;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = FunctionSet.BOARDS, privateSpaces = true)
public class PrivateBoardTest extends SocialboxTestCase
{
    @Test
    public void testInviteReadAndRemove()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        TestUser carol = this.register("carol", this.home);
        BoardAddress board = alice.client().boards().createPrivate(this.home, BoardSettings.community("Secret club", null));
        assertTrue(board.isPrivate());
        alice.client().boards().postPrivate(board, "Welcome", "Only members read this", List.of());

        alice.client().boards().invitePrivate(board, john.address());
        alice.client().boards().invitePrivate(board, carol.address());
        assertEquals(board, john.client().boards().acceptInvite(this.invitation(john, InboxMessageType.BOARD_INVITE)));
        assertEquals(board, carol.client().boards().acceptInvite(this.invitation(carol, InboxMessageType.BOARD_INVITE)));

        SocialboxClient laptop = this.signIn(john.identity());
        PrivateBoardView view = laptop.boards().readPrivate(board);
        assertEquals("Welcome", view.items().getFirst().content().title());
        assertEquals(SpaceRole.MEMBER, view.state().roleOf(john.address()));

        john.client().boards().commentPrivate(board, view.items().getFirst(), "Glad to be here");
        alice.client().boards().removeMember(board, carol.address(), false);
        // John is away for two more rekeys and goes on from slot to slot
        assertEquals(List.of(), alice.client().boards().rekeyPrivate(board, null));
        assertEquals(List.of(), alice.client().boards().rekeyPrivate(board, null));
        alice.client().boards().postPrivate(board, "After the rekey", null, List.of());
        assertEquals(3, john.client().boards().readPrivate(board).items().size());
        assertError(StandardError.ACCESS_INVALID, () -> carol.client().boards().readPrivate(board));
    }

    @Test
    public void testDemotedAdministratorLosesTheKey()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BoardAddress board = alice.client().boards().createPrivate(this.home, BoardSettings.community("Staff", null));
        alice.client().boards().invitePrivate(board, john.address());
        john.client().boards().acceptInvite(this.invitation(john, InboxMessageType.BOARD_INVITE));

        alice.client().boards().setRole(board, john.address(), SpaceRole.ADMIN, List.of(SpacePermission.MEMBERS));
        assertEquals(SpaceRole.ADMIN, john.client().boards().readPrivate(board).state().roleOf(john.address()));

        alice.client().boards().setRole(board, john.address(), SpaceRole.MEMBER, List.of());
        assertEquals(SpaceRole.MEMBER, john.client().boards().readPrivate(board).state().roleOf(john.address()));
        assertThrows(RuntimeException.class, () -> john.client().boards().rekeyPrivate(board, alice.address()));
    }

    @Test
    public void testInviteeGetsKeysOfARekey()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BoardAddress board = alice.client().boards().createPrivate(this.home, BoardSettings.community("Pending", null));
        alice.client().boards().invitePrivate(board, john.address());
        alice.client().boards().rekeyPrivate(board, null);
        alice.client().boards().postPrivate(board, "Written after the rekey", null, List.of());

        assertEquals(1, this.invitations(john, InboxMessageType.BOARD_INVITE).size(), "the invitee has a key slot, so nothing is mailed again");
        assertEquals(board, john.client().boards().acceptInvite(this.invitations(john, InboxMessageType.BOARD_INVITE).getFirst()));
        assertEquals("Written after the rekey", john.client().boards().readPrivate(board).items().getFirst().content().title());
    }

    @Test
    public void testMembersCannotPromoteThemselves()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BoardAddress board = alice.client().boards().createPrivate(this.home, BoardSettings.community("Flat", null));
        alice.client().boards().invitePrivate(board, john.address());
        john.client().boards().acceptInvite(this.invitation(john, InboxMessageType.BOARD_INVITE));
        assertVerification(VerificationException.Reason.SPACE_LOG_INVALID, () -> john.client().boards().appendPrivate(board, BoardEntryType.ROLE, john.address(),
                SpaceRole.ADMIN, List.of(SpacePermission.MEMBERS), null, null));
        assertVerification(VerificationException.Reason.SPACE_LOG_INVALID, () -> john.client().boards().appendPrivate(board, BoardEntryType.TRANSFER, john.address(),
                null, null, null, null));
    }

    @Test
    public void testTransfer()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BoardAddress board = alice.client().boards().createPrivate(this.home, BoardSettings.community("Handover", null));
        alice.client().boards().invitePrivate(board, john.address());
        john.client().boards().acceptInvite(this.invitation(john, InboxMessageType.BOARD_INVITE));

        alice.client().boards().transfer(board, john.address());
        PrivateBoardView view = john.client().boards().readPrivate(board);
        assertEquals(john.address(), view.state().getOwner());
        assertEquals(SpaceRole.ADMIN, view.state().roleOf(alice.address()));

        // The new owner moves the board on with its owner key
        john.client().boards().rekeyPrivate(board, null);
        assertEquals(john.address(), alice.client().boards().readPrivate(board).state().getOwner());
    }

    @Test
    public void testMemberWithoutASlotAsks()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BoardAddress board = alice.client().boards().createPrivate(this.home, BoardSettings.community("Left out", null));
        alice.client().boards().invitePrivate(board, john.address());
        john.client().boards().acceptInvite(this.invitation(john, InboxMessageType.BOARD_INVITE));

        // Passed over like an account that could not be reached
        alice.client().boards().rekeyPrivate(board, john.address());
        assertError(StandardError.ACCESS_INVALID, () -> john.client().boards().readPrivate(board));
        john.client().boards().requestJoin(board, null, alice.address());
        alice.client().boards().invitePrivate(board, john.address());
        john.client().boards().acceptInvite(this.invitations(john, InboxMessageType.BOARD_INVITE).getLast());
        PrivateBoardView view = john.client().boards().readPrivate(board);
        assertEquals(SpaceRole.MEMBER, view.state().roleOf(john.address()));
        john.client().boards().postPrivate(board, "Back", null, List.of());
        assertEquals("Back", alice.client().boards().readPrivate(board).items().getFirst().content().title());
    }

    @Test
    public void testBackdatedPrivateItemsIgnored()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        BoardAddress board = alice.client().boards().createPrivate(this.home, BoardSettings.community("Hush", null));
        var welcome = alice.client().boards().postPrivate(board, "Welcome", null, List.of());
        alice.client().boards().invitePrivate(board, bob.address());
        bob.client().boards().acceptInvite(this.invitation(bob, InboxMessageType.BOARD_INVITE));
        bob.client().boards().postPrivate(board, "Before the mute", null, List.of());
        alice.client().boards().appendPrivate(board, BoardEntryType.MUTE, bob.address(), null, null, null, null, 0);

        var subscription = bob.client().boards().listSubscriptions().stream().filter(candidate -> candidate.board().equals(board)).findFirst().orElseThrow();
        long now = System.currentTimeMillis();
        var key = bob.client().getIdentityKeyPair();
        try(var session = new PrivateSpaceSession<>(bob.client(), board, subscription.nonce(),
                subscription.secrets(), null, BoardRecord.class, record ->
                RecordClass.CONTENT))
        {
            session.put(List.of(datedPost(bob, board, key, "Backdated", now - 600_000), datedPost(bob, board, key, "From the future", now + 600_000),
                    datedVote(bob, board, key, welcome.itemUuid(), now - 600_000)));
        }

        PrivateBoardView view = alice.client().boards().readPrivate(board);
        List<String> titles = view.items().stream().map(item -> item.content() == null ? null : item.content().title()).filter(Objects::nonNull)
                .toList();
        assertTrue(titles.contains("Before the mute"));
        assertTrue(!titles.contains("Backdated") && !titles.contains("From the future"), titles.toString());
        assertEquals(0, view.items().stream().filter(item -> item.item().itemUuid().equals(welcome.itemUuid())).findFirst().orElseThrow().upvotes());
    }

    /**
     * Returns a post record signed with a chosen creation time.
     *
     * @param user The author of the post.
     * @param board The board the post belongs to.
     * @param key The signing key pair used to sign the post.
     * @param title The post title.
     * @param time The timestamp to store on the post.
     * @return The signed board record containing the post and its content.
     */
    private static BoardRecord datedPost(TestUser user, BoardAddress board, SigningKeyPair key, String title, long time)
    {
        var content = BoardContent.of(title, null, List.of()).withLogHead(new SpaceLogHead(0, new byte[32]));
        byte[] hash = Cryptography.hash(Codec.encode(
                Encoding.MSGPACK, content));
        UUID id = Uuids.generate();
        var unsigned = new BoardItem(board, id, BoardItemType.POST, null, null,
                user.address(), hash, time, key.publicKey(), new byte[0]);
        var signed = new BoardItem(board, id, BoardItemType.POST, null, null,
                user.address(), hash, time, key.publicKey(), key.sign(unsigned.tbs()));
        return new BoardRecord(null, signed, content, null);
    }

    /**
     * Returns a vote record signed with a chosen creation time.
     *
     * @param user The user casting the vote.
     * @param board The board the vote belongs to.
     * @param key The signing key pair used to sign the vote.
     * @param item The item being voted on.
     * @param time The timestamp to store on the vote.
     * @return The signed board record containing the vote.
     */
    private static BoardRecord datedVote(TestUser user, BoardAddress board, SigningKeyPair key, UUID item, long time)
    {
        var unsigned = new BoardVote(board, item, user.address(), 1, time, key.publicKey(), new byte[0]);
        var signed = new BoardVote(board, item, user.address(), 1, time, key.publicKey(), key.sign(unsigned.tbs()));
        return new BoardRecord(null, null, null, signed);
    }

    /**
     * Synchronizes the user's inbox and returns opened messages of the requested type sent by other users.
     *
     * @param user The user whose inbox is synchronized and searched.
     * @param type The inbox message type to match.
     * @return The opened matching inbox messages, in reverse entry order.
     */
    private List<OpenedMessage> invitations(TestUser user, InboxMessageType type)
    {
        user.client().inbox().sync();
        return user.client().inbox().listEntries().reversed().stream().filter(candidate -> candidate.summary() != null &&
                candidate.summary().type() == type && !user.address().equals(candidate.summary().from())).map(candidate ->
                user.client().inbox().open(candidate)).toList();
    }

    /**
     * Synchronizes the user's inbox, finds the first message of the requested type sent by another user, and opens it.
     *
     * @param user The user whose inbox is synchronized and searched.
     * @param type The inbox message type to match.
     * @return The opened matching inbox message.
     */
    private OpenedMessage invitation(TestUser user, InboxMessageType type)
    {
        // Messages of the type others sent this account (not its own sent copies)
        Predicate<MailboxEntry> wanted = candidate -> candidate.summary() != null && candidate.summary().type() == type &&
                !user.address().equals(candidate.summary().from());
        MailboxEntry entry = eventually(() -> user.client().inbox().sync(), entries -> entries.stream().anyMatch(wanted)).stream().filter(wanted)
                .findFirst().orElseThrow();
        return user.client().inbox().open(entry);
    }
}
