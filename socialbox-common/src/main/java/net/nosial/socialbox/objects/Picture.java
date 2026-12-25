package net.nosial.socialbox.objects;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.ProtocolConstant;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/**
 * The display picture of an account, a bot, a space or a server. It is not a file. The server of whoever shows it keeps
 * one picture per subject and hands its bytes to whoever names its identifier, so it is only ever fetched from the
 * subject's own domain. The hash binds the identifier to one image, so no server can show another one under it.
 *
 * @param pictureUuid The picture. A new image always has a new identifier.
 * @param hash The hash of the image.
 * @param size The image's size in bytes.
 * @param key The key that opens it, only for a private space's picture, which its server holds sealed; null otherwise.
 */
public record Picture(UUID pictureUuid, byte[] hash, long size, byte[] key)
{
    /**
     * Returns whether the picture is well formed, within the protocol's bound on a picture's size.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.pictureUuid != null && Uuids.isValid(this.pictureUuid) && this.hash != null && this.hash.length == Cryptography.HASH_LENGTH && this.size >= 3 &&
                this.size <= ProtocolConstant.MAX_PICTURE_SIZE.getValue() && (this.key == null || this.key.length == Cryptography.KEY_LENGTH);
    }

    /**
     * Returns whether an image is the one this picture names.
     *
     * @param image The image.
     * @return True if its size and hash match.
     */
    public boolean matches(byte[] image)
    {
        return image.length == this.size && Arrays.equals(Cryptography.hash(image), this.hash);
    }

    /**
     * Writes an optional picture for signed objects that carry it, as {@code bool(present)} followed when present by
     * {@code uuid(picture_uuid) || lp(hash) || int(size) || bool(key present) [|| lp(key)]}.
     *
     * @param writer The writer.
     * @param picture The picture, may be null.
     * @return The writer.
     */
    public static LpWriter writeOptional(LpWriter writer, Picture picture)
    {
        writer.bool(picture != null);
        if(picture == null)
        {
            return writer;
        }

        writer.uuid(picture.pictureUuid).lp(picture.hash).integer(picture.size).bool(picture.key != null);
        return picture.key == null ? writer : writer.lp(picture.key);
    }

    @Override
    public boolean equals(Object other)
    {
        // Records compare arrays by identity
        return other instanceof Picture(UUID otherUuid, byte[] otherHash, long otherSize, byte[] otherKey) && Objects.equals(this.pictureUuid, otherUuid) &&
                Arrays.equals(this.hash, otherHash) && this.size == otherSize && Arrays.equals(this.key, otherKey);
    }

    @Override
    public int hashCode()
    {
        return 31 * Objects.hashCode(this.pictureUuid) + Arrays.hashCode(this.hash);
    }
}
