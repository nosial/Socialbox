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

import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.Set;

/**
 * A pending invitation to a space, as its log recorded it: who invited, and the role the invitee gets by accepting
 * (a member, or an administrator with permissions the inviter could grant).
 *
 * @param by The inviting account.
 * @param role {@link SpaceRole#MEMBER} or {@link SpaceRole#ADMIN}.
 * @param permissions The administrator permissions, empty for a member.
 */
public record SpaceInvitation(PeerAddress by, SpaceRole role, Set<SpacePermission> permissions)
{
    /**
     * Normalizes the permissions.
     */
    public SpaceInvitation
    {
        permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
    }

    /**
     * Returns whether the invitation makes the invitee an administrator.
     *
     * @return True for an administrator invitation.
     */
    public boolean isAdmin()
    {
        return this.role == SpaceRole.ADMIN;
    }
}
