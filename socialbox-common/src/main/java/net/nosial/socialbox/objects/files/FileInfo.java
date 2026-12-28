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

package net.nosial.socialbox.objects.files;

import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;
import java.util.UUID;

/**
 * What a server knows of a file it hosts, which is its owner, where it belongs, its sealed shape and its state. It
 * never knows a name, type, folder or key.
 *
 * @param fileUuid The file.
 * @param owner The account that uploaded it.
 * @param container The function set container it belongs to (e.g. a board), null for the owner's own files.
 * @param chunkSize The plaintext size of every chunk but the last.
 * @param chunkCount The number of chunks.
 * @param finalSize The sealed size of the last chunk.
 * @param sealedSize The sealed size of the whole file.
 * @param status The state.
 * @param created When the upload started (ms).
 * @param completed When the upload completed (ms), 0 if not yet.
 * @param items For {@code filesGetInfo} on a file of a public space's container, the posts, comments or messages that
 *              reference it (their references hold its key); null otherwise.
 */
public record FileInfo(UUID fileUuid, PeerAddress owner, String container, int chunkSize, long chunkCount, int finalSize, long sealedSize, FileStatus status, long created, long completed, List<UUID> items)
{
    /**
     * Returns the information with the items that reference the file.
     *
     * @param items The items.
     * @return The information.
     */
    public FileInfo withItems(List<UUID> items)
    {
        return new FileInfo(this.fileUuid, this.owner, this.container, this.chunkSize, this.chunkCount, this.finalSize, this.sealedSize, this.status, this.created, this.completed, items);
    }
}
