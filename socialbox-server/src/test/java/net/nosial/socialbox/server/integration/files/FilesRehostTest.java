package net.nosial.socialbox.server.integration.files;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.FileCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.files.FileUpload;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class FilesRehostTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testOnlyMovedAccounts() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        FileEntry entry = this.upload(alice, "stay");
        assertError(StandardError.FORBIDDEN, () -> alice.client().files().rehost(entry.reference(), this.directory.resolve("stay")));
        for(SocialboxClient caller : List.of(this.anonymous(this.home, TransportType.TCP), this.register("visitor", this.remote).client()
                .forDomain(this.home)))
        {
            assertNoAccountRefusal(() -> rehost(caller, entry.reference()));
        }
    }

    @Test
    public void testMovedAccountRehosts() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        FileEntry mine = this.upload(alice, "mine");
        FileEntry theirs = this.upload(bob, "theirs");

        // Another account that moved there first cannot take the uuid, since it does not carry its prefix
        TestUser mallory = this.register("mallory", this.home);
        PeerAddress mallorysNext = randomAddress("mallory", this.remote);
        SocialboxClient squatter = this.track(mallory.client().moving().moveTo(mallory.identity(), mallorysNext, registrationHandler(mallorysNext.domain())));
        assertError(StandardError.FORBIDDEN, () -> rehost(squatter, mine.reference()));

        PeerAddress next = randomAddress("alice", this.remote);
        SocialboxClient moved = this.track(alice.client().moving().moveTo(alice.identity(), next, registrationHandler(next.domain())));

        assertThrows(IllegalArgumentException.class, () -> moved.files().rehost(mine.reference(), this.directory.resolve("theirs")));
        moved.files().rehost(mine.reference(), this.directory.resolve("mine"));
        assertEquals(next, moved.files().getInfo(mine.reference().fileUuid()).owner());
        assertError(StandardError.CONFLICT, () -> rehost(moved, mine.reference()));

        FileReference stolen = new FileReference(this.remote, theirs.reference().fileUuid(), mine.reference().key(), "stolen", "text/plain",
                mine.reference().size(), mine.reference().chunkSize(), mine.reference().hash());
        assertError(StandardError.FORBIDDEN, () -> rehost(moved, stolen));
        assertEquals(bob.address(), bob.client().files().getInfo(theirs.reference().fileUuid()).owner());
        assertArrayEquals(Files.readAllBytes(this.directory.resolve("theirs")), bob.client().files().downloadBytes(theirs.reference()));
    }

    private static FileUpload rehost(SocialboxClient caller, FileReference reference)
    {
        int chunkSize = reference.chunkSize();
        Map<String, Object> parameters = AbstractMethods.parameters("file_uuid", reference.fileUuid(), "chunk_size", chunkSize, "chunk_count",
                FileCryptography.chunkCount(reference.size(), chunkSize), "final_size", FileCryptography.finalChunkSealedSize(reference.size(), chunkSize));
        return caller.call(StandardMethod.FILES_REHOST, parameters, FileUpload.class);
    }

    private FileEntry upload(TestUser user, String name) throws IOException
    {
        Path source = this.directory.resolve(name);
        Files.write(source, Cryptography.randomBytes(900));
        return user.client().files().upload(source, name, "application/octet-stream", null);
    }
}
