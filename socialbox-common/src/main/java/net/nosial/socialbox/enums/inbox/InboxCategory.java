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

package net.nosial.socialbox.enums.inbox;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum InboxCategory implements NamedEnumInterface
{
    /**
     * A category this implementation does not know. Servers refuse deliveries of unknown categories.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Regular mail written by a person.
     */
    MESSAGE,

    /**
     * Things shared without a mail body ({@code inbox.share}): files, media, contacts, spaces.
     */
    SHARE,

    /**
     * An invitation, to a private board for example.
     */
    INVITATION,

    /**
     * A notification, from a host or a bot, stacked by its thread.
     */
    NOTIFICATION,

    /**
     * Messages function sets need to keep working; always accepted.
     */
    SYSTEM,

    /**
     * A device alert about something happening now (a mention in a chat). It is never put in the mailbox, only held
     * for the account's devices until one of them dismisses it.
     */
    ALERT

}
