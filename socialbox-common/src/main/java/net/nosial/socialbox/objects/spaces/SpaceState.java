/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.objects.spaces;

import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.interfaces.SpaceEntryInterface;
import net.nosial.socialbox.interfaces.SpaceSettingsInterface;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public abstract class SpaceState<S extends SpaceSettingsInterface, E extends SpaceEntryInterface, T extends SpaceState<S, E, T>> implements SpaceStateInterface
{
    protected final SpaceAddressInterface space;
    protected final S settings;
    protected final SpaceMembership membership;
    protected final Set<String> pinned;
    protected final Set<String> removed;
    protected final boolean deleted;
    protected final long seq;
    protected final byte[] hash;
    protected final long time;
    protected final long clock;

    /**
     * Creates a space state with the supplied address, settings, membership data, moderation state, and log metadata.
     *
     * @param space The space address.
     * @param settings The space settings, or null if the space has not been created.
     * @param membership The current membership state.
     * @param pinned The UUID text of pinned items.
     * @param removed The UUID text of items removed by moderation.
     * @param deleted True if the space is deleted.
     * @param seq The current log sequence number.
     * @param hash The hash of the last log entry, or null if the log is empty.
     * @param time The fixed time used for time-dependent state, or 0 to use the current time.
     * @param clock The state clock value.
     */
    protected SpaceState(SpaceAddressInterface space, S settings, SpaceMembership membership, Set<String> pinned, Set<String> removed, boolean deleted, long seq, byte[] hash, long time, long clock)
    {
        this.space = space;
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
     * Returns the rules' refusal of an entry.
     *
     * @param at This state at the entry's time.
     * @param entry The entry.
     * @return Why the entry is refused, null if it is allowed.
     */
    protected abstract String check(T at, E entry);

    /**
     * Returns whether the log lists the space's plain members (a public chat keeps them in a roster instead).
     *
     * @return True if the log lists them.
     */
    protected abstract boolean keepsMembers();

    /**
     * Builds the next state.
     *
     * @param entry The entry applied, null when only the clock changes.
     * @return The state.
     */
    protected abstract T next(S settings, SpaceMembership membership, Set<String> pinned, Set<String> removed, boolean deleted, long seq, byte[] hash,
                              long time, long clock, E entry);

    /**
     * Returns this state deciding bans and mutes at a fixed time instead of the current time.
     *
     * @param time The time (ms), 0 for the current time.
     * @return The state.
     */
    public T at(long time)
    {
        return this.next(this.settings, this.membership, this.pinned, this.removed, this.deleted, this.seq, this.hash, this.time, Math.max(0, time), null);
    }

    /**
     * Replays entries.
     *
     * @param entries The entries, oldest first.
     * @return The resulting state.
     * @throws SocialboxException With SPACE_LOG_INVALID if an entry is not valid.
     */
    @SuppressWarnings("unchecked")
    public T apply(List<E> entries)
    {
        T state = (T) this;
        for(E entry : entries)
        {
            state = state.apply(entry);
        }

        return state;
    }

    /**
     * Applies one entry, well formed, signed, chained to the head, not older than it, and allowed by the rules for its
     * actor. The caller checks the signer against the actor's account log, and, where it knows the items, that an
     * entry acting on an item names its real author.
     *
     * @param entry The entry.
     * @return The resulting state.
     * @throws SocialboxException With SPACE_LOG_INVALID if the entry is not valid.
     */
    @SuppressWarnings("unchecked")
    public T apply(E entry)
    {
        if(entry == null || !this.space.equals(entry.space()) || !entry.verifySignature())
        {
            throw invalid("The entry is malformed, for another space, or not signed");
        }

        if(entry.seq() != this.seq + 1 || entry.seq() >= ProtocolConstant.SPACE_LOG_MAX_ENTRIES.getValue() ||
                !Arrays.equals(entry.prev(), this.hash == null ? new byte[0] : this.hash))
        {
            throw invalid("The entry does not extend the space's log");
        }

        if(entry.time() < this.time)
        {
            throw invalid("The entry is older than the log's head");
        }

        String type = ((Enum<?>) entry.type()).name();
        String epochRefusal = this.checkEpoch(type, entry.epochKeys());
        if(epochRefusal != null)
        {
            throw invalid(epochRefusal);
        }

        String refusal = this.check(this.at(entry.time()), entry);
        if(refusal != null)
        {
            throw invalid(refusal);
        }

        S settings = type.equals("CREATE") || type.equals("SETTINGS") ? (S) entry.settings() : this.settings;
        SpaceMembership membership = this.membership.apply(type, entry.actor(), entry.target(), entry.role(), entry.permissions(), entry.time(),
                entry.until(), this.keepsMembers());
        if(entry.epochKeys().length > 0)
        {
            membership = membership.withEpoch(entry.epochKeys(), entry.time());
        }

        Set<String> pinned = new HashSet<>(this.pinned);
        Set<String> removed = new HashSet<>(this.removed);
        String item = entry.itemUuid() == null ? null : entry.itemUuid().toString();
        switch(type)
        {
            case "PIN" -> pinned.add(item);
            case "UNPIN" -> pinned.remove(item);
            case "REMOVE_ITEM", "REMOVE_MESSAGE" -> removed.add(item);
            case "RESTORE_ITEM", "RESTORE_MESSAGE" -> removed.remove(item);
            default ->
            {
            }
        }

        return this.next(settings, membership, Collections.unmodifiableSet(pinned), Collections.unmodifiableSet(removed),
                this.deleted || type.equals("DELETE"), entry.seq(), entry.hash(), entry.time(), this.clock, entry);
    }

    /**
     * Decides an entry's epoch commitment. A private space's CREATE commits to epoch 1 and each REKEY to an epoch past
     * every earlier one, so the log names exactly one set of keys per epoch and members check the secrets they are
     * sent against it. Public spaces have no epochs.
     *
     * @param type The entry's type.
     * @param epochKeys Its commitment, possibly empty.
     * @return Why it is refused, null if allowed.
     */
    private String checkEpoch(String type, byte[] epochKeys)
    {
        boolean commits = type.equals("CREATE") || type.equals("REKEY");
        if(!this.space.isPrivate() || !commits)
        {
            return epochKeys.length == 0 ? null : "Only a private space's create and rekey entries name an epoch's keys";
        }

        long epoch = SpaceCryptography.epochOf(epochKeys);
        if(type.equals("CREATE") ? epoch != 1 : epoch <= this.membership.lastEpoch())
        {
            return "A private space's create names epoch 1, and each rekey a later epoch, with its keys";
        }

        return null;
    }

    /**
     * Returns the commitment the log made to an epoch's keys.
     *
     * @param epoch The epoch.
     * @return The commitment, null if the log names none.
     */
    public byte[] getEpochKeys(long epoch)
    {
        return this.membership.epochs().get(epoch);
    }

    /**
     * Returns when a private space's newest epoch started, by the entry that started it.
     *
     * @return The time (ms), 0 for a public space, or if somebody who held its keys left since, so that a new one is due.
     */
    public long getRekeyed()
    {
        return this.membership.rekeyed();
    }

    @Override
    public SpaceRole roleOf(PeerAddress account)
    {
        return this.membership.roleOf(account, this.now());
    }

    @Override
    public boolean isPrivate()
    {
        return this.space.isPrivate();
    }

    /**
     * Returns whether the space exists.
     *
     * @return True if it exists.
     */
    public boolean exists()
    {
        return this.settings != null;
    }

    /**
     * Returns whether an item is pinned.
     *
     * @param itemUuid The item.
     * @return True if pinned.
     */
    public boolean isPinned(UUID itemUuid)
    {
        return this.pinned.contains(itemUuid.toString());
    }

    /**
     * Returns whether an item was removed by moderation.
     *
     * @param itemUuid The item.
     * @return True if removed.
     */
    public boolean isRemoved(UUID itemUuid)
    {
        return this.removed.contains(itemUuid.toString());
    }

    /**
     * Returns the pinned items, as UUID text.
     *
     * @return The pinned items.
     */
    public Set<String> getPinned()
    {
        return this.pinned;
    }

    /**
     * Returns the settings.
     *
     * @return The settings, null before the space is created.
     */
    public S getSettings()
    {
        return this.settings;
    }

    @Override
    public PeerAddress getOwner()
    {
        return this.membership.owner();
    }

    @Override
    public Map<PeerAddress, Set<SpacePermission>> getAdmins()
    {
        return this.membership.admins();
    }

    @Override
    public Set<PeerAddress> getMembers()
    {
        return this.membership.members();
    }

    @Override
    public Set<PeerAddress> getInvited()
    {
        return this.membership.invited().keySet();
    }

    @Override
    public SpaceInvitation getInvitation(PeerAddress account)
    {
        return account == null ? null : this.membership.invited().get(account);
    }

    /**
     * Returns when an account's current standing (owner, administrator, member or invitation) was given. Whoever
     * holds the address now but was created after that holds an earlier account's standing (core section 5.2).
     *
     * @param account The account.
     * @return The time (ms), null if the log gave it nothing (a visitor, or a personal board's implicit owner).
     */
    public Long getSince(PeerAddress account)
    {
        return account == null ? null : this.membership.since().get(account);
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

    @Override
    public PeerAddress getBannedBy(PeerAddress account)
    {
        return this.membership.bannedBy(account, this.now());
    }

    @Override
    public PeerAddress getMutedBy(PeerAddress account)
    {
        return this.membership.mutedBy(account, this.now());
    }

    @Override
    public boolean isDeleted()
    {
        return this.deleted;
    }

    @Override
    public long now()
    {
        return this.clock > 0 ? this.clock : System.currentTimeMillis();
    }

    @Override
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

    @Override
    public AccountLogHead getHead()
    {
        return this.hash == null ? null : new AccountLogHead(this.seq, this.hash);
    }

    /**
     * Returns how many accounts the log holds, the owner, administrators and members.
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
