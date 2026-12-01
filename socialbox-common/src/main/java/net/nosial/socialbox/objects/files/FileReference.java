package net.nosial.socialbox.objects.files;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.classes.cryptography.FileCryptography;

import java.util.Arrays;
import java.util.Objects;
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
    /**
     * The longest name and content type a reference carries.
     */
    public static final int MAX_NAME_LENGTH = 255;

    /**
     * Returns whether the reference is well formed: every field present, a key of the right length, a size that is
     * not negative and a positive power of two for the chunk size.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.host != null && !this.host.isBlank() && this.host.length() <= 253 && this.fileUuid != null && this.key != null &&
                this.key.length == FileCryptography.KEY_LENGTH && this.name != null && this.name.length() <= MAX_NAME_LENGTH && this.contentType != null &&
                this.contentType.length() <= MAX_NAME_LENGTH && this.size >= 0 && this.chunkSize > 0 && Integer.bitCount(this.chunkSize) == 1;
    }

    /**
     * Writes the reference's canonical bytes, for signed objects that carry it:
     * {@code str(host) || uuid(file_uuid) || lp(key) || str(name) || str(content_type) || int(size) || int(chunk_size)}.
     *
     * @param writer The writer.
     * @return The writer.
     */
    public LpWriter writeTo(LpWriter writer)
    {
        return writer.str(this.host).uuid(this.fileUuid).lp(this.key).str(this.name).str(this.contentType).integer(this.size).integer(this.chunkSize);
    }

    /**
     * Writes an optional reference: {@code bool(present)} followed by the reference when present.
     *
     * @param writer The writer.
     * @param reference The reference, may be null.
     * @return The writer.
     */
    public static LpWriter writeOptional(LpWriter writer, FileReference reference)
    {
        writer.bool(reference != null);
        return reference == null ? writer : reference.writeTo(writer);
    }

    /**
     * Compares two references by value (records compare arrays by identity).
     *
     * @param a The first, may be null.
     * @param b The second, may be null.
     * @return True if both are null or carry the same values.
     */
    public static boolean same(FileReference a, FileReference b)
    {
        if(a == null || b == null)
        {
            return a == b;
        }

        return Objects.equals(a.host, b.host) && Objects.equals(a.fileUuid, b.fileUuid) && Arrays.equals(a.key, b.key) &&
                Objects.equals(a.name, b.name) && Objects.equals(a.contentType, b.contentType) && a.size == b.size &&
                a.chunkSize == b.chunkSize;
    }
}
