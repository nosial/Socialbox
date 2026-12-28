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
 * One write of a {@code syncPut}. The new revision is {@code expected_revision + 1}.
 *
 * @param recordId The opaque identifier of the record.
 * @param expectedRevision The revision the client expects is stored, 0 for a new record.
 * @param generation The root secret generation the value is sealed under.
 * @param value The sealed, padded value, null to delete the record.
 */
public record SyncWrite(byte[] recordId, long expectedRevision, long generation, byte[] value)
{
}
