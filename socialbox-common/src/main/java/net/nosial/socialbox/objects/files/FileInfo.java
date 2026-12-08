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
 * @param published Whether the owner published the file (a display picture, core section 12.1), so anyone may read it.
 * @param items For {@code filesGetInfo} on a file of a public space's container, the posts, comments or messages that
 *              reference it (their references hold its key); null otherwise.
 */
public record FileInfo(UUID fileUuid, PeerAddress owner, String container, int chunkSize, long chunkCount, int finalSize, long sealedSize, FileStatus status, long created, long completed, boolean published, List<UUID> items)
{
    /**
     * Returns the information with the items that reference the file.
     *
     * @param items The items.
     * @return The information.
     */
    public FileInfo withItems(List<UUID> items)
    {
        return new FileInfo(this.fileUuid, this.owner, this.container, this.chunkSize, this.chunkCount, this.finalSize, this.sealedSize, this.status, this.created, this.completed, this.published, items);
    }
}
