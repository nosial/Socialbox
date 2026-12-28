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

package net.nosial.socialbox.enums.contacts;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * What an entry of an account's relationship lists does. Blocks and unblocks form the block list; revokes
 * form the separate grant revocation list.
 */
public enum RelationshipEntryType implements NamedEnumInterface
{
    /**
     * Blocks the address a tag blinds.
     */
    BLOCK,

    /**
     * Lifts the block of the address a tag blinds.
     */
    UNBLOCK,

    /**
     * Revokes a trust grant.
     */
    REVOKE;

    /**
     * Returns whether the entry belongs to the block list (or else to the revocation list).
     *
     * @return True for block and unblock.
     */
    public boolean isBlockList()
    {
        return this != REVOKE;
    }
}
