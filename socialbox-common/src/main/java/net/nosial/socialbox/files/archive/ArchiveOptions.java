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

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.interfaces.FileKey;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * How an archive is written.
 *
 * @param archiveUuid The archive's identity, shared by its parts; null for a new one.
 * @param type What the archive holds (a stream, a space); sealed, never in the clear.
 * @param locks The locks new parts get (any one opens them); empty for an archive in the clear.
 * @param compress Whether blocks are compressed (zlib).
 * @param blockSize How many bytes of records a block holds before it is written.
 * @param partMaxBytes How large a part grows before the next one starts.
 * @param checkpointEvery After how many blocks a checkpoint (the index of the blocks since the last one) is written.
 * @param properties More of the archive's own description; sealed with it.
 */
public record ArchiveOptions(UUID archiveUuid, String type, List<FileKey> locks, boolean compress, int blockSize, long partMaxBytes, int checkpointEvery, Map<String, Object> properties)
{
    public static final int DEFAULT_BLOCK_SIZE = 1024 * 1024;
    public static final long DEFAULT_PART_SIZE = 2L * 1024 * 1024 * 1024;
    public static final int DEFAULT_CHECKPOINT_EVERY = 64;

    public ArchiveOptions
    {
        archiveUuid = archiveUuid == null ? Uuids.generate() : archiveUuid;
        type = type == null ? "" : type;
        locks = locks == null ? List.of() : List.copyOf(locks);
        blockSize = Math.clamp(blockSize, 4 * 1024, 64 * 1024 * 1024);
        partMaxBytes = Math.max(1024L * 1024, partMaxBytes);
        checkpointEvery = Math.clamp(checkpointEvery, 1, 4096);
        properties = properties == null ? Map.of() : Map.copyOf(properties);
    }

    /**
     * The default options.
     *
     * @param type What the archive holds.
     * @param locks The locks.
     * @return The options.
     */
    public static ArchiveOptions of(String type, List<FileKey> locks)
    {
        return new ArchiveOptions(null, type, locks, true, DEFAULT_BLOCK_SIZE, DEFAULT_PART_SIZE, DEFAULT_CHECKPOINT_EVERY, Map.of());
    }

    /**
     * Returns these options with another part size.
     *
     * @param partMaxBytes The part size.
     * @return The options.
     */
    public ArchiveOptions withPartSize(long partMaxBytes)
    {
        return new ArchiveOptions(this.archiveUuid, this.type, this.locks, this.compress, this.blockSize, partMaxBytes, this.checkpointEvery, this.properties);
    }

    /**
     * Returns these options with another block size.
     *
     * @param blockSize The block size.
     * @return The options.
     */
    public ArchiveOptions withBlockSize(int blockSize)
    {
        return new ArchiveOptions(this.archiveUuid, this.type, this.locks, this.compress, blockSize, this.partMaxBytes, this.checkpointEvery, this.properties);
    }

    /**
     * Returns these options with other locks.
     *
     * @param locks The locks.
     * @return The options.
     */
    public ArchiveOptions withLocks(List<FileKey> locks)
    {
        return new ArchiveOptions(this.archiveUuid, this.type, locks, this.compress, this.blockSize, this.partMaxBytes, this.checkpointEvery, this.properties);
    }

    /**
     * Returns these options with another checkpoint interval.
     *
     * @param checkpointEvery The number of blocks between checkpoints.
     * @return The options.
     */
    public ArchiveOptions withCheckpointEvery(int checkpointEvery)
    {
        return new ArchiveOptions(this.archiveUuid, this.type, this.locks, this.compress, this.blockSize, this.partMaxBytes, checkpointEvery, this.properties);
    }
}
