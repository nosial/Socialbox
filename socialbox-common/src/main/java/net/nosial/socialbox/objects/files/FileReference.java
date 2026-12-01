package net.nosial.socialbox.objects.files;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.classes.cryptography.FileCryptography;

import java.util.UUID;

/**
 * Everything needed to fetch and open one file: where it is hosted, its identifier, its key and how it is chunked,
 * with its name and type. References travel only inside sealed, signed content (an inbox attachment, a file share, a
 * chat message, a board post), so only those it is shared with learn the key. Each function set that embeds references
 * states which hosts it allows; the inbox allows only the sender's own domain.
 *
 * @param host The domain of the server hosting the file.
 * @param fileUuid The file.
 * @param key The file key.
 * @param name The file name.
 * @param contentType The media type.
 * @param size The plaintext size.
 * @param chunkSize The plaintext size of every chunk but the last.
 */
public record FileReference(String host, UUID fileUuid, byte[] key, String name, String contentType, long size, int chunkSize)
{
}
