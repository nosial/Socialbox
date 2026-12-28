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

package net.nosial.socialbox.objects.sync;

/**
 * The plaintext of a sync record, which only the account's sessions see.
 *
 * @param collection The collection, such as {@code core.contacts}.
 * @param name The record's name within the collection; empty for the collection's head record.
 * @param value The value.
 */
public record SyncEntry(String collection, String name, byte[] value)
{
    /**
     * Returns whether this is the head record of its collection.
     *
     * @return True for the head record.
     */
    public boolean isHead()
    {
        return this.name.isEmpty();
    }
}
