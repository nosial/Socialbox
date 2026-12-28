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

package net.nosial.socialbox.enums.notifications;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum NotificationActionType implements NamedEnumInterface
{
    /**
     * An action this implementation does not know; clients do not show it.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Opens what the notification links to.
     */
    OPEN,

    /**
     * Runs a client command a function set defines (such as {@code boards.join}) with the recipient's own keys, after
     * the recipient confirms. Clients ignore commands they do not know.
     */
    CLIENT,

    /**
     * Tells the bot that sent the notification which action the recipient chose, with an {@code inbox.response}
     * message. Hosts never send such actions.
     */
    RESPOND
}
