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

package net.nosial.socialbox.enums.chats;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum ChatServiceType implements NamedEnumInterface
{
    /**
     * A type this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * The group was created.
     */
    CREATED,

    /**
     * The settings changed. The message says which properties changed and whether the display picture did; if neither,
     * other settings changed.
     */
    SETTINGS_CHANGED,

    /**
     * An account was invited.
     */
    INVITED,

    /**
     * An account joined.
     */
    JOINED,

    /**
     * An account left.
     */
    LEFT,

    /**
     * A moderator removed an account without banning it.
     */
    KICKED,

    /**
     * An account was made an administrator, or its permissions changed.
     */
    PROMOTED,

    /**
     * An administrator was made a plain member.
     */
    DEMOTED,

    /**
     * An account was banned, for good or until a time.
     */
    BANNED,

    /**
     * A ban was lifted.
     */
    UNBANNED,

    /**
     * An account was muted, for good or until a time.
     */
    MUTED,

    /**
     * A mute was lifted.
     */
    UNMUTED,

    /**
     * A message was pinned.
     */
    PINNED,

    /**
     * A message was unpinned.
     */
    UNPINNED,

    /**
     * A moderator removed a message.
     */
    MESSAGE_REMOVED,

    /**
     * A moderator restored a message.
     */
    MESSAGE_RESTORED,

    /**
     * The owner handed the group to another account.
     */
    TRANSFERRED,

    /**
     * The owner deleted the group.
     */
    DELETED
}
