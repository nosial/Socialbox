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
 * One changed record of an account's sync store, as carried by the {@code sync} update stream. The stream only says
 * that a record changed; sessions fetch the record itself to learn what changed.
 *
 * @param recordId The opaque identifier of the record.
 * @param revision The record's revision after the change.
 * @param modseq The record's position in the account's change sequence.
 */
public record SyncChange(byte[] recordId, long revision, long modseq)
{
}
