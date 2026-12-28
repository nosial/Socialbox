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

package net.nosial.socialbox.enums.boards;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum BoardEntryType implements NamedEnumInterface
{
    /**
     * A type this implementation does not know; such an entry is refused.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Creates the board, by its first owner, with its first settings; only at seq 0.
     */
    CREATE,

    /**
     * Replaces the board's settings.
     */
    SETTINGS,

    /**
     * Gives an account a role (owner, administrator with permissions, member) or takes it away (visitor).
     */
    ROLE,

    /**
     * Invites an account to join, as a member or (with {@code role} admin and {@code permissions}) as an administrator.
     */
    INVITE,

    /**
     * The actor joins.
     */
    JOIN,

    /**
     * The actor leaves.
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
     * Removes a post or comment by moderation.
     */
    REMOVE_ITEM,

    /**
     * Restores a removed post or comment.
     */
    RESTORE_ITEM,

    /**
     * Pins a post.
     */
    PIN,

    /**
     * Unpins a post.
     */
    UNPIN,

    /**
     * Locks a post. no more comments.
     */
    LOCK,

    /**
     * Unlocks a post.
     */
    UNLOCK,

    /**
     * Records that a private board moved to new secrets (a new epoch), by an owner or administrator.
     */
    REKEY,

    /**
     * The owner hands the board to a member or administrator (target), and stays on as an administrator with every
     * permission. A board has exactly one owner; a personal board cannot be transferred.
     */
    TRANSFER,

    /**
     * An invitation (of target) is withdrawn before it was accepted.
     */
    WITHDRAW,

    /**
     * The invited actor refuses its invitation.
     */
    DECLINE,

    /**
     * Records of a private board were deleted (the ids are the entry's item, concatenated), so members see who purged.
     */
    PURGE,

    /**
     * The owner deletes the board: nothing more is written to it, and its origin removes its content.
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
