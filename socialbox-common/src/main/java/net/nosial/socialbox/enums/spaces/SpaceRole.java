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

public enum SpaceRole implements NamedEnumInterface
{
    /**
     * No role. a reader, and a writer where the space lets everyone write. Unknown roles count as this.
     */
    @JsonEnumDefaultValue
    VISITOR,

    /**
     * The board's one owner. every permission; it hands the board on with transfer, and manages administrators.
     */
    OWNER,

    /**
     * Administers the board with the permissions an owner gave.
     */
    ADMIN,

    /**
     * A member of the board.
     */
    MEMBER,

    /**
     * Banned. may not write.
     */
    BANNED
}
