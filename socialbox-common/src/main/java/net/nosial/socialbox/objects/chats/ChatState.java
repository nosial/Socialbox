package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.spaces.SpaceMembership;
import net.nosial.socialbox.objects.spaces.SpaceInvitation;
import net.nosial.socialbox.objects.spaces.SpaceRestriction;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A group chat as its log describes it: its one owner, administrators with their permissions, invitations (with the
 * role they offer), bans and mutes (who placed them, until when), settings, pinned and removed messages, whether the
 * owner deleted it, and for a private chat its members. A public chat's members are its origin's roster, not log
 * entries. It is built by replaying the log with {@link #apply(ChatEntry)}, which refuses any entry that does not
 * extend the log or that {@link ChatRules} does not allow, so the origin, every reader of a public chat and every
 * member of a private chat compute the same state. States are immutable.
 * <p>
 * Bans and mutes may end. While the log is replayed each entry is checked at its own signed time; otherwise a state
 * answers for the current time, or for the time {@link #at(long)} fixes (a message's time, when members replay a
 * private chat's messages).
 */
public final class ChatState implements SpaceStateInterface
{
    private final ChatAddress chat;
    private final ChatSettings settings;
    private final SpaceMembership membership;
    private final Set<String> pinned;
    private final Set<String> removed;
    private final boolean deleted;
    private final long seq;
    private final byte[] hash;
    private final long time;
    private final long clock;

    private ChatState(ChatAddress chat, ChatSettings settings, SpaceMembership membership, Set<String> pinned, Set<String> removed, boolean deleted,
                      long seq, byte[] hash, long time, long clock)
    {
        this.chat = chat;
        this.settings = settings;
        this.membership = membership;
        this.pinned = pinned;
        this.removed = removed;
        this.deleted = deleted;
        this.seq = seq;
        this.hash = hash;
        this.time = time;
        this.clock = clock;
    }

    /**
     * Returns the state of a chat whose log is empty, nothing exists until its CREATE entry.
     *
     * @param chat The chat.
     * @return The state.
     */
    public static ChatState empty(ChatAddress chat)
    {
        return new ChatState(chat, null, SpaceMembership.EMPTY, Set.of(), Set.of(), false, -1, null, 0, 0);
    }

    /**
     * Returns this state deciding bans and mutes at a fixed time instead of the current time.
     *
     * @param time The time (ms), 0 for the current time.
     * @return The state.
     */
    public ChatState at(long time)
    {
        return new ChatState(this.chat, this.settings, this.membership, this.pinned, this.removed, this.deleted, this.seq, this.hash, this.time,
                Math.max(0, time));
    }

    /**
     * Replays entries.
     *
     * @param entries The entries, oldest first.
     * @return The resulting state.
     * @throws SocialboxException With SPACE_LOG_INVALID if an entry is not valid.
     */
    public ChatState apply(List<ChatEntry> entries)
    {
        ChatState state = this;
        for(ChatEntry entry : entries)
        {
            state = state.apply(entry);
        }

        return state;
    }

    /**
     * Applies one entry, well formed, signed, chained to the head, not older than it, and allowed by the rules for its
     * actor. The caller checks the signer against the actor's account log, and, where it knows the messages, that an
     * entry acting on a message names its real author ({@link ChatRules#checkMessageEntry}).
     *
     * @param entry The entry.
     * @return The resulting state.
     * @throws SocialboxException With SPACE_LOG_INVALID if the entry is not valid.
     */
    public ChatState apply(ChatEntry entry)
    {
        if(entry == null || !entry.chat().equals(this.chat) || !entry.verifySignature())
        {
            throw invalid("The entry is malformed, for another chat, or not signed");
        }

        if(entry.seq() != this.seq + 1 || !Arrays.equals(entry.prev(), this.hash == null ? new byte[0] : this.hash))
        {
            throw invalid("The entry does not extend the chat's log");
        }

        if(entry.time() < this.time)
        {
            throw invalid("The entry is older than the log's head");
        }

        String refusal = ChatRules.checkEntry(this.at(entry.time()), entry);
        if(refusal != null)
        {
            throw invalid(refusal);
        }

        ChatSettings settings = entry.type() == ChatEntryType.CREATE || entry.type() == ChatEntryType.SETTINGS ? entry.settings() : this.settings;
        // Who is who changes as on every space; a public chat's plain members are its roster, not its log
        SpaceMembership membership = this.membership.apply(entry.type().name(), entry.actor(), entry.target(), entry.role(), entry.permissions(),
                entry.time(), entry.until(), this.isPrivate());
        Set<String> pinned = new HashSet<>(this.pinned);
        Set<String> removed = new HashSet<>(this.removed);
        boolean deleted = this.deleted || entry.type() == ChatEntryType.DELETE;
        String message = entry.messageUuid() == null ? null : entry.messageUuid().toString();
        switch(entry.type())
        {
            case PIN -> pinned.add(message);
            case UNPIN -> pinned.remove(message);
            case REMOVE_MESSAGE -> removed.add(message);
            case RESTORE_MESSAGE -> removed.remove(message);
            default ->
            {
            }
        }

        return new ChatState(this.chat, settings, membership, Collections.unmodifiableSet(pinned), Collections.unmodifiableSet(removed), deleted,
                entry.seq(), entry.hash(), entry.time(), this.clock);
    }

    /**
     * {@inheritDoc}
     * <p>
     * A public chat's plain members are its roster, which the log does not hold, they count as visitors here, and
     * {@link ChatRules} takes their membership as an argument.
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
        return this.chat.isPrivate();
    }

    /**
     * Returns whether the chat exists, created.
     *
     * @return True if it exists.
     */
    public boolean exists()
    {
        return this.settings != null;
    }

    /**
     * Returns whether a message is pinned.
     *
     * @param messageUuid The message.
     * @return True if pinned.
     */
    public boolean isPinned(UUID messageUuid)
    {
        return this.pinned.contains(messageUuid.toString());
    }

    /**
     * Returns whether a message was removed by moderation.
     *
     * @param messageUuid The message.
     * @return True if removed.
     */
    public boolean isRemoved(UUID messageUuid)
    {
        return this.removed.contains(messageUuid.toString());
    }

    /**
     * Returns the chat.
     *
     * @return The chat.
     */
    public ChatAddress getChat()
    {
        return this.chat;
    }

    /**
     * Returns the settings.
     *
     * @return The settings, null before the chat is created.
     */
    public ChatSettings getSettings()
    {
        return this.settings;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PeerAddress getOwner()
    {
        return this.membership.owner();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Map<PeerAddress, Set<SpacePermission>> getAdmins()
    {
        return this.membership.admins();
    }

    /**
     * Returns the members of a private chat (without the owner and administrators); empty for a public chat.
     *
     * @return The members.
     */
    public Set<PeerAddress> getMembers()
    {
        return this.membership.members();
    }

    /**
     * {@inheritDoc}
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
     * {@inheritDoc}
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
     * Returns the pinned messages, as UUID text.
     *
     * @return The pinned messages.
     */
    public Set<String> getPinned()
    {
        return this.pinned;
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
     * Returns how many accounts a private chat holds, the owner, administrators and members.
     *
     * @return The count.
     */
    public int size()
    {
        return this.membership.size();
    }

    /**
     * Builds the error of an invalid entry.
     */
    private static VerificationException invalid(String message)
    {
        return new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, message);
    }
}
