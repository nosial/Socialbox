package net.nosial.socialbox.server.integration.files;

import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.FileCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.FileStream;
import net.nosial.socialbox.enums.shareables.MediaType;
import net.nosial.socialbox.client.interfaces.TransferListenerInterface;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.Folder;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.files.FileChange;
import net.nosial.socialbox.objects.shareables.Shareable;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.objects.files.FileDownload;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.files.FileUpload;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FilesTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testContentsMatchTheReference() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        Path source = this.directory.resolve("mine.bin");
        Files.write(source, Cryptography.randomBytes(900));
        FileReference real = alice.client().files().upload(source, "mine.bin", "application/octet-stream", null).reference();
        // Every chunk opens under the key, and the contents are still not what this reference names
        FileReference other = new FileReference(real.location(), real.fileUuid(), real.key(), real.name(), real.contentType(), real.size(), real.chunkSize(),
                Cryptography.hash(new byte[]{1}));
        Path target = this.directory.resolve("out.bin");
        assertThrows(CryptographyException.class, () -> alice.client().files().downloadBytes(other));
        assertThrows(CryptographyException.class, () -> alice.client().files().download(other, target));
        assertFalse(Files.exists(target));
        assertArrayEquals(Files.readAllBytes(source), alice.client().files().downloadBytes(real));
    }

    @Test
    public void testUploadAndDownload() throws IOException
    {
        TestUser alice = this.register("alice", this.home, TransportType.HTTP);
        byte[] content = Cryptography.randomBytes(ProtocolConstant.FILES_CHUNK_SIZE.getInt() + 1234);
        Path source = this.directory.resolve("report.bin");
        Files.write(source, content);

        Folder folder = alice.client().files().createFolder("Reports", null);
        FileEntry entry = alice.client().files().upload(source, "report.bin", "application/octet-stream", folder.folderUuid());
        assertArrayEquals(content, alice.client().files().downloadBytes(entry.reference()));

        Path target = this.directory.resolve("copy.bin");
        alice.client().files().download(entry.reference(), target);
        assertArrayEquals(content, Files.readAllBytes(target));

        FileInfo stored = alice.client().files().list(1, null).items().getFirst();
        assertEquals(entry.reference().fileUuid(), stored.fileUuid());
        assertEquals(FileStatus.COMPLETE, stored.status());
        assertEquals(2, stored.chunkCount());

        SocialboxClient laptop = this.signIn(alice.identity());
        List<FileEntry> entries = laptop.files().listEntries(folder.folderUuid());
        assertEquals(1, entries.size());
        assertEquals("report.bin", entries.getFirst().reference().name());
        assertArrayEquals(content, laptop.files().downloadBytes(entries.getFirst().reference()));
    }

    @Test
    public void testLargeFile() throws IOException
    {
        long size = parseSize(System.getProperty("socialbox.tests.large", "16m"));
        TestUser alice = this.register("alice", this.home);
        Path source = this.directory.resolve("large.bin");
        MessageDigest expected = digest();
        try(OutputStream out = Files.newOutputStream(source))
        {
            byte[] block = new byte[1 << 20];
            Random random = new Random(size);
            for(long written = 0; written < size; written += block.length)
            {
                random.nextBytes(block);
                int length = (int) Math.min(block.length, size - written);
                out.write(block, 0, length);
                expected.update(block, 0, length);
            }
        }

        FileEntry entry = alice.client().files().upload(source, "large.bin", "application/octet-stream", null);
        Path target = this.directory.resolve("large.copy");
        alice.client().files().download(entry.reference(), target);
        assertEquals(size, Files.size(target));
        MessageDigest actual = digest();
        try(InputStream in = Files.newInputStream(target))
        {
            byte[] block = new byte[1 << 20];
            int read;
            while((read = in.read(block)) > 0)
            {
                actual.update(block, 0, read);
            }
        }

        assertArrayEquals(expected.digest(), actual.digest());
        alice.client().files().deleteEntry(entry);
    }

    @Test
    public void testResume() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        int chunkSize = (int) ProtocolConstant.FILES_CHUNK_SIZE.getValue();
        byte[] content = Cryptography.randomBytes(3 * chunkSize + 10);
        Path source = this.directory.resolve("resume.bin");
        Files.write(source, content);

        FileUpload upload = alice.client().files().create(chunkSize, FileCryptography.chunkCount(content.length, chunkSize),
                FileCryptography.finalChunkSealedSize(content.length, chunkSize), null);
        byte[] key = FileCryptography.generateKey();
        UUID fileUuid = upload.file().fileUuid();
        byte[] first = FileCryptography.sealChunk(key, fileUuid, 0, false, chunkSize, Arrays.copyOfRange(content, 0, chunkSize));
        assertTrue(alice.client().files().data().put(upload.transfer(), 0, first, sent -> {}));
        assertFalse(alice.client().files().data().put(upload.transfer(), 0, first, sent -> {}));
        assertEquals(3, alice.client().files().getUpload(fileUuid).missingCount());

        FileReference reference = new FileReference(alice.address().toString(), fileUuid, key, "resume.bin", "application/octet-stream",
                content.length, chunkSize, FileCryptography.digest(content, chunkSize).hash());
        FileEntry entry = new FileEntry(reference, null, null, null, false, System.currentTimeMillis(), System.currentTimeMillis(), List.of());
        alice.client().files().putEntry(entry);
        Recorder resumed = new Recorder();
        alice.client().files().resume(entry, source, resumed);
        assertArrayEquals(content, alice.client().files().downloadBytes(reference));
        assertTrue(resumed.values.getFirst() > chunkSize);
        resumed.assertFinished(content.length);
    }

    @Test
    public void testProgress() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        byte[] content = Cryptography.randomBytes(2 * ProtocolConstant.FILES_CHUNK_SIZE.getInt() + 777);
        Path source = this.directory.resolve("progress.bin");
        Files.write(source, content);

        Recorder uploaded = new Recorder();
        FileEntry entry = alice.client().files().upload(source, "progress.bin", "application/octet-stream", null, uploaded);
        uploaded.assertFinished(content.length);
        assertTrue(uploaded.values.size() > 3);

        Recorder downloaded = new Recorder();
        Path target = this.directory.resolve("progress.copy");
        alice.client().files().download(entry.reference(), target, downloaded);
        assertArrayEquals(content, Files.readAllBytes(target));
        downloaded.assertFinished(content.length);
        assertTrue(downloaded.values.size() > 3);
    }

    @Test
    public void testConcurrentTransfers() throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        int count = 6;
        List<byte[]> contents = new ArrayList<>();
        List<Path> sources = new ArrayList<>();
        for(int i = 0; i < count; i++)
        {
            byte[] content = Cryptography.randomBytes(ProtocolConstant.FILES_CHUNK_SIZE.getInt() + 1000 * (i + 1));
            Path source = this.directory.resolve("concurrent-" + i + ".bin");
            Files.write(source, content);
            contents.add(content);
            sources.add(source);
        }

        List<FileEntry> entries = new ArrayList<>();
        try(ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor())
        {
            List<Future<FileEntry>> uploads = new ArrayList<>();
            for(Path source : sources)
            {
                uploads.add(executor.submit(() -> alice.client().files().upload(source, source.getFileName().toString(), "application/octet-stream", null)));
            }

            for(Future<FileEntry> upload : uploads)
            {
                entries.add(upload.get());
            }

            List<Future<Path>> downloads = new ArrayList<>();
            for(int i = 0; i < count; i++)
            {
                FileEntry entry = entries.get(i);
                Path target = this.directory.resolve("concurrent-" + i + ".copy");
                downloads.add(executor.submit(() ->
                {
                    alice.client().files().download(entry.reference(), target);
                    return target;
                }));
            }

            for(int i = 0; i < count; i++)
            {
                assertArrayEquals(contents.get(i), Files.readAllBytes(downloads.get(i).get()));
            }
        }
    }

    private static final class Recorder implements TransferListenerInterface
    {
        private final List<Long> values = Collections.synchronizedList(new ArrayList<>());
        private final List<Long> totals = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void onProgress(long transferred, long total)
        {
            this.values.add(transferred);
            this.totals.add(total);
        }

        private void assertFinished(long size)
        {
            assertFalse(this.values.isEmpty());
            assertTrue(this.totals.stream().allMatch(total -> total == size));
            assertTrue(this.values.stream().allMatch(value -> value >= 0 && value <= size));
            assertEquals(size, this.values.getLast());
        }
    }

    private static long parseSize(String value)
    {
        String trimmed = value.trim().toLowerCase(Locale.ROOT);
        long unit = switch(trimmed.charAt(trimmed.length() - 1))
        {
            case 'k' -> 1L << 10;
            case 'm' -> 1L << 20;
            case 'g' -> 1L << 30;
            default -> 1;
        };

        return Long.parseLong(unit == 1 ? trimmed : trimmed.substring(0, trimmed.length() - 1)) * unit;
    }

    private static MessageDigest digest()
    {
        try
        {
            return MessageDigest.getInstance("SHA-256");
        }
        catch(NoSuchAlgorithmException e)
        {
            throw new IllegalStateException(e);
        }
    }

    @Test
    public void testShapes()
    {
        TestUser alice = this.register("alice", this.home);
        int chunkSize = (int) ProtocolConstant.FILES_CHUNK_SIZE.getValue();
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().files().create(chunkSize * 2, 1, 256 + 28, null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().files().create(chunkSize, 1, 300, null));
        assertError(StandardError.LIMIT_EXCEEDED, () -> alice.client().files().create(chunkSize, Long.MAX_VALUE / 2, 256 + 28, null));

        FileUpload upload = alice.client().files().create(chunkSize, 2, 256 + 28, null);
        assertError(StandardError.CHUNK_INVALID, () -> alice.client().files().data().put(upload.transfer(), 0, new byte[100], sent -> {}));
        assertError(StandardError.CHUNK_INVALID, () -> alice.client().files().data().put(upload.transfer(), 5, new byte[256 + 28], sent -> {}));
        assertError(StandardError.FILE_NOT_COMPLETE, () -> alice.client().files().complete(upload.file().fileUuid()));

        alice.client().files().data().put(upload.transfer(), 0, new byte[chunkSize + 28], sent -> {});
        alice.client().files().data().put(upload.transfer(), 1, new byte[256 + 28], sent -> {});
        assertEquals(FileStatus.COMPLETE, alice.client().files().complete(upload.file().fileUuid()).status());
        assertError(StandardError.FILE_IMMUTABLE, () -> alice.client().files().getUpload(upload.file().fileUuid()));
        assertError(StandardError.TRANSFER_INVALID, () -> alice.client().files().data().put(upload.transfer(), 1, new byte[256 + 28], sent -> {}));
    }

    @Test
    public void testAccess() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        byte[] content = Cryptography.randomBytes(1000);
        Path source = this.directory.resolve("secret.txt");
        Files.write(source, content);
        FileEntry entry = alice.client().files().upload(source, "secret.txt", "text/plain", null);
        UUID fileUuid = entry.reference().fileUuid();

        assertError(StandardError.NOT_FOUND, () -> bob.client().files().open(fileUuid));
        assertError(StandardError.NOT_FOUND, () -> bob.client().files().open(UUID.randomUUID()));
        assertTrue(bob.client().files().delete(List.of(fileUuid)).isEmpty());
        assertError(StandardError.NOT_FOUND, () -> this.anonymous(this.home, TransportType.TCP).files().open(fileUuid));

        alice.client().files().grant(fileUuid, List.of(bob.address()));
        assertEquals(1, alice.client().files().listGrants(fileUuid).size());
        assertArrayEquals(content, bob.client().files().downloadBytes(entry.reference()));

        FileDownload download = bob.client().files().open(fileUuid);
        alice.client().files().revoke(fileUuid, List.of(bob.address()));
        assertError(StandardError.TRANSFER_INVALID, () -> bob.client().files().data().get(download.transfer(), 0, 1 << 20, received -> {}));
        assertError(StandardError.NOT_FOUND, () -> bob.client().files().open(fileUuid));

        alice.client().files().deleteEntry(entry);
        assertError(StandardError.NOT_FOUND, () -> alice.client().files().open(fileUuid));
        assertTrue(alice.client().files().listEntries().isEmpty());
    }

    @Test
    public void testStream() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        int chunkSize = FileCryptography.CHUNK_SIZES[0];
        byte[] content = Cryptography.randomBytes(3 * chunkSize + 1000);
        Path source = this.directory.resolve("voice.ogg");
        Files.write(source, content);
        FileReference reference = alice.client().files().uploadToContainer(source, "voice.ogg", "audio/ogg", MediaType.VOICE, null, null, null);
        assertEquals(chunkSize, reference.chunkSize());
        try(FileStream stream = alice.client().files().stream(reference))
        {
            assertEquals(content.length, stream.size());
            assertArrayEquals(Arrays.copyOfRange(content, 0, 100), read(stream, 100));
            stream.position(2L * chunkSize - 50);
            assertArrayEquals(Arrays.copyOfRange(content, 2 * chunkSize - 50, 2 * chunkSize + 50), read(stream, 100));
            stream.position(content.length - 10);
            assertArrayEquals(Arrays.copyOfRange(content, content.length - 10, content.length), read(stream, 10));
            assertEquals(-1, stream.read(ByteBuffer.allocate(1)));
        }

        assertArrayEquals(content, alice.client().files().downloadBytes(reference));

        // Every chunk opens under the key, and the second is still not the one the index names
        FileUpload upload = alice.client().files().create(chunkSize, 4, FileCryptography.finalChunkSealedSize(content.length, chunkSize), null);
        byte[] key = FileCryptography.generateKey();
        UUID fileUuid = upload.file().fileUuid();
        FileCryptography.Digest digest = FileCryptography.digest(content, chunkSize);
        for(int i = 0; i < 3; i++)
        {
            byte[] plaintext = i == 1 ? Cryptography.randomBytes(chunkSize) : Arrays.copyOfRange(content, i * chunkSize, (i + 1) * chunkSize);
            alice.client().files().data().put(upload.transfer(), i, FileCryptography.sealChunk(key, fileUuid, i, false, chunkSize, plaintext), sent -> {});
        }

        alice.client().files().data().put(upload.transfer(), 3, FileCryptography.sealChunk(key, fileUuid, 3, true, chunkSize, digest.last()), sent -> {});
        alice.client().files().complete(fileUuid);
        FileReference swapped = new FileReference(alice.address().toString(), fileUuid, key, "swapped.ogg", "audio/ogg", content.length, chunkSize, digest.hash());
        try(FileStream stream = alice.client().files().stream(swapped))
        {
            assertArrayEquals(Arrays.copyOfRange(content, 0, 100), read(stream, 100));
            stream.position(chunkSize);
            assertThrows(CryptographyException.class, () -> stream.read(ByteBuffer.allocate(10)));
        }

        assertThrows(CryptographyException.class, () -> alice.client().files().downloadBytes(swapped));
    }

    private static byte[] read(FileStream stream, int length) throws IOException
    {
        ByteBuffer buffer = ByteBuffer.allocate(length);
        while(buffer.hasRemaining() && stream.read(buffer) >= 0)
        {
            // Reads stop at a chunk's end
        }

        return buffer.array();
    }

    @Test
    @Servers(home = FunctionSet.CHATS)
    public void testDeletionsReachTheOwner() throws IOException
    {
        TestUser alice = this.register("alice", this.home, TransportType.HTTP);
        TestUser bob = this.register("bob", this.home, TransportType.HTTP);
        bob.client().updates().set(List.of(UpdateStreams.ACCOUNT), List.of(EventType.FILES_CHANGED.getName()));
        long cursor = bob.client().updates().poll(null, null, null).streams().getFirst().cursor();

        Path source = this.directory.resolve("deleted");
        Files.write(source, Cryptography.randomBytes(800));
        UUID own = bob.client().files().upload(source, "deleted", "application/octet-stream", null).reference().fileUuid();
        bob.client().files().delete(List.of(own, own));

        ChatAddress chat = alice.client().chats().create(uniqueName("letgo"), ChatSettings.group("Let go", null)).chat();
        bob.client().chats().join(chat);
        FileReference carried = bob.client().chats().uploadFile(chat, source, "carried", "application/octet-stream");
        ChatMessage message = bob.client().chats().send(chat, new ChatContent("A file", null, Shareable.files(List.of(carried)), null, null, null, 0, null), null);
        bob.client().chats().deleteMessage(chat, message.messageUuid());

        List<FileChange> deleted = eventually(() -> deletions(bob, cursor), changes -> changes.size() >= 2);
        assertEquals(1, deleted.stream().filter(change -> change.fileUuid().equals(own)).count());
        assertEquals(1, deleted.stream().filter(change -> change.fileUuid().equals(carried.fileUuid())).count());
    }

    private static List<FileChange> deletions(TestUser user, long cursor)
    {
        List<FileChange> changes = new ArrayList<>();
        for(Object item : user.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.ACCOUNT, cursor)), null, null).streams().getFirst().items())
        {
            Event event = Codec.convert(item, Event.class);
            if(event.type() == EventType.FILES_CHANGED)
            {
                Arrays.stream(Codec.convert(event.data(), FileChange[].class)).filter(change -> change.status() == FileStatus.DELETED).forEach(changes::add);
            }
        }

        return changes;
    }
}
