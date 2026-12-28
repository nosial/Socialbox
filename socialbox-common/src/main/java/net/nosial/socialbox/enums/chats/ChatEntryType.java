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

/**
 * The types of a group chat's signed log entries.
 */
public enum ChatEntryType implements NamedEnumInterface
{
    /**
     * A type this implementation does not know; such an entry is refused.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Creates the chat, with its settings; its actor is the owner.
     */
    CREATE,

    /**
     * Changes the settings.
     */
    SETTINGS,

    /**
     * Gives an account a role (administrator with permissions, member, or visitor to remove it).
     */
    ROLE,

    /**
     * The owner hands the chat to a member or administrator and stays on as an administrator.
     */
    TRANSFER,

    /**
     * Invites an account, as a member or (with {@code role} admin and {@code permissions}) as an administrator.
     */
    INVITE,

    /**
     * Withdraws an invitation.
     */
    WITHDRAW,

    /**
     * The invited actor refuses its invitation.
     */
    DECLINE,

    /**
     * The actor joins a private chat, or accepts an invitation as administrator to a public chat (public chats keep
     * their plain members in a roster, not in the log).
     */
    JOIN,

    /**
     * The actor leaves a private chat.
     */
    LEAVE,

    /**
     * Bans an account, for good or until the entry's {@code until}.
     */
    BAN,

    /**
     * Lifts a ban.
     */
    UNBAN,

    /**
     * Pins a message.
     */
    PIN,

    /**
     * Unpins a message.
     */
    UNPIN,

    /**
     * A moderator removes a message.
     */
    REMOVE_MESSAGE,

    /**
     * A moderator restores a removed message.
     */
    RESTORE_MESSAGE,

    /**
     * Records that a private chat moved to new secrets.
     */
    REKEY,

    /**
     * Records that sealed records of a private chat were deleted.
     */
    PURGE,

    /**
     * The owner deletes the chat, nothing more is written to it, and its origin removes its content.
     */
    DELETE,

    /**
     * Mutes an account (it reads but writes nothing), for good or until the entry's {@code until}.
     */
    MUTE,

    /**
     * Lifts a mute.
     */
    UNMUTE
}
