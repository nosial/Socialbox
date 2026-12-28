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

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.shareables.MediaInfo;

import java.util.List;
import java.util.UUID;

/**
 * One of the user's files, as the account's sessions keep it in the sealed {@code files.entries} collection (one
 * record per file, named {@code host/file_uuid}). Names, folders, media details, the trash and stars live only here;
 * the server sees an opaque record.
 *
 * @param reference The file.
 * @param folderUuid The folder holding it, null for the top.
 * @param media How to render it as media, null for a plain file.
 * @param trashed When it was moved to the trash (ms), null if it is not in the trash. Emptying the trash deletes it.
 * @param starred Whether the user starred it.
 * @param created When it was added (ms).
 * @param modified When it was last renamed, moved, trashed or restored (ms).
 * @param refused The peers whose access was taken back, who are not granted it again by asking for the file.
 */
public record FileEntry(FileReference reference, UUID folderUuid, MediaInfo media, Long trashed, boolean starred, long created, long modified,
                        List<PeerAddress> refused)
{
    public FileEntry
    {
        refused = refused == null ? List.of() : List.copyOf(refused);
    }

    /**
     * An entry of a newly added plain file.
     *
     * @param reference The file.
     * @param folderUuid The folder, null for the top.
     * @param now The time (ms).
     * @return The entry.
     */
    public static FileEntry of(FileReference reference, UUID folderUuid, long now)
    {
        return new FileEntry(reference, folderUuid, null, null, false, now, now, List.of());
    }

    /**
     * Returns whether the file is in the trash.
     *
     * @return True if trashed.
     */
    public boolean isTrashed()
    {
        return this.trashed != null;
    }
}
