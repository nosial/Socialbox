package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.UUID;

public final class FileCryptography
{
    public static final int KEY_LENGTH = Cryptography.KEY_LENGTH;

    /**
     * Generates a file key.
     *
     * @return The key.
     */
    public static byte[] generateKey()
    {
        return Cryptography.randomBytes(KEY_LENGTH);
    }

    /**
     * Hashes a file's contents, as a file reference names them.
     *
     * @param source The file.
     * @return The hash, the same as {@link Cryptography#hash(byte[])} of all its bytes.
     */
    public static byte[] hash(Path source)
    {
        try(InputStream input = Files.newInputStream(source))
        {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[256 * 1024];
            for(int read = input.read(buffer); read >= 0; read = input.read(buffer))
            {
                digest.update(buffer, 0, read);
            }

            return digest.digest();
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
        catch(GeneralSecurityException e)
        {
            throw new CryptographyException("SHA-256 is unavailable", e);
        }
    }

    /**
     * Returns how many chunks a file of a size is split into.
     *
     * @param size The plaintext size.
     * @param chunkSize The chunk size.
     * @return The chunk count, at least 1.
     */
    public static long chunkCount(long size, int chunkSize)
    {
        return size / chunkSize + 1;
    }

    /**
     * Returns the sealed size of a file's last chunk.
     *
     * @param size The plaintext size.
     * @param chunkSize The chunk size.
     * @return The sealed size of the last chunk.
     */
    public static int finalChunkSealedSize(long size, int chunkSize)
    {
        return SyncCryptography.bucketSize((int) (size % chunkSize)) + Cryptography.SEAL_OVERHEAD;
    }

    /**
     * Returns the sealed size of a chunk.
     *
     * @param index The chunk index.
     * @param chunkCount The chunk count.
     * @param chunkSize The chunk size.
     * @param finalSealedSize The sealed size of the last chunk.
     * @return The sealed size.
     */
    public static long sealedChunkSize(long index, long chunkCount, int chunkSize, int finalSealedSize)
    {
        return index == chunkCount - 1 ? finalSealedSize : (long) chunkSize + Cryptography.SEAL_OVERHEAD;
    }

    /**
     * Returns the sealed size of a whole file.
     *
     * @param chunkCount The chunk count.
     * @param chunkSize The chunk size.
     * @param finalSealedSize The sealed size of the last chunk.
     * @return The sealed size.
     */
    public static long sealedFileSize(long chunkCount, int chunkSize, int finalSealedSize)
    {
        return (chunkCount - 1) * ((long) chunkSize + Cryptography.SEAL_OVERHEAD) + finalSealedSize;
    }

    /**
     * Returns whether a declared last chunk has a shape the format allows: a padded bucket from 256 bytes up to twice
     * the chunk size, plus the nonce and tag.
     *
     * @param finalSealedSize The sealed size of the last chunk.
     * @param chunkSize The chunk size.
     * @return True if well-formed.
     */
    public static boolean isWellFormedFinalChunk(long finalSealedSize, int chunkSize)
    {
        long padded = finalSealedSize - Cryptography.SEAL_OVERHEAD;
        return padded >= SyncCryptography.MIN_BUCKET && padded <= 2L * chunkSize && Long.bitCount(padded) == 1;
    }

    /**
     * Seals one chunk.
     *
     * @param key The file key.
     * @param fileUuid The file.
     * @param index The chunk index.
     * @param last Whether it is the last chunk.
     * @param chunkSize The chunk size.
     * @param plaintext The chunk's plaintext: exactly {@code chunkSize} bytes, or fewer for the last chunk.
     * @return The sealed chunk.
     * @throws SocialboxException If the plaintext has the wrong length for its position.
     */
    public static byte[] sealChunk(byte[] key, UUID fileUuid, long index, boolean last, int chunkSize, byte[] plaintext)
    {
        if(last ? plaintext.length >= chunkSize : plaintext.length != chunkSize)
        {
            throw new CryptographyException("A chunk holds chunk_size bytes, the last one fewer");
        }

        return Cryptography.seal(key, last ? SyncCryptography.pad(plaintext) : plaintext, aad(fileUuid, index, last));
    }

    /**
     * Opens one chunk.
     *
     * @param key The file key.
     * @param fileUuid The file.
     * @param index The chunk index.
     * @param last Whether it is the last chunk.
     * @param chunkSize The chunk size.
     * @param sealed The sealed chunk.
     * @return The plaintext.
     * @throws SocialboxException If the chunk does not open, or is not where it claims to be.
     */
    public static byte[] openChunk(byte[] key, UUID fileUuid, long index, boolean last, int chunkSize, byte[] sealed)
    {
        byte[] plaintext = Cryptography.unseal(key, sealed, aad(fileUuid, index, last));
        if(!last)
        {
            if(plaintext.length != chunkSize)
            {
                throw new CryptographyException("Malformed chunk");
            }

            return plaintext;
        }

        byte[] unpadded = SyncCryptography.unpad(plaintext);
        if(unpadded.length >= chunkSize)
        {
            throw new CryptographyException("Malformed last chunk");
        }

        return unpadded;
    }

    /**
     * Builds the additional data binding a chunk to its file and position.
     */
    private static byte[] aad(UUID fileUuid, long index, boolean last)
    {
        return LpWriter.label(DomainLabel.FILE_CHUNK).uuid(fileUuid).integer(index).bool(last).toByteArray();
    }
}
