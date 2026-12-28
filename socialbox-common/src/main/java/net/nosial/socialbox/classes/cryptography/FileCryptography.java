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
import java.nio.ByteBuffer;
import net.nosial.socialbox.enums.shareables.MediaType;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.UUID;

public final class FileCryptography
{
    public static final int KEY_LENGTH = Cryptography.KEY_LENGTH;
    public static final int HASH_LENGTH = 32;
    public static final int[] CHUNK_SIZES = {256 * 1024, 1024 * 1024, 4 * 1024 * 1024};

    /**
     * A file's last chunk as the uploader builds it, and the hash a reference names it by.
     *
     * @param last The last chunk's plaintext, the content's tail followed by the chunk index.
     * @param hash The hash of {@code last}, which settles the whole file.
     */
    public record Digest(byte[] last, byte[] hash)
    {
    }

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
     * Reads a file once and builds its last chunk, the content's tail followed by the hash of every other chunk, as
     * a file reference names it.
     *
     * @param source The file.
     * @param chunkSize The chunk size.
     * @return The last chunk and its hash.
     */
    public static Digest digest(Path source, int chunkSize)
    {
        try(InputStream input = Files.newInputStream(source))
        {
            long size = Files.size(source);
            long chunkCount = chunkCount(size, chunkSize);
            if(!indexFits(size, chunkSize))
            {
                throw new CryptographyException("The file is too large for its chunk size");
            }

            ByteBuffer last = ByteBuffer.allocate(lastLength(size, chunkSize));
            ByteBuffer index = last.duplicate().position((int) (size % chunkSize));
            byte[] chunk = new byte[chunkSize];
            for(long i = 0; i < chunkCount - 1; i++)
            {
                if(input.readNBytes(chunk, 0, chunkSize) != chunkSize)
                {
                    throw new IOException("The file changed while it was read");
                }

                index.put(Cryptography.hash(chunk));
            }

            int tail = (int) (size % chunkSize);
            if(input.readNBytes(chunk, 0, tail) != tail || input.read() != -1)
            {
                throw new IOException("The file changed while it was read");
            }

            last.put(chunk, 0, tail);
            return new Digest(last.array(), Cryptography.hash(last.array()));
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Builds the last chunk of content held in memory, like {@link #digest(Path, int)}.
     *
     * @param content The content.
     * @param chunkSize The chunk size.
     * @return The last chunk and its hash.
     */
    public static Digest digest(byte[] content, int chunkSize)
    {
        if(!indexFits(content.length, chunkSize))
        {
            throw new CryptographyException("The file is too large for its chunk size");
        }

        long chunkCount = chunkCount(content.length, chunkSize);
        int tail = content.length % chunkSize;
        ByteBuffer last = ByteBuffer.allocate(lastLength(content.length, chunkSize));
        last.put(content, content.length - tail, tail);
        for(int i = 0; i < chunkCount - 1; i++)
        {
            last.put(Cryptography.hash(Arrays.copyOfRange(content, i * chunkSize, (i + 1) * chunkSize)));
        }

        return new Digest(last.array(), Cryptography.hash(last.array()));
    }

    /**
     * Returns the plaintext length of a file's last chunk, its tail plus one hash for every other chunk.
     *
     * @param size The content size.
     * @param chunkSize The chunk size.
     * @return The length.
     */
    public static int lastLength(long size, int chunkSize)
    {
        return (int) (size % chunkSize + (chunkCount(size, chunkSize) - 1) * HASH_LENGTH);
    }

    /**
     * Returns whether a file's chunk index fits in its last chunk, whose padded size is at most twice the chunk size.
     *
     * @param size The content size.
     * @param chunkSize The chunk size.
     * @return True if a file of this size may use this chunk size.
     */
    public static boolean indexFits(long size, int chunkSize)
    {
        return size >= 0 && size % chunkSize + (chunkCount(size, chunkSize) - 1) * HASH_LENGTH + 4 <= 2L * chunkSize;
    }

    /**
     * Returns whether a chunk size is one a file may use.
     *
     * @param chunkSize The chunk size.
     * @return True if allowed.
     */
    public static boolean isAllowedChunkSize(int chunkSize)
    {
        for(int allowed : CHUNK_SIZES)
        {
            if(allowed == chunkSize)
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Picks a file's chunk size. Voice notes use the smallest so they start at once, other media a middle size so
     * playback and seeks start soon, and anything else the largest. A size too small for the file's chunk index is
     * raised to the next one that fits.
     *
     * @param size The content size.
     * @param media The media type, null for a plain file.
     * @return The chunk size.
     * @throws CryptographyException If the file is too large for every chunk size.
     */
    public static int chooseChunkSize(long size, MediaType media)
    {
        int preferred = media == null || media == MediaType.UNKNOWN ? 2 : media == MediaType.VOICE ? 0 : 1;
        for(int i = preferred; i < CHUNK_SIZES.length; i++)
        {
            if(indexFits(size, CHUNK_SIZES[i]))
            {
                return CHUNK_SIZES[i];
            }
        }

        throw new CryptographyException("The file is too large");
    }

    /**
     * Opens a file's last chunk and checks it against the hash its reference names. What it returns is trusted, so
     * every other chunk can then be checked on its own with {@link #requireChunk}.
     *
     * @param key The file key.
     * @param fileUuid The file.
     * @param size The content size.
     * @param chunkSize The chunk size.
     * @param hash The hash the reference names.
     * @param sealed The sealed last chunk.
     * @return The last chunk's plaintext, the tail followed by the chunk index.
     * @throws CryptographyException If it does not open or is not the chunk the reference names.
     */
    public static byte[] openLast(byte[] key, UUID fileUuid, long size, int chunkSize, byte[] hash, byte[] sealed)
    {
        byte[] last = openChunk(key, fileUuid, chunkCount(size, chunkSize) - 1, true, chunkSize, sealed);
        if(last.length != lastLength(size, chunkSize) || !MessageDigest.isEqual(Cryptography.hash(last), hash))
        {
            throw new CryptographyException("The file is not the one its reference names");
        }

        return last;
    }

    /**
     * Returns the content's tail held in a checked last chunk.
     *
     * @param last The last chunk's plaintext.
     * @param size The content size.
     * @param chunkSize The chunk size.
     * @return The tail, possibly empty.
     */
    public static byte[] tail(byte[] last, long size, int chunkSize)
    {
        return Arrays.copyOf(last, (int) (size % chunkSize));
    }

    /**
     * Checks one chunk that is not the last against the index of a checked last chunk.
     *
     * @param last The checked last chunk's plaintext.
     * @param size The content size.
     * @param chunkSize The chunk size.
     * @param index The chunk index.
     * @param plaintext The chunk's plaintext.
     * @throws CryptographyException If the chunk is not the one the index names.
     */
    public static void requireChunk(byte[] last, long size, int chunkSize, long index, byte[] plaintext)
    {
        int offset = (int) (size % chunkSize + index * HASH_LENGTH);
        if(index < 0 || index >= chunkCount(size, chunkSize) - 1 ||
                !MessageDigest.isEqual(Arrays.copyOfRange(last, offset, offset + HASH_LENGTH), Cryptography.hash(plaintext)))
        {
            throw new CryptographyException("A chunk is not the one the file's index names");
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
     * Returns the sealed size of a file's last chunk, which holds the tail and the chunk index.
     *
     * @param size The plaintext size.
     * @param chunkSize The chunk size.
     * @return The sealed size of the last chunk.
     */
    public static int finalChunkSealedSize(long size, int chunkSize)
    {
        return SyncCryptography.bucketSize(lastLength(size, chunkSize)) + Cryptography.SEAL_OVERHEAD;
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
     * @param plaintext The chunk's plaintext. It is exactly {@code chunkSize} bytes, and the last chunk pads into at most twice that.
     * @return The sealed chunk.
     * @throws SocialboxException If the plaintext has the wrong length for its position.
     */
    public static byte[] sealChunk(byte[] key, UUID fileUuid, long index, boolean last, int chunkSize, byte[] plaintext)
    {
        if(last ? SyncCryptography.bucketSize(plaintext.length) > 2 * chunkSize : plaintext.length != chunkSize)
        {
            throw new CryptographyException("A chunk holds chunk_size bytes, and the last one pads into at most twice that");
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
        if(plaintext.length > 2L * chunkSize)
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
