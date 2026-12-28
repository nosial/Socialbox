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

public enum ChatMessageType implements NamedEnumInterface
{
    /**
     * A type this implementation does not know; such a message is ignored.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * A new message, with content.
     */
    MESSAGE,

    /**
     * Replaces the content of the author's own message (the target).
     */
    EDIT,

    /**
     * Deletes the author's own message (the target) for everyone.
     */
    DELETE,

    /**
     * Sets (or, with an empty reaction, withdraws) the author's reaction to a message (the target).
     */
    REACTION,

    /**
     * Marks every message up to the target as read by the author (direct chats only).
     */
    READ,

    /**
     * Accepts a direct chat invitation: the chat starts.
     */
    JOIN,

    /**
     * Moves a direct chat to a new key, carried in the content (direct chats only).
     */
    REKEY,

    /**
     * Records a direct call once it ended, carried in the content (direct chats only).
     */
    CALL
}
