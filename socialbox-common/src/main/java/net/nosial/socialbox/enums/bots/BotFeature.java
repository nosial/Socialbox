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

package net.nosial.socialbox.enums.bots;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum BotFeature implements NamedEnumInterface
{
    /**
     * A feature of a newer protocol minor.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Sends and receives mail and shares. Grants, notifications and the invitations of other features reach a bot without it.
     */
    INBOX,

    /**
     * Sends notifications (as mail of type notification).
     */
    NOTIFICATIONS,

    /**
     * Opens and answers direct chats.
     */
    DIRECT_CHATS,

    /**
     * Takes part in public group chats it is added to.
     */
    GROUPS,

    /**
     * Takes part in public boards it is added to.
     */
    BOARDS,

    /**
     * Stores and shares files.
     */
    FILES,

    /**
     * Visits other servers with its sessions.
     */
    REMOTE,

    /**
     * May be made an administrator of a space, which is the only way a bot takes part in one.
     */
    ADMIN,

    /**
     * Speaks for identities of other networks (aliases).
     */
    ALIASES,

    /**
     * Takes part in calls and data tunnels (p2p), where it may already write.
     */
    CALLS;
}
