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

package net.nosial.socialbox.enums.spaces;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum SpacePermission implements NamedEnumInterface
{
    /**
     * A permission this implementation does not know; grants nothing.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Post where posting is limited to administrators (a broadcast), under the administrator's own name.
     */
    POST,

    /**
     * Remove and restore others' posts, comments and messages; lock and unlock posts.
     */
    MODERATE,

    /**
     * Ban and unban accounts, mute and unmute them, for good or until a time.
     */
    BAN,

    /**
     * Pin and unpin posts.
     */
    PIN,

    /**
     * Change the board's settings.
     */
    SETTINGS,

    /**
     * Invite and remove members, withdraw invitations, and (on a private board) rekey and purge.
     */
    MEMBERS,

    /**
     * Make members administrators (or invite administrators), and change or demote administrators who do not hold
     * PROMOTE themselves and hold no permission the promoter lacks, granting at most the permissions the promoter holds
     * (never PROMOTE). Only the owner grants it.
     */
    PROMOTE
}
