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

import java.util.Arrays;
import java.util.List;

public enum CleanupScope implements NamedEnumInterface
{
    /**
     * A scope of a newer protocol minor: ignored.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Mail every active device acknowledged storing: the server forgets it (devices keep their copies).
     */
    INBOX,

    /**
     * Direct chat events every active device acknowledged storing, dropped from the relay.
     */
    DIRECT,

    /**
     * Sync tombstones every active device has listed past.
     */
    SYNC,

    /**
     * Orphaned files: uploads nobody continued for an hour, and uploads into public spaces that nothing references.
     */
    FILES;

    /**
     * Returns the scopes a server cleans up, every one but {@link #UNKNOWN}.
     *
     * @return The scopes.
     */
    public static List<CleanupScope> known()
    {
        return Arrays.stream(values()).filter(scope -> scope != UNKNOWN).toList();
    }
}
