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
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.Set;

/**
 * Who is who in a space, as its log says. It holds the owner, the administrators and their permissions, the members a
 * log keeps, the pending invitations, and the bans and mutes. Boards and chats replay their membership entries
 * ({@code create}, {@code role}, {@code transfer}, {@code invite}, {@code withdraw}, {@code decline}, {@code join},
 * {@code leave}, {@code ban}, {@code unban}, {@code mute}, {@code unmute}) the same way, here; whether an entry is
 * allowed is decided before, by their rules. Immutable.
 *
 * @param owner The owner, null before the space is created.
 * @param admins The administrators and their permissions.
 * @param members The members the log keeps (a private space's; public spaces keep none in the log).
 * @param invited The pending invitations.
 * @param banned The bans, including ones that have ended (callers ask with a time).
 * @param muted The mutes, including ones that have ended.
 * @param epochs The epoch commitments of a private space's CREATE and REKEY entries, by epoch.
 * @param since When each account's current standing (owner, administrator, member or invitation) was given (ms). An
 *              account whose account was created later than that holds an earlier account's standing which does not apply to it.
 * @param rekeyed When the newest epoch started (ms), 0 for a public space or once an account that held its keys left.
 */
public record SpaceMembership(PeerAddress owner, Map<PeerAddress, Set<SpacePermission>> admins, Set<PeerAddress> members,
                              Map<PeerAddress, SpaceInvitation> invited, Map<PeerAddress, SpaceRestriction> banned, Map<PeerAddress, SpaceRestriction> muted,
                              NavigableMap<Long, byte[]> epochs, Map<PeerAddress, Long> since, long rekeyed)
{
    public static final SpaceMembership EMPTY = owned(null);

    /**
     * Returns the membership of a space owned by an account and nobody else (a personal board before its first entry).
     *
     * @param owner The owner, may be null.
     * @return The membership.
     */
    public static SpaceMembership owned(PeerAddress owner)
    {
        return new SpaceMembership(owner, Map.of(), Set.of(), Map.of(), Map.of(), Map.of(), Collections.emptyNavigableMap(), Map.of(), 0);
    }

    /**
     * Applies one membership entry, already allowed by the space's rules. Bans and mutes that ended by the entry's time
     * are gone for good after it. Entries that are not about membership change nothing.
     *
     * @param type The entry's type ({@code CREATE}, {@code ROLE}, ...), as its enum constant's name.
     * @param actor The account that wrote the entry.
     * @param target The account it acts on, may be null.
     * @param role The role it names, may be null.
     * @param permissions The administrator permissions it names, may be empty.
     * @param time The entry's time (ms).
     * @param until When a ban or mute it places ends (ms), 0 for never.
     * @param keepsMembers Whether the log keeps the space's plain members (private spaces; public chats keep them in a
     *                     roster instead).
     * @return The membership after the entry.
     */
    public SpaceMembership apply(String type, PeerAddress actor, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, long time, long until, boolean keepsMembers)
    {
        PeerAddress owner = this.owner;
        Map<PeerAddress, Set<SpacePermission>> admins = new HashMap<>(this.admins);
        Set<PeerAddress> members = new HashSet<>(this.members);
        Map<PeerAddress, SpaceInvitation> invited = new HashMap<>(this.invited);
        Map<PeerAddress, SpaceRestriction> banned = new HashMap<>(this.banned);
        Map<PeerAddress, SpaceRestriction> muted = new HashMap<>(this.muted);
        Map<PeerAddress, Long> since = new HashMap<>(this.since);
        banned.values().removeIf(restriction -> !restriction.holdsAt(time));
        muted.values().removeIf(restriction -> !restriction.holdsAt(time));
        switch(type)
        {
            case "CREATE" ->
            {
                owner = actor;
                since.put(actor, time);
            }
            case "ROLE" ->
            {
                admins.remove(target);
                members.remove(target);
                invited.remove(target);
                since.remove(target);
                if(role == SpaceRole.ADMIN)
                {
                    admins.put(target, permissions(permissions));
                    since.put(target, time);
                }
                else if(role == SpaceRole.MEMBER && keepsMembers)
                {
                    members.add(target);
                    since.put(target, time);
                }
            }
            case "TRANSFER" ->
            {
                admins.remove(target);
                members.remove(target);
                admins.put(owner, Collections.unmodifiableSet(EnumSet.complementOf(EnumSet.of(SpacePermission.UNKNOWN))));
                owner = target;
                since.put(target, time);
            }
            case "INVITE" ->
            {
                invited.put(target, new SpaceInvitation(actor, role == SpaceRole.ADMIN ? SpaceRole.ADMIN : SpaceRole.MEMBER,
                        role == SpaceRole.ADMIN ? permissions(permissions) : Set.of()));
                since.put(target, time);
            }
            case "WITHDRAW" ->
            {
                invited.remove(target);
                since.remove(target);
            }
            case "DECLINE" ->
            {
                invited.remove(actor);
                since.remove(actor);
            }
            case "JOIN" ->
            {
                SpaceInvitation invitation = invited.remove(actor);
                since.put(actor, time);
                if(invitation != null && invitation.isAdmin())
                {
                    admins.put(actor, permissions(List.copyOf(invitation.permissions())));
                }
                else if(keepsMembers)
                {
                    members.add(actor);
                }
                else
                {
                    since.remove(actor);
                }
            }
            case "LEAVE" ->
            {
                admins.remove(actor);
                members.remove(actor);
                since.remove(actor);
            }
            case "BAN" ->
            {
                admins.remove(target);
                members.remove(target);
                invited.remove(target);
                muted.remove(target);
                since.remove(target);
                banned.put(target, new SpaceRestriction(actor, time, until));
            }
            case "UNBAN" -> banned.remove(target);
            case "MUTE" -> muted.put(target, new SpaceRestriction(actor, time, until));
            case "UNMUTE" -> muted.remove(target);
            default ->
            {
            }
        }

        long rekeyed = type.equals("LEAVE") || type.equals("DECLINE") ? 0 : this.rekeyed;
        return new SpaceMembership(owner, Collections.unmodifiableMap(admins), Collections.unmodifiableSet(members), Collections.unmodifiableMap(invited),
                Collections.unmodifiableMap(banned), Collections.unmodifiableMap(muted), this.epochs, Collections.unmodifiableMap(since), rekeyed);
    }

    /**
     * Returns this membership with the commitment of the epoch a private space's CREATE or REKEY entry starts.
     *
     * @param epochKeys The commitment.
     * @param time The entry's time (ms).
     * @return The membership.
     */
    public SpaceMembership withEpoch(byte[] epochKeys, long time)
    {
        TreeMap<Long, byte[]> next = new TreeMap<>(this.epochs);
        next.put(SpaceCryptography.epochOf(epochKeys), epochKeys);
        return new SpaceMembership(this.owner, this.admins, this.members, this.invited, this.banned, this.muted, Collections.unmodifiableNavigableMap(next), this.since, time);
    }

    /**
     * Returns the newest epoch the log committed to, 0 before any.
     *
     * @return The epoch.
     */
    public long lastEpoch()
    {
        return this.epochs.isEmpty() ? 0 : this.epochs.lastKey();
    }

    /**
     * Returns an account's role at a time.
     *
     * @param account The account, null for anonymous readers.
     * @param now The time bans are decided at (ms).
     * @return The role.
     */
    public SpaceRole roleOf(PeerAddress account, long now)
    {
        if(account == null)
        {
            return SpaceRole.VISITOR;
        }

        if(account.equals(this.owner))
        {
            return SpaceRole.OWNER;
        }

        if(this.bannedBy(account, now) != null)
        {
            return SpaceRole.BANNED;
        }

        if(this.admins.containsKey(account))
        {
            return SpaceRole.ADMIN;
        }

        return this.members.contains(account) ? SpaceRole.MEMBER : SpaceRole.VISITOR;
    }

    /**
     * Returns who banned an account, while the ban holds.
     *
     * @param account The account.
     * @param now The time (ms).
     * @return The account that placed the ban, or null.
     */
    public PeerAddress bannedBy(PeerAddress account, long now)
    {
        SpaceRestriction ban = account == null ? null : this.banned.get(account);
        return ban != null && ban.holdsAt(now) ? ban.by() : null;
    }

    /**
     * Returns who muted an account, while the mute holds.
     *
     * @param account The account.
     * @param now The time (ms).
     * @return The account that placed the mute, or null.
     */
    public PeerAddress mutedBy(PeerAddress account, long now)
    {
        SpaceRestriction mute = account == null ? null : this.muted.get(account);
        return mute != null && mute.holdsAt(now) ? mute.by() : null;
    }

    /**
     * Returns the bans that hold at a time.
     *
     * @param now The time (ms).
     * @return The bans.
     */
    public Map<PeerAddress, SpaceRestriction> bansAt(long now)
    {
        return SpaceRestriction.holding(this.banned, now);
    }

    /**
     * Returns the mutes that hold at a time.
     *
     * @param now The time (ms).
     * @return The mutes.
     */
    public Map<PeerAddress, SpaceRestriction> mutesAt(long now)
    {
        return SpaceRestriction.holding(this.muted, now);
    }

    /**
     * Returns how many accounts the log names as owner, administrators and members.
     *
     * @return The count.
     */
    public int size()
    {
        return (this.owner == null ? 0 : 1) + this.admins.size() + this.members.size();
    }

    /**
     * Normalizes administrator permissions, dropping unknown ones.
     *
     * @param permissions The permissions.
     * @return The set.
     */
    public static Set<SpacePermission> permissions(List<SpacePermission> permissions)
    {
        Set<SpacePermission> set = permissions == null || permissions.isEmpty() ? EnumSet.noneOf(SpacePermission.class) : EnumSet.copyOf(permissions);
        set.remove(SpacePermission.UNKNOWN);
        return Collections.unmodifiableSet(set);
    }
}
