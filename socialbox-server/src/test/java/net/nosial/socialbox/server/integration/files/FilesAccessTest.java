package net.nosial.socialbox.server.integration.files;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FilesAccessTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testOnlyTheOwnerSees() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        FileEntry entry = this.upload(alice, 2_000);
        UUID file = entry.reference().fileUuid();
        FileInfo info = alice.client().files().getInfo(file);
        assertEquals(alice.address(), info.owner());
        assertEquals(file, info.fileUuid());

        UUID unknown = Uuids.generate();
        TestUser bob = this.register("bob", this.home);
        var anonymous = this.anonymous(this.home, TransportType.HTTP);
        var visitor = this.register("visitor", this.remote).client().forDomain(this.home);
        for(var caller : List.of(bob.client(), anonymous, visitor))
        {
            FilesUploadTest.assertSameRefusal(() -> caller.files().open(file), () -> caller.files().open(unknown));
            FilesUploadTest.assertSameRefusal(() -> caller.files().getInfo(file), () -> caller.files().getInfo(unknown));
        }

        assertArrayEquals(Files.readAllBytes(this.directory.resolve("file-2000")), alice.client().files().downloadBytes(entry.reference()));
    }

    @Test
    public void testListPages() throws IOException
    {
        TestUser alice = this.register("alice", this.remote);
        List<UUID> uploaded = new ArrayList<>();
        for(int i = 0; i < 5; i++)
        {
            uploaded.add(this.upload(alice, 300 + i).reference().fileUuid());
        }

        List<UUID> listed = new ArrayList<>();
        for(int page = 1; page <= 10; page++)
        {
            Page<FileInfo> current = alice.client().files().list(page, 2);
            assertTrue(current.items().size() <= 2);
            current.items().forEach(file -> listed.add(file.fileUuid()));
            if(!current.more())
            {
                break;
            }
        }

        assertEquals(5, listed.size());
        assertTrue(listed.containsAll(uploaded));
        assertTrue(alice.client().files().list(1_000, null).items().isEmpty());
        assertTrue(this.register("bob", this.remote).client().files().list(1, null).items().isEmpty());
    }

    @Test
    public void testDeleteOnce() throws IOException
    {
        TestUser alice = this.register("alice", this.third);
        UUID file = this.upload(alice, 500).reference().fileUuid();
        var sessions = parallel(4, index -> index == 0 ? alice.client() : this.signIn(alice.identity()));
        List<List<UUID>> deleted = parallel(4, index -> sessions.get(index).files().delete(List.of(file, Uuids.generate())));
        assertEquals(1, deleted.stream().filter(list -> list.contains(file)).count(), deleted.toString());
        assertTrue(alice.client().files().delete(List.of(file)).isEmpty());
        assertError(StandardError.NOT_FOUND, () -> alice.client().files().getInfo(file));
        assertError(StandardError.NOT_FOUND, () -> alice.client().files().open(file));
    }

    private FileEntry upload(TestUser user, int size) throws IOException
    {
        Path source = this.directory.resolve("file-" + size);
        Files.write(source, Cryptography.randomBytes(size));
        return user.client().files().upload(source, "file-" + size, "application/octet-stream", null);
    }
}
