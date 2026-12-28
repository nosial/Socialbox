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
 * A record of an account's sync store as the server holds it. The server sees only the opaque identifier, the
 * revision, the generation the value was sealed under, the padded size and the record's position in the change
 * sequence; the value is sealed by the account's sessions.
 *
 * @param recordId The opaque identifier, {@code MAC(index_key, collection || name)}.
 * @param revision The revision, starting at 1 and increasing by one per write.
 * @param generation The root secret generation the value is sealed under.
 * @param value The sealed, padded value, null for a deleted record (tombstone).
 * @param modseq The record's position in the account's change sequence.
 */
public record SyncRecord(byte[] recordId, long revision, long generation, byte[] value, long modseq)
{
    /**
     * Returns whether the record was deleted.
     *
     * @return True for a tombstone.
     */
    public boolean isDeleted()
    {
        return this.value == null;
    }
}
