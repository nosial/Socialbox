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

package net.nosial.socialbox.enums;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum HotlinkType implements NamedEnumInterface
{
    /**
     * A type of a newer protocol minor; shown as unsupported.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * An account, {@code alice@coffee.com}.
     */
    ACCOUNT,

    /**
     * A board, {@code !technology@coffee.com}.
     */
    BOARD,

    /**
     * A group chat, {@code #lounge@teapot.com}.
     */
    CHAT,

    /**
     * A board's post or comment, or a group chat's message, {@code !technology@coffee.com#<uuid>}.
     */
    ITEM,

    /**
     * A file of an account or of a space's container, {@code alice@coffee.com/<uuid>}.
     */
    FILE
}
