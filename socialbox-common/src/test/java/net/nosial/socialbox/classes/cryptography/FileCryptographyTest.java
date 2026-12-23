package net.nosial.socialbox.classes.cryptography;

import static net.nosial.socialbox.ErrorAssert.assertCryptography;

import net.nosial.socialbox.enums.shareables.MediaType;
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
            FileCryptography.Digest digest = FileCryptography.digest(plaintext, CHUNK_SIZE);
            List<byte[]> chunks = seal(key, fileUuid, plaintext);
            long count = FileCryptography.chunkCount(size, CHUNK_SIZE);
            int finalSize = FileCryptography.finalChunkSealedSize(size, CHUNK_SIZE);
            assertEquals(count, chunks.size());
            assertTrue(FileCryptography.isWellFormedFinalChunk(finalSize, CHUNK_SIZE), "size " + size);

            byte[] last = FileCryptography.openLast(key, fileUuid, size, CHUNK_SIZE, digest.hash(), chunks.getLast());
            long total = 0;
            ByteArrayOutputStream opened = new ByteArrayOutputStream();
            for(int i = 0; i < chunks.size(); i++)
            {
                assertEquals(FileCryptography.sealedChunkSize(i, count, CHUNK_SIZE, finalSize), chunks.get(i).length);
                total += chunks.get(i).length;
                if(i < count - 1)
                {
                    byte[] chunk = FileCryptography.openChunk(key, fileUuid, i, false, CHUNK_SIZE, chunks.get(i));
                    FileCryptography.requireChunk(last, size, CHUNK_SIZE, i, chunk);
                    opened.writeBytes(chunk);
                }
            }

            opened.writeBytes(FileCryptography.tail(last, size, CHUNK_SIZE));
            assertEquals(FileCryptography.sealedFileSize(count, CHUNK_SIZE, finalSize), total);
            assertArrayEquals(plaintext, opened.toByteArray());
        }
    }

    @Test
    public void testIndex() throws Exception
    {
        byte[] plaintext = Cryptography.randomBytes(3 * CHUNK_SIZE + 10);
        byte[] key = FileCryptography.generateKey();
        UUID fileUuid = UUID.randomUUID();
        List<byte[]> chunks = seal(key, fileUuid, plaintext);
        FileCryptography.Digest digest = FileCryptography.digest(plaintext, CHUNK_SIZE);
        java.nio.file.Path source = java.nio.file.Files.createTempFile("file-cryptography", ".bin");
        try
        {
            java.nio.file.Files.write(source, plaintext);
            assertArrayEquals(digest.last(), FileCryptography.digest(source, CHUNK_SIZE).last());
        }
        finally
        {
            java.nio.file.Files.delete(source);
        }

        assertCryptography(() -> FileCryptography.openLast(key, fileUuid, plaintext.length, CHUNK_SIZE, Cryptography.hash(new byte[]{1}), chunks.getLast()));
        assertCryptography(() -> FileCryptography.openLast(key, fileUuid, plaintext.length + 1, CHUNK_SIZE, digest.hash(), chunks.getLast()));

        byte[] last = FileCryptography.openLast(key, fileUuid, plaintext.length, CHUNK_SIZE, digest.hash(), chunks.getLast());
        byte[] first = Arrays.copyOfRange(plaintext, 0, CHUNK_SIZE);
        byte[] second = Arrays.copyOfRange(plaintext, CHUNK_SIZE, 2 * CHUNK_SIZE);
        FileCryptography.requireChunk(last, plaintext.length, CHUNK_SIZE, 0, first);
        assertCryptography(() -> FileCryptography.requireChunk(last, plaintext.length, CHUNK_SIZE, 1, first));
        second[5] ^= 1;
        assertCryptography(() -> FileCryptography.requireChunk(last, plaintext.length, CHUNK_SIZE, 1, second));
        assertCryptography(() -> FileCryptography.requireChunk(last, plaintext.length, CHUNK_SIZE, 3, first));
    }

    @Test
    public void testChunkSizes()
    {
        int small = FileCryptography.CHUNK_SIZES[0];
        int middle = FileCryptography.CHUNK_SIZES[1];
        int large = FileCryptography.CHUNK_SIZES[2];
        assertEquals(small, FileCryptography.chooseChunkSize(1000, MediaType.VOICE));
        assertEquals(middle, FileCryptography.chooseChunkSize(1000, MediaType.VIDEO));
        assertEquals(large, FileCryptography.chooseChunkSize(1000, null));
        assertEquals(large, FileCryptography.chooseChunkSize(1000, MediaType.UNKNOWN));

        long most = (2L * small - 4) / FileCryptography.HASH_LENGTH * small;
        assertTrue(FileCryptography.indexFits(most, small));
        assertFalse(FileCryptography.indexFits(most + small, small));
        assertEquals(middle, FileCryptography.chooseChunkSize(most + small, MediaType.VOICE));
        assertTrue(FileCryptography.isWellFormedFinalChunk(FileCryptography.finalChunkSealedSize(most, small), small));
        assertCryptography(() -> FileCryptography.chooseChunkSize(Long.MAX_VALUE / 2, null));

        assertTrue(FileCryptography.isAllowedChunkSize(small));
        assertFalse(FileCryptography.isAllowedChunkSize(CHUNK_SIZE));
        assertFalse(FileCryptography.isAllowedChunkSize(2 * large));
    }

    @Test
    public void testChunksAreBound()
    {
        byte[] key = FileCryptography.generateKey();
        UUID fileUuid = UUID.randomUUID();
        List<byte[]> chunks = seal(key, fileUuid, Cryptography.randomBytes(2 * CHUNK_SIZE + 10));

        assertCryptography(() -> FileCryptography.openChunk(key, UUID.randomUUID(), 0, false, CHUNK_SIZE, chunks.get(0)));
        assertCryptography(() -> FileCryptography.openChunk(key, fileUuid, 1, false, CHUNK_SIZE, chunks.get(0)));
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
        assertCryptography(() -> FileCryptography.sealChunk(key, fileUuid, 0, true, CHUNK_SIZE, new byte[2 * CHUNK_SIZE]));

        assertTrue(FileCryptography.isWellFormedFinalChunk(256 + 28, CHUNK_SIZE));
        assertTrue(FileCryptography.isWellFormedFinalChunk(2L * CHUNK_SIZE + 28, CHUNK_SIZE));
        assertFalse(FileCryptography.isWellFormedFinalChunk(4L * CHUNK_SIZE + 28, CHUNK_SIZE));
        assertFalse(FileCryptography.isWellFormedFinalChunk(300 + 28, CHUNK_SIZE));
        assertFalse(FileCryptography.isWellFormedFinalChunk(128 + 28, CHUNK_SIZE));
    }

    @Test
    public void testIndexBoundaries()
    {
        byte[] plaintext = Cryptography.randomBytes(3 * CHUNK_SIZE + 10);
        byte[] key = FileCryptography.generateKey();
        UUID fileUuid = UUID.randomUUID();
        List<byte[]> chunks = seal(key, fileUuid, plaintext);
        byte[] last = FileCryptography.openLast(key, fileUuid, plaintext.length, CHUNK_SIZE, FileCryptography.digest(plaintext, CHUNK_SIZE).hash(),
                chunks.getLast());
        byte[] first = Arrays.copyOfRange(plaintext, 0, CHUNK_SIZE);

        for(long index : new long[]{-1, 3, 4, Integer.MAX_VALUE, Long.MAX_VALUE, Long.MIN_VALUE})
        {
            assertCryptography(() -> FileCryptography.requireChunk(last, plaintext.length, CHUNK_SIZE, index, first));
            assertCryptography(() -> FileCryptography.openChunk(key, fileUuid, index, false, CHUNK_SIZE, chunks.getFirst()));
        }

        for(byte[] shape : new byte[][]{new byte[0], new byte[1], new byte[27], Arrays.copyOf(chunks.getLast(), chunks.getLast().length - 1)})
        {
            assertCryptography(() -> FileCryptography.openLast(key, fileUuid, plaintext.length, CHUNK_SIZE, Cryptography.hash(last), shape));
        }
    }

    @Test
    public void testEveryBitOfAFinalChunk()
    {
        byte[] plaintext = Cryptography.randomBytes(10);
        byte[] key = FileCryptography.generateKey();
        UUID fileUuid = UUID.randomUUID();
        byte[] hash = FileCryptography.digest(plaintext, CHUNK_SIZE).hash();
        byte[] sealed = seal(key, fileUuid, plaintext).getLast();
        for(int bit = 0; bit < sealed.length * 8; bit++)
        {
            byte[] flipped = sealed.clone();
            flipped[bit / 8] ^= (byte) (1 << (bit % 8));
            assertCryptography(() -> FileCryptography.openLast(key, fileUuid, plaintext.length, CHUNK_SIZE, hash, flipped));
        }
    }

    private static List<byte[]> seal(byte[] key, UUID fileUuid, byte[] plaintext)
    {
        long count = FileCryptography.chunkCount(plaintext.length, CHUNK_SIZE);
        byte[] last = FileCryptography.digest(plaintext, CHUNK_SIZE).last();
        List<byte[]> chunks = new ArrayList<>();
        for(int i = 0; i < count; i++)
        {
            int start = i * CHUNK_SIZE;
            byte[] chunk = i == count - 1 ? last : Arrays.copyOfRange(plaintext, start, start + CHUNK_SIZE);
            chunks.add(FileCryptography.sealChunk(key, fileUuid, i, i == count - 1, CHUNK_SIZE, chunk));
        }

        return chunks;
    }
}
