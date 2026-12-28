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

package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.spaces.SpaceInvitation;

import java.util.Map;
import java.util.Set;

public interface SpaceStateInterface
{
    /**
     * Returns an account's role.
     *
     * @param account The account, null for anonymous readers.
     * @return The role.
     */
    SpaceRole roleOf(PeerAddress account);

    /**
     * Returns the owner.
     *
     * @return The owner, null before the space is created.
     */
    PeerAddress getOwner();

    /**
     * Returns the administrators with their permissions.
     *
     * @return The administrators.
     */
    Map<PeerAddress, Set<SpacePermission>> getAdmins();

    /**
     * Returns the invited accounts that did not join yet.
     *
     * @return The invited accounts.
     */
    Set<PeerAddress> getInvited();

    /**
     * Returns a pending invitation.
     *
     * @param account The invited account.
     * @return The invitation, null if the account is not invited.
     */
    SpaceInvitation getInvitation(PeerAddress account);

    /**
     * Returns who banned an account.
     *
     * @param account The account.
     * @return The owner or administrator that placed the ban, null if the account is not banned (or its ban ended).
     */
    PeerAddress getBannedBy(PeerAddress account);

    /**
     * Returns who muted an account.
     *
     * @param account The account.
     * @return The owner or administrator that placed the mute, null if the account is not muted (or its mute ended).
     */
    PeerAddress getMutedBy(PeerAddress account);

    /**
     * Returns whether the owner deleted the space, nothing more is written to it.
     *
     * @return True if deleted.
     */
    boolean isDeleted();

    /**
     * Returns the time bans and mutes are decided at.
     *
     * @return The time (ms).
     */
    long now();

    /**
     * Returns whether the space is private (end-to-end encrypted), where every member is a semi-administrator.
     *
     * @return True if private.
     */
    boolean isPrivate();

    /**
     * Returns the members the log lists (without the owner and administrators).
     *
     * @return The members.
     */
    Set<PeerAddress> getMembers();

    /**
     * Returns how many accounts the log holds, the owner, administrators and members.
     *
     * @return The count.
     */
    int size();

    /**
     * Returns the seq of the last entry.
     *
     * @return The seq, -1 if the log is empty.
     */
    long getSeq();

    /**
     * Returns the head of the log, to pin.
     *
     * @return The head, null if the log is empty.
     */
    AccountLogHead getHead();
}
