package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.objects.spaces.SpaceMembership;
import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.classes.BoardRules;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.boards.BoardKind;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.spaces.SpaceInvitation;
import net.nosial.socialbox.objects.spaces.SpaceRestriction;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class BoardState implements SpaceStateInterface
{
    private final BoardAddress board;
    private final BoardKind kind;
    private final BoardSettings settings;
    private final SpaceMembership membership;
    private final Set<String> pinned;
    private final Set<String> locked;
    private final Set<String> removed;
    private final boolean deleted;
    private final long seq;
    private final byte[] hash;
    private final long time;
    private final long clock;

    private BoardState(BoardAddress board, BoardKind kind, BoardSettings settings, SpaceMembership membership, Set<String> pinned, Set<String> locked,
                       Set<String> removed, boolean deleted, long seq, byte[] hash, long time, long clock)
    {
        this.board = board;
        this.kind = kind;
        this.settings = settings;
        this.membership = membership;
        this.pinned = pinned;
        this.locked = locked;
        this.removed = removed;
        this.deleted = deleted;
        this.seq = seq;
        this.hash = hash;
        this.time = time;
        this.clock = clock;
    }

    /**
     * Returns the state of a board whose log is empty, nothing exists until its CREATE entry.
     *
     * @param board The board.
     * @param kind The kind (COMMUNITY or PRIVATE).
     * @return The state.
     */
    public static BoardState empty(BoardAddress board, BoardKind kind)
    {
        return new BoardState(board, kind, null, SpaceMembership.EMPTY, Set.of(), Set.of(), Set.of(), false, -1, null, 0, 0);
    }

    /**
     * Returns the state of a personal board before its first entry, it exists implicitly, owned by its account, with
     * the personal settings. Its log starts with the owner's first change, at seq 0, without a CREATE.
     *
     * @param board The board.
     * @return The state.
     */
    public static BoardState personal(BoardAddress board)
    {
        PeerAddress owner = board.ownerIfPersonal();
        return new BoardState(board, BoardKind.PERSONAL, BoardSettings.personal(owner.toString()), SpaceMembership.owned(owner), Set.of(), Set.of(),
                Set.of(), false, -1, null, 0, 0);
    }

    /**
     * Returns this state deciding bans and mutes at a fixed time instead of the current time.
     *
     * @param time The time (ms), 0 for the current time.
     * @return The state.
     */
    public BoardState at(long time)
    {
        return new BoardState(this.board, this.kind, this.settings, this.membership, this.pinned, this.locked, this.removed, this.deleted, this.seq,
                this.hash, this.time, Math.max(0, time));
    }

    /**
     * Replays entries.
     *
     * @param entries The entries, oldest first.
     * @return The resulting state.
     * @throws SocialboxException With SPACE_LOG_INVALID if an entry is not valid.
     */
    public BoardState apply(List<BoardEntry> entries)
    {
        BoardState state = this;
        for(BoardEntry entry : entries)
        {
            state = state.apply(entry);
        }

        return state;
    }

    /**
     * Applies one entry, it must be well formed, signed, chained to the head, not older than the head, and allowed by
     * the board's rules for its actor. The caller separately checks that the signer is a session of the actor (with
     * the actor's account log), and, where it knows the board's items, that an entry acting on an item names that
     * item's real author ({@link BoardRules#checkItemEntry}).
     *
     * @param entry The entry.
     * @return The resulting state.
     * @throws SocialboxException With SPACE_LOG_INVALID if the entry is not valid.
     */
    public BoardState apply(BoardEntry entry)
    {
        if(entry == null || !entry.board().equals(this.board) || !entry.verifySignature())
        {
            throw invalid("The entry is malformed, for another board, or not signed");
        }

        if(entry.seq() != this.seq + 1 || !Arrays.equals(entry.prev(), this.hash == null ? new byte[0] : this.hash))
        {
            throw invalid("The entry does not extend the board's log");
        }

        if(entry.time() < this.time)
        {
            throw invalid("The entry is older than the log's head");
        }

        String refusal = BoardRules.checkEntry(this.at(entry.time()), entry);
        if(refusal != null)
        {
            throw invalid(refusal);
        }

        BoardSettings settings = entry.type() == BoardEntryType.CREATE || entry.type() == BoardEntryType.SETTINGS ? entry.settings() : this.settings;
        SpaceMembership membership = this.membership.apply(entry.type().name(), entry.actor(), entry.target(), entry.role(), entry.permissions(),
                entry.time(), entry.until(), true);
        boolean deleted = this.deleted || entry.type() == BoardEntryType.DELETE;
        Set<String> pinned = new HashSet<>(this.pinned);
        Set<String> locked = new HashSet<>(this.locked);
        Set<String> removed = new HashSet<>(this.removed);
        String item = entry.itemUuid() == null ? null : entry.itemUuid().toString();
        switch(entry.type())
        {
            case REMOVE_ITEM -> removed.add(item);
            case RESTORE_ITEM -> removed.remove(item);
            case PIN -> pinned.add(item);
            case UNPIN -> pinned.remove(item);
            case LOCK -> locked.add(item);
            case UNLOCK -> locked.remove(item);
            default ->
            {
            }
        }

        return new BoardState(this.board, this.kind, settings, membership, Collections.unmodifiableSet(pinned), Collections.unmodifiableSet(locked),
                Collections.unmodifiableSet(removed), deleted, entry.seq(), entry.hash(), entry.time(), this.clock);
    }

    /**
     * Returns an account's role.
     *
     * @param account The account, null for anonymous readers.
     * @return The role.
     */
    @Override
    public SpaceRole roleOf(PeerAddress account)
    {
        return this.membership.roleOf(account, this.now());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isPrivate()
    {
        return this.kind == BoardKind.PRIVATE;
    }

    /**
     * Returns whether the board exists, created, or personal.
     *
     * @return True if it exists.
     */
    public boolean exists()
    {
        return this.settings != null;
    }

    /**
     * Returns whether a post or comment is pinned.
     *
     * @param itemUuid The item.
     * @return True if pinned.
     */
    public boolean isPinned(UUID itemUuid)
    {
        return this.pinned.contains(itemUuid.toString());
    }

    /**
     * Returns whether a post is locked.
     *
     * @param itemUuid The item.
     * @return True if locked.
     */
    public boolean isLocked(UUID itemUuid)
    {
        return this.locked.contains(itemUuid.toString());
    }

    /**
     * Returns whether a post or comment was removed by moderation.
     *
     * @param itemUuid The item.
     * @return True if removed.
     */
    public boolean isRemoved(UUID itemUuid)
    {
        return this.removed.contains(itemUuid.toString());
    }

    /**
     * Returns the board.
     *
     * @return The board.
     */
    public BoardAddress getBoard()
    {
        return this.board;
    }

    /**
     * Returns the kind.
     *
     * @return The kind.
     */
    public BoardKind getKind()
    {
        return this.kind;
    }

    /**
     * Returns the settings.
     *
     * @return The settings, null before the board is created.
     */
    public BoardSettings getSettings()
    {
        return this.settings;
    }

    /**
     * Returns the owner.
     *
     * @return The owner, null before the board is created.
     */
    @Override
    public PeerAddress getOwner()
    {
        return this.membership.owner();
    }

    /**
     * Returns the administrators with their permissions.
     *
     * @return The administrators.
     */
    @Override
    public Map<PeerAddress, Set<SpacePermission>> getAdmins()
    {
        return this.membership.admins();
    }

    /**
     * Returns the members (without the owner and administrators). Always empty on a public or personal board, which
     * nobody joins.
     *
     * @return The members.
     */
    public Set<PeerAddress> getMembers()
    {
        return this.membership.members();
    }

    /**
     * Returns the invited accounts that did not join yet.
     *
     * @return The invited accounts.
     */
    @Override
    public Set<PeerAddress> getInvited()
    {
        return this.membership.invited().keySet();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SpaceInvitation getInvitation(PeerAddress account)
    {
        return account == null ? null : this.membership.invited().get(account);
    }

    /**
     * Returns the bans that hold now.
     *
     * @return The bans by account.
     */
    public Map<PeerAddress, SpaceRestriction> getBans()
    {
        return this.membership.bansAt(this.now());
    }

    /**
     * Returns the mutes that hold now.
     *
     * @return The mutes by account.
     */
    public Map<PeerAddress, SpaceRestriction> getMutes()
    {
        return this.membership.mutesAt(this.now());
    }

    /**
     * Returns who banned an account.
     *
     * @param account The account.
     * @return The owner or administrator that placed the ban, null if the account is not banned (or its ban ended).
     */
    @Override
    public PeerAddress getBannedBy(PeerAddress account)
    {
        return this.membership.bannedBy(account, this.now());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PeerAddress getMutedBy(PeerAddress account)
    {
        return this.membership.mutedBy(account, this.now());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isDeleted()
    {
        return this.deleted;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long now()
    {
        return this.clock > 0 ? this.clock : System.currentTimeMillis();
    }

    /**
     * Returns the seq of the last entry.
     *
     * @return The seq, -1 if the log is empty.
     */
    public long getSeq()
    {
        return this.seq;
    }

    /**
     * Returns the hash of the last entry.
     *
     * @return The hash, null if the log is empty.
     */
    public byte[] getHash()
    {
        return this.hash;
    }

    /**
     * Returns the head of the log, to pin.
     *
     * @return The head, null if the log is empty.
     */
    public AccountLogHead getHead()
    {
        return this.hash == null ? null : new AccountLogHead(this.seq, this.hash);
    }

    /**
     * Builds the error of an invalid entry.
     */
    private static VerificationException invalid(String message)
    {
        return new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, message);
    }
}
