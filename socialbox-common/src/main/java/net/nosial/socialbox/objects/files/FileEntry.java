package net.nosial.socialbox.objects.files;

import net.nosial.socialbox.objects.shareables.MediaInfo;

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
 */
public record FileEntry(FileReference reference, UUID folderUuid, MediaInfo media, Long trashed, boolean starred, long created, long modified)
{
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
        return new FileEntry(reference, folderUuid, null, null, false, now, now);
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
