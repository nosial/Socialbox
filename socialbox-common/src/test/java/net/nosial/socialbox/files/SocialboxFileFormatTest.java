package net.nosial.socialbox.files;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.interfaces.FileKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static net.nosial.socialbox.ErrorAssert.assertCryptography;
import static net.nosial.socialbox.ErrorAssert.assertVerification;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SocialboxFileFormatTest
{
    public record Note(String text, int number)
    {
    }

    @TempDir
    Path directory;

    @Test
    public void testRoundTrip()
    {
        byte[] large = Cryptography.randomBytes(FileFormat.CHUNK_SIZE * 3 + 17);
        SocialboxFileFormat file = SocialboxFileFormat.of("socialbox/x-note", Map.of("title", "Hello"), new Note("hi", 7),
                Map.of("photo", new SocialboxFileFormat.Blob("image/png", large), "empty", new SocialboxFileFormat.Blob(null, new byte[0])));
        for(String password : new String[]{null, "secret"})
        {
            byte[] bytes = file.toBytes(password);
            FileFormat.Header header = SocialboxFileFormat.peek(bytes);
            assertEquals("socialbox/x-note", header.mime());
            assertEquals(password != null, header.isEncrypted());
            SocialboxFileFormat opened = SocialboxFileFormat.fromBytes(bytes, password);
            assertEquals(new Note("hi", 7), opened.object(Note.class));
            assertEquals("Hello", opened.properties().get("title"));
            assertArrayEquals(large, opened.blobs().get("photo").data());
            assertEquals(0, opened.blobs().get("empty").data().length);
            assertFalse(opened.properties().containsKey("protection"));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testOnlyTheFixedPasswordCostIsTaken()
    {
        FileKey password = FileKey.password("pw");
        byte[] fileKey = Cryptography.randomBytes(Cryptography.KEY_LENGTH);
        Map<String, Object> protection = FileFormat.protect(fileKey, "socialbox/x-note", List.of(password));
        FileFormat.Header header = new FileFormat.Header(1, 0, "socialbox/x-note", Map.of("protection", protection), new byte[0]);
        assertArrayEquals(fileKey, FileFormat.unlock(header, password));
        Map<String, Object> wrap = new LinkedHashMap<>((Map<String, Object>) ((List<?>) protection.get("wraps")).getFirst());
        // A file that names its own cost could keep a reader busy for hours, or make the password cheap to guess
        for(long iterations : new long[]{1, Cryptography.ARGON2_ITERATIONS - 1, Cryptography.ARGON2_ITERATIONS + 1, Integer.MAX_VALUE, (1L << 32) + Cryptography.ARGON2_ITERATIONS})
        {
            wrap.put("iterations", iterations);
            FileFormat.Header changed = new FileFormat.Header(1, 0, "socialbox/x-note",
                    Map.of("protection", Map.of("cipher", protection.get("cipher"), "wraps", List.of(wrap))), new byte[0]);
            assertCryptography(() -> FileFormat.unlock(changed, password));
        }

        wrap.put("iterations", Cryptography.ARGON2_ITERATIONS);
        wrap.put("memory", Integer.MAX_VALUE);
        FileFormat.Header greedy = new FileFormat.Header(1, 0, "socialbox/x-note",
                Map.of("protection", Map.of("cipher", protection.get("cipher"), "wraps", List.of(wrap))), new byte[0]);
        assertCryptography(() -> FileFormat.unlock(greedy, password));
    }

    @Test
    public void testTampering()
    {
        byte[] sealed = SocialboxFileFormat.of("socialbox/x-note", null, new Note("hi", 7), Map.of("a", new SocialboxFileFormat.Blob(null, new byte[100])))
                .toBytes("secret");
        assertCryptography(() -> SocialboxFileFormat.fromBytes(sealed, "wrong"));
        assertCryptography(() -> SocialboxFileFormat.fromBytes(sealed, (FileKey) null));

        int header = SocialboxFileFormat.peek(sealed).length();
        for(int position = header + 1; position < sealed.length; position += 37)
        {
            byte[] changed = sealed.clone();
            changed[position] ^= 1;
            assertThrows(RuntimeException.class, () -> SocialboxFileFormat.fromBytes(changed, "secret"), "byte " + position);
        }

        byte[] notAFile = "{\"type\":\"x\"}".getBytes();
        assertThrows(IllegalArgumentException.class, () -> SocialboxFileFormat.fromBytes(notAFile, "secret"));
    }

    @Test
    public void testBlobIntegrity()
    {
        byte[] one = Cryptography.randomBytes(FileFormat.CHUNK_SIZE * 2 + 5);
        byte[] two = Cryptography.randomBytes(FileFormat.CHUNK_SIZE * 2 + 5);
        byte[] sealed = SocialboxFileFormat.of("socialbox/x-note", null, new Note("x", 1), new LinkedHashMap<>(Map.of("one",
                new SocialboxFileFormat.Blob(null, one), "two", new SocialboxFileFormat.Blob(null, two)))).toBytes("secret");
        int header = SocialboxFileFormat.peek(sealed).length();

        int first = indexOf(sealed, header, FileFormat.TAG_BLOB, 0);
        int second = indexOf(sealed, header, FileFormat.TAG_BLOB, 1);
        int chunkOne = chunkStart(sealed, first);
        int chunkTwo = chunkStart(sealed, second);
        int length = 4 + FileFormat.CHUNK_SIZE + Cryptography.SEAL_OVERHEAD;
        byte[] swapped = sealed.clone();
        System.arraycopy(sealed, chunkOne, swapped, chunkTwo, length);
        System.arraycopy(sealed, chunkTwo, swapped, chunkOne, length);
        assertVerification(VerificationException.Reason.INTEGRITY, () -> SocialboxFileFormat.fromBytes(swapped, "secret"));

        // Drop the last blob section, so the END no longer counts what is there
        int end = indexOf(sealed, header, FileFormat.TAG_END, 0);
        byte[] dropped = new byte[sealed.length - (end - second)];
        System.arraycopy(sealed, 0, dropped, 0, second);
        System.arraycopy(sealed, end, dropped, second, sealed.length - end);
        assertThrows(RuntimeException.class, () -> SocialboxFileFormat.fromBytes(dropped, "secret"));
    }

    @Test
    public void testStreaming() throws Exception
    {
        long size = 96L * 1024 * 1024 + 3;
        Path file = this.directory.resolve("big" + SocialboxFileFormat.OBJECT_EXTENSION);
        MessageDigest written = MessageDigest.getInstance("SHA-256");
        SocialboxFileFormat.write(file, "socialbox/x-note", null, Codec.encode(
                Encoding.MSGPACK, new Note("big", 2)), List.of(new Blobs.Source("data", "application/octet-stream", size,
                () -> new Generated(size, written))), List.of(FileKey.password("pw")));
        assertTrue(Files.size(file) > size);

        try(SocialboxFileFormat.Reader reader = SocialboxFileFormat.open(file, FileKey.password("pw")); InputStream in = reader.openBlob("data"))
        {
            assertEquals(new Note("big", 2), reader.object(Note.class));
            MessageDigest read = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[100_000];
            long total = 0;
            for(int count; (count = in.read(buffer)) > 0; total += count)
            {
                read.update(buffer, 0, count);
            }

            assertEquals(size, total);
            assertArrayEquals(written.digest(), read.digest());
        }
    }

    @Test
    public void testUnknownSectionsAreSkipped() throws IOException
    {
        try(MemoryChannel channel = new MemoryChannel())
        {
            SocialboxFileFormat.write(channel, "socialbox/x-note", null, Codec.encode(
                    Encoding.MSGPACK, new Note("x", 1)), List.of(), List.of());
            byte[] bytes = channel.toByteArray();
            int header = SocialboxFileFormat.peek(bytes).length();
            int end = indexOf(bytes, header, FileFormat.TAG_END, 0);
            byte[] unknown = ByteBuffer.allocate(FileFormat.FRAME + 3).put((byte) 99).putLong(3).put(new byte[]{1, 2, 3}).array();
            byte[] closing = Codec.encode(Encoding.MSGPACK, Map.of("sections", 2));
            byte[] rebuilt = ByteBuffer.allocate(end + unknown.length + FileFormat.FRAME + closing.length).put(bytes, 0, end).put(unknown)
                    .put(FileFormat.frame(FileFormat.TAG_END, closing.length)).put(closing).array();
            assertEquals(new Note("x", 1), SocialboxFileFormat.fromBytes(rebuilt, (FileKey) null).object(Note.class));
        }
    }

    @Test
    public void testSeveralLocks()
    {
        byte[] key = Cryptography.randomBytes(32);
        byte[] bytes = SocialboxFileFormat.of(SocialboxFileFormat.CONTACT, null, new Note("card", 1), null)
                .toBytes(List.of(FileKey.password("pw"), FileKey.secret("archive:1", key)));
        assertEquals(List.of("archive:1"), FileFormat.secretIds(SocialboxFileFormat.peek(bytes)));
        assertEquals("card", SocialboxFileFormat.fromBytes(bytes, "pw").object(Note.class).text());
        assertEquals("card", SocialboxFileFormat.fromBytes(bytes, FileKey.secret("archive:1", key)).object(Note.class).text());
        assertCryptography(() -> SocialboxFileFormat.fromBytes(bytes, FileKey.secret("archive:2", key)));
    }

    private static int indexOf(byte[] bytes, int header, int tag, int nth)
    {
        int position = header;
        int found = 0;
        while(position < bytes.length)
        {
            int current = bytes[position] & 0xFF;
            long length = ByteBuffer.wrap(bytes, position + 1, 8).getLong();
            if(current == tag && found++ == nth)
            {
                return position;
            }

            position += FileFormat.FRAME + (int) length;
        }

        throw new IllegalStateException("No such section");
    }

    private static int chunkStart(byte[] bytes, int section)
    {
        int descriptor = ByteBuffer.wrap(bytes, section + FileFormat.FRAME, 4).getInt();
        return section + FileFormat.FRAME + 4 + descriptor;
    }

    private static final class Generated extends InputStream
    {
        private final long size;
        private final MessageDigest digest;
        private long position;

        Generated(long size, MessageDigest digest)
        {
            this.size = size;
            this.digest = digest;
        }

        @Override
        public int read()
        {
            byte[] one = new byte[1];
            return this.read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override
        public int read(byte[] buffer, int offset, int length)
        {
            if(this.position >= this.size)
            {
                return -1;
            }

            int count = (int) Math.min(length, this.size - this.position);
            for(int i = 0; i < count; i++)
            {
                buffer[offset + i] = (byte) ((this.position + i) * 31 + 7);
            }

            this.digest.update(buffer, offset, count);
            this.position += count;
            return count;
        }
    }
}
