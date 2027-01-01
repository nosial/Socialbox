package net.nosial.socialbox.files;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.files.archive.ArchiveOptions;
import net.nosial.socialbox.files.archive.ArchiveRecord;
import net.nosial.socialbox.files.archive.ArchiveSet;
import net.nosial.socialbox.interfaces.FileKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ArchiveTest
{
    private static final FileKey KEY = FileKey.secret("archive:1", Cryptography.randomBytes(32));

    @TempDir
    Path directory;

    @Test
    public void testManyRecords() throws IOException
    {
        int count = 1_000_000;
        long firstHalf;
        long secondHalf;
        try(ArchiveSet archive = ArchiveSet.open(this.directory, "many", ArchiveOptions.of("test", List.of(KEY)), KEY))
        {
            long start = System.nanoTime();
            for(int i = 0; i < count / 2; i++)
            {
                archive.append(ArchiveRecord.of(key(i), "n", i, Map.of("i", i)));
            }

            archive.flush();
            firstHalf = System.nanoTime() - start;
            start = System.nanoTime();
            for(int i = count / 2; i < count; i++)
            {
                archive.append(ArchiveRecord.of(key(i), "n", i, Map.of("i", i)));
            }

            archive.flush();
            secondHalf = System.nanoTime() - start;
        }

        // Appending does not slow down as the archive grows (generously allowed for a noisy machine)
        assertTrue(secondHalf < firstHalf * 3 + 2_000_000_000L, firstHalf + " then " + secondHalf);

        try(ArchiveSet archive = ArchiveSet.read(this.directory, "many", KEY))
        {
            assertEquals(count, archive.getRecords());
            assertEquals(123_456, ((Number) archive.get(key(123_456)).object(Map.class).get("i")).intValue());
            assertNull(archive.get("missing"));
            List<ArchiveRecord> page = archive.before(500_000, 10);
            assertEquals(10, page.size());
            assertEquals(499_999, page.getFirst().time());
            assertEquals(499_990, page.getLast().time());
            long inRange = 0;
            for(ArchiveRecord ignored : archive.between(1000, 1999))
            {
                inRange++;
            }

            assertEquals(1000, inRange);
            assertEquals(count, archive.getLastSeq());
        }
    }

    @Test
    public void testSupersedeAndPages() throws IOException
    {
        try(ArchiveSet archive = ArchiveSet.open(this.directory, "edits", ArchiveOptions.of("test", List.of(KEY)).withBlockSize(4096), KEY))
        {
            for(int i = 0; i < 100; i++)
            {
                archive.append(ArchiveRecord.of(key(i), "n", i * 10L, Map.of("v", 1)));
            }

            for(int i = 0; i < 100; i += 2)
            {
                archive.append(ArchiveRecord.of(key(i), "n", i * 10L, Map.of("v", 2)));
            }

            for(int i = 1; i < 100; i += 2)
            {
                archive.append(ArchiveRecord.deletion(key(i), "n", i * 10L));
            }

            assertEquals(2, ((Number) archive.get(key(4)).object(Map.class).get("v")).intValue());
            assertTrue(archive.get(key(5)).deleted());

            List<ArchiveRecord> page = archive.before(Long.MAX_VALUE, 10);
            assertEquals(10, page.size());
            assertTrue(page.stream().allMatch(record -> !record.deleted() && ((Number) record.object(Map.class).get("v")).intValue() == 2));
            assertEquals(980, page.getFirst().time());

            List<ArchiveRecord> live = new ArrayList<>();
            archive.latest().forEach(live::add);
            assertEquals(50, live.size());
        }
    }

    @Test
    public void testScanAcrossAFlush() throws IOException
    {
        try(ArchiveSet archive = ArchiveSet.open(this.directory, "scan", ArchiveOptions.of("test", List.of(KEY)), KEY))
        {
            archive.append(ArchiveRecord.of(key(0), "n", 0, Map.of()));
            archive.flush();
            archive.append(ArchiveRecord.of(key(1), "n", 1, Map.of()));
            Iterable<ArchiveRecord> before = archive.getParts().getFirst().scan();
            assertEquals(List.of(key(0), key(1)), keys(before));

            archive.flush();
            assertEquals(List.of(key(0), key(1)), keys(before));
            assertEquals(List.of(key(0), key(1)), keys(archive.scan()));
        }
    }

    @Test
    public void testPartsAndKeyRotation() throws IOException
    {
        FileKey second = FileKey.secret("archive:2", Cryptography.randomBytes(32));
        Function<FileFormat.Header, FileKey> keys = header -> FileFormat.secretIds(header).contains("archive:2") ? second : KEY;
        ArchiveOptions options = ArchiveOptions.of("test", List.of(KEY)).withPartSize(1024 * 1024).withBlockSize(64 * 1024);
        try(ArchiveSet archive = ArchiveSet.open(this.directory, "parts", options, keys))
        {
            for(int i = 0; i < 2000; i++)
            {
                archive.append(ArchiveRecord.of(key(i), "n", i, Map.of("pad", Cryptography.randomBytes(1000))));
            }
        }

        // The account's keys moved on, so new parts are locked under the new key
        try(ArchiveSet archive = ArchiveSet.open(this.directory, "parts", options.withLocks(List.of(second)), keys))
        {
            for(int i = 2000; i < 4000; i++)
            {
                archive.append(ArchiveRecord.of(key(i), "n", i, Map.of("pad", Cryptography.randomBytes(1000))));
            }
        }

        try(ArchiveSet archive = ArchiveSet.read(this.directory, "parts", keys))
        {
            assertTrue(archive.getParts().size() >= 4, String.valueOf(archive.getParts().size()));
            assertEquals(4000, archive.getRecords());
            assertEquals(4000, archive.getLastSeq());
            assertNotNull(archive.get(key(10)));
            assertNotNull(archive.get(key(3999)));
            assertTrue(Files.exists(ArchiveSet.partPath(this.directory, "parts", 2)));
            assertEquals(List.of("parts"), ArchiveSet.list(this.directory));
        }

        // Rewrapping brings every part under the newest key
        try(ArchiveSet archive = ArchiveSet.open(this.directory, "parts", options.withLocks(List.of(second)), keys))
        {
            archive.rewrap(List.of(second));
        }

        try(ArchiveSet archive = ArchiveSet.read(this.directory, "parts", second))
        {
            assertEquals(4000, archive.getRecords());
        }
    }

    @Test
    public void testRecovery() throws IOException
    {
        ArchiveOptions options = ArchiveOptions.of("test", List.of(KEY)).withBlockSize(4096);
        try(ArchiveSet archive = ArchiveSet.open(this.directory, "torn", options, KEY))
        {
            for(int i = 0; i < 500; i++)
            {
                archive.append(ArchiveRecord.of(key(i), "n", i, Map.of("i", i)));
            }
        }

        // A crash while writing leaves half a section and no footer
        Path torn = ArchiveSet.partPath(this.directory, "torn", 1);
        long size = Files.size(torn);
        try(RandomAccessFile file = new RandomAccessFile(torn.toFile(), "rw"))
        {
            file.setLength(size - 49);
            file.seek(size - 49);
            file.write(FileFormat.frame(FileFormat.TAG_BLOCK, 5000));
            file.write(new byte[100]);
        }

        try(ArchiveSet archive = ArchiveSet.open(this.directory, "torn", options, KEY))
        {
            assertEquals(500, archive.getRecords());
            archive.append(ArchiveRecord.of("after", "n", 1000, Map.of()));
        }

        try(ArchiveSet archive = ArchiveSet.read(this.directory, "torn", KEY))
        {
            assertNotNull(archive.get("after"));
        }

        // A flipped bit in a block in the middle
        try(ArchiveSet archive = ArchiveSet.open(this.directory, "damaged", options, KEY))
        {
            for(int i = 0; i < 2000; i++)
            {
                archive.append(ArchiveRecord.of(key(i), "n", i, Map.of("i", i)));
            }
        }

        Path damaged = ArchiveSet.partPath(this.directory, "damaged", 1);
        long before = Files.size(damaged);
        byte[] bytes = Files.readAllBytes(damaged);
        bytes[bytes.length / 2] ^= 1;
        Files.write(damaged, bytes);
        try(ArchiveSet archive = ArchiveSet.open(this.directory, "damaged", options, KEY))
        {
            archive.append(ArchiveRecord.of("after", "n", 5000, Map.of()));
            archive.flush();
            assertNotNull(archive.get("after"));
            // Reading the damaged block says so; nothing is silently skipped
            assertThrows(VerificationException.class, () ->
            {
                for(ArchiveRecord ignored : archive.scan())
                {
                    // Reads every block
                }
            });
        }

        assertTrue(Files.size(damaged) >= before, "a damaged part is never truncated");
    }

    @Test
    public void testBlobs() throws IOException
    {
        byte[] data = Cryptography.randomBytes(FileFormat.CHUNK_SIZE * 5 + 11);
        try(ArchiveSet archive = ArchiveSet.open(this.directory, "blobs", ArchiveOptions.of("test", List.of(KEY)), KEY))
        {
            archive.append(ArchiveRecord.of("mail", "mail", 1, Map.of("subject", "Photos")), List.of(Blobs.Source.of("photo.png", "image/png", data)));
        }

        try(ArchiveSet archive = ArchiveSet.read(this.directory, "blobs", KEY))
        {
            ArchiveRecord record = archive.get("mail");
            assertEquals(1, record.blobs().size());
            assertEquals("photo.png", record.blobs().getFirst().name());
            try(InputStream in = archive.openBlob(record.blobs().getFirst()))
            {
                assertArrayEquals(data, in.readAllBytes());
            }
        }
    }

    @Test
    public void testConcurrency() throws Exception
    {
        ArchiveOptions options = ArchiveOptions.of("test", List.of(KEY)).withBlockSize(8192);
        try(ArchiveSet archive = ArchiveSet.open(this.directory, "busy", options, KEY))
        {
            assertThrows(IllegalStateException.class, () -> ArchiveSet.open(this.directory, "busy", options, KEY));
            AtomicBoolean writing = new AtomicBoolean(true);
            CompletableFuture<Long> reader = CompletableFuture.supplyAsync(() ->
            {
                long seen = 0;
                while(writing.get())
                {
                    for(ArchiveRecord ignored : archive.scan())
                    {
                        seen++;
                    }

                    archive.before(Long.MAX_VALUE, 20);
                    archive.get(key(1));
                }

                return seen;
            });

            for(int i = 0; i < 50_000; i++)
            {
                archive.append(ArchiveRecord.of(key(i), "n", i, Map.of("i", i)));
                if(i % 5000 == 0)
                {
                    archive.flush();
                }
            }

            writing.set(false);
            assertTrue(reader.get() >= 0);
            assertEquals(50_000, archive.getRecords());
        }

        // Released on close
        ArchiveSet.open(this.directory, "busy", options, KEY).close();
    }

    @Test
    public void testCompactionAndExport() throws IOException
    {
        Path exports = this.directory.resolve("exports");
        try(ArchiveSet archive = ArchiveSet.open(this.directory, "compact", ArchiveOptions.of("test", List.of(KEY)), KEY))
        {
            for(int round = 0; round < 3; round++)
            {
                for(int i = 0; i < 100; i++)
                {
                    archive.append(ArchiveRecord.of(key(i), "n", i, Map.of("round", round)));
                }
            }

            archive.append(ArchiveRecord.deletion(key(0), "n", 0));
            archive.append(ArchiveRecord.of("with-blob", "n", 500, Map.of()), List.of(Blobs.Source.of("b", null, new byte[]{1, 2, 3})));
            archive.compact();
            assertEquals(100, archive.getRecords());
            assertEquals(2, ((Number) archive.get(key(5)).object(Map.class).get("round")).intValue());
            assertNull(archive.get(key(0)));
            try(InputStream in = archive.openBlob(archive.get("with-blob").blobs().getFirst()))
            {
                assertArrayEquals(new byte[]{1, 2, 3}, in.readAllBytes());
            }

            ArchiveSet.copyLatest(archive, exports, "export", ArchiveOptions.of("test", List.of(FileKey.password("pw"))), false);
            assertThrows(FileAlreadyExistsException.class, () -> ArchiveSet.copyLatest(archive, exports, "export",
                    ArchiveOptions.of("test", List.of()), false));
        }

        try(ArchiveSet exported = ArchiveSet.read(exports, "export", FileKey.password("pw")))
        {
            assertEquals(100, exported.getRecords());
            assertEquals("test", exported.getType());
        }

        assertThrows(RuntimeException.class, () -> ArchiveSet.read(exports, "export", FileKey.password("wrong")));
        // What the archive holds is sealed, and the clear header says only how to read it
        FileFormat.Header header = SocialboxFileFormat.peek(ArchiveSet.partPath(exports, "export", 1));
        assertTrue(header.isArchive());
        assertFalse(header.properties().containsKey("type"));
    }

    /**
     * Creates a deterministic key string for the specified numeric index.
     *
     * @param i the numeric index to include in the key
     * @return the formatted key string
     */
    private static List<String> keys(Iterable<ArchiveRecord> records)
    {
        List<String> keys = new ArrayList<>();
        records.forEach(record -> keys.add(record.key()));
        return keys;
    }

    private static String key(int i)
    {
        return String.format("key-%08d", i);
    }
}
