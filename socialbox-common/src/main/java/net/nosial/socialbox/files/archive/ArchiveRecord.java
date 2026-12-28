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

package net.nosial.socialbox.files.archive;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;

import java.util.List;

public record ArchiveRecord(String key, long seq, String type, long time, boolean deleted, byte[] object, List<BlobReference> blobs)
{
    /**
     * Normalizes the fields.
     */
    public ArchiveRecord
    {
        if(key == null || key.isEmpty() || key.length() > 1024)
        {
            throw new IllegalArgumentException("An archive record has a key of at most 1024 characters");
        }

        type = type == null ? "" : type;
        object = object == null ? new byte[0] : object;
        blobs = blobs == null ? List.of() : List.copyOf(blobs);
    }

    /**
     * Makes a record without blobs.
     *
     * @param key The key.
     * @param seq The sequence number, 0 before it is appended.
     * @param type The type.
     * @param time The time.
     * @param deleted Whether it deletes the key.
     * @param object The object's bytes.
     */
    public ArchiveRecord(String key, long seq, String type, long time, boolean deleted, byte[] object)
    {
        this(key, seq, type, time, deleted, object, List.of());
    }

    /**
     * Makes a record of an object.
     *
     * @param key The key.
     * @param type The type.
     * @param time The time.
     * @param object The object.
     * @return The record.
     */
    public static ArchiveRecord of(String key, String type, long time, Object object)
    {
        return new ArchiveRecord(key, 0, type, time, false, Codec.encode(Encoding.MSGPACK, object));
    }

    /**
     * Makes a deletion.
     *
     * @param key The key.
     * @param type The type.
     * @param time The time of the deleted object, so it is found where the object was.
     * @return The record.
     */
    public static ArchiveRecord deletion(String key, String type, long time)
    {
        return new ArchiveRecord(key, 0, type, time, true, new byte[0]);
    }

    /**
     * Decodes the object.
     *
     * @param type The type.
     * @param <T> The type.
     * @return The object, null for a deletion.
     */
    public <T> T object(Class<T> type)
    {
        return this.deleted ? null : Codec.decode(Encoding.MSGPACK, this.object, type);
    }

    /**
     * Returns this record with the specified sequence number.
     *
     * @param seq The sequence number.
     * @return The record with the specified sequence number.
     */
    ArchiveRecord withSeq(long seq)
    {
        return new ArchiveRecord(this.key, seq, this.type, this.time, this.deleted, this.object, this.blobs);
    }

    /**
     * Returns this record with the specified blob references.
     *
     * @param blobs The blob references.
     * @return The record with the specified blob references.
     */
    ArchiveRecord withBlobs(List<BlobReference> blobs)
    {
        return new ArchiveRecord(this.key, this.seq, this.type, this.time, this.deleted, this.object, blobs);
    }
}
