package net.nosial.socialbox.classes.cryptography;

import static net.nosial.socialbox.ErrorAssert.assertCryptography;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FileCryptographyTest
{
    private static final int CHUNK_SIZE = 64 * 1024;

    @Test
    public void testRoundTrip()
    {
        for(int size : new int[]{0, 1, CHUNK_SIZE - 5, CHUNK_SIZE - 4, CHUNK_SIZE - 1, CHUNK_SIZE, CHUNK_SIZE + 1, 3 * CHUNK_SIZE + 777})
        {
            byte[] plaintext = Cryptography.randomBytes(size);
            byte[] key = FileCryptography.generateKey();
            UUID fileUuid = UUID.randomUUID();
            List<byte[]> chunks = seal(key, fileUuid, plaintext);
            long count = FileCryptography.chunkCount(size, CHUNK_SIZE);
            int finalSize = FileCryptography.finalChunkSealedSize(size, CHUNK_SIZE);
            assertEquals(count, chunks.size());
            assertTrue(FileCryptography.isWellFormedFinalChunk(finalSize, CHUNK_SIZE), "size " + size);

            long total = 0;
            ByteArrayOutputStream opened = new ByteArrayOutputStream();
            for(int i = 0; i < chunks.size(); i++)
            {
                assertEquals(FileCryptography.sealedChunkSize(i, count, CHUNK_SIZE, finalSize), chunks.get(i).length);
                total += chunks.get(i).length;
                opened.writeBytes(FileCryptography.openChunk(key, fileUuid, i, i == count - 1, CHUNK_SIZE, chunks.get(i)));
            }

            assertEquals(FileCryptography.sealedFileSize(count, CHUNK_SIZE, finalSize), total);
            assertArrayEquals(plaintext, opened.toByteArray());
        }
    }

    @Test
    public void testChunksAreBound()
    {
        byte[] key = FileCryptography.generateKey();
        UUID fileUuid = UUID.randomUUID();
        List<byte[]> chunks = seal(key, fileUuid, Cryptography.randomBytes(2 * CHUNK_SIZE + 10));

        assertCryptography(() -> FileCryptography.openChunk(key, UUID.randomUUID(), 0, false, CHUNK_SIZE, chunks.get(0)));
        assertCryptography(() -> FileCryptography.openChunk(key, fileUuid, 1, false, CHUNK_SIZE, chunks.get(0)));
        // Truncation by presenting chunk 1 as the last one fails
        assertCryptography(() -> FileCryptography.openChunk(key, fileUuid, 1, true, CHUNK_SIZE, chunks.get(1)));
        assertCryptography(() -> FileCryptography.openChunk(FileCryptography.generateKey(), fileUuid, 0, false, CHUNK_SIZE, chunks.get(0)));

        byte[] flipped = chunks.get(2).clone();
        flipped[flipped.length - 1] ^= 1;
        assertCryptography(() -> FileCryptography.openChunk(key, fileUuid, 2, true, CHUNK_SIZE, flipped));
    }

    @Test
    public void testShapes()
    {
        byte[] key = FileCryptography.generateKey();
        UUID fileUuid = UUID.randomUUID();
        assertCryptography(() -> FileCryptography.sealChunk(key, fileUuid, 0, false, CHUNK_SIZE, new byte[CHUNK_SIZE - 1]));
        assertCryptography(() -> FileCryptography.sealChunk(key, fileUuid, 0, true, CHUNK_SIZE, new byte[CHUNK_SIZE]));

        assertTrue(FileCryptography.isWellFormedFinalChunk(256 + 28, CHUNK_SIZE));
        assertTrue(FileCryptography.isWellFormedFinalChunk(2L * CHUNK_SIZE + 28, CHUNK_SIZE));
        assertFalse(FileCryptography.isWellFormedFinalChunk(4L * CHUNK_SIZE + 28, CHUNK_SIZE));
        assertFalse(FileCryptography.isWellFormedFinalChunk(300 + 28, CHUNK_SIZE));
        assertFalse(FileCryptography.isWellFormedFinalChunk(128 + 28, CHUNK_SIZE));
    }

    /**
     * Seals the given plaintext into a list of encrypted chunks.
     *
     * The plaintext is divided into chunks of a fixed size, determined by the constant {@code CHUNK_SIZE}.
     * Each chunk is sealed individually using the {@link FileCryptography#sealChunk} method.
     * The last chunk may be smaller than the standard chunk size and is appropriately handled.
     *
     * @param key The key to encrypt the chunks.
     * @param fileUuid The unique identifier of the file being sealed.
     * @param plaintext The full plaintext data to be encrypted.
     * @return A list of sealed (encrypted) chunks.
     */
    private static List<byte[]> seal(byte[] key, UUID fileUuid, byte[] plaintext)
    {
        long count = FileCryptography.chunkCount(plaintext.length, CHUNK_SIZE);
        List<byte[]> chunks = new ArrayList<>();
        for(int i = 0; i < count; i++)
        {
            int start = i * CHUNK_SIZE;
            int end = i == count - 1 ? plaintext.length : start + CHUNK_SIZE;
            chunks.add(FileCryptography.sealChunk(key, fileUuid, i, i == count - 1, CHUNK_SIZE, Arrays.copyOfRange(plaintext, start, end)));
        }

        return chunks;
    }
}
