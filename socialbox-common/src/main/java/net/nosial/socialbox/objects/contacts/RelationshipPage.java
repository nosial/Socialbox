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

package net.nosial.socialbox.objects.contacts;

import java.util.List;

/**
 * A page of an account's own block list or grant revocation list, as only the account may read it.
 *
 * @param salt The key the account's server blinds blocked addresses with, for the block list; null for revocations.
 * @param entries The entries after the requested position, oldest first.
 * @param more Whether more follow.
 */
public record RelationshipPage(byte[] salt, List<RelationshipEntry> entries, boolean more)
{
    /**
     * Normalizes the list.
     */
    public RelationshipPage
    {
        entries = entries == null ? List.of() : List.copyOf(entries);
    }
}
