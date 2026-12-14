package net.nosial.socialbox.server.integration.files;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.files.FileEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

public class RemoteFilesTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testGrantedToAnotherDomain() throws IOException
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser john = this.register("john", TestServers.TEAPOT);
        TestUser carol = this.register("carol", TestServers.TEAPOT);
        byte[] content = Cryptography.randomBytes(3 * 65536 + 99);
        Path source = this.directory.resolve("shared.bin");
        Files.write(source, content);
        FileEntry entry = alice.client().files().upload(source, "shared.bin", "application/octet-stream", null);

        alice.client().files().grant(entry.reference().fileUuid(), List.of(john.address()));
        assertArrayEquals(content, john.client().files().downloadBytes(entry.reference()));
        assertError(StandardError.NOT_FOUND, () -> carol.client().files().downloadBytes(entry.reference()));

        SocialboxClient remote = john.client().forDomain(TestServers.COFFEE);
        assertError(StandardError.FORBIDDEN, () -> remote.files().create(ProtocolConstant.FILES_CHUNK_SIZE.getInt(), 1, 256 + 28, null));
        assertError(StandardError.NOT_FOUND, () -> remote.files().grant(entry.reference().fileUuid(), List.of(carol.address())));

        alice.client().files().revoke(entry.reference().fileUuid(), List.of(john.address()));
        assertError(StandardError.NOT_FOUND, () -> john.client().files().downloadBytes(entry.reference()));
    }

    @Test
    public void testEveryDomainInParallel()
    {
        int servers = TestServers.ALL.size();
        List<TestUser> users = parallel(servers, index -> this.register("owner", TestServers.ALL.get(index)));
        List<byte[]> contents = parallel(servers, index -> Cryptography.randomBytes(2 * 65536 + index));
        List<FileEntry> entries = parallel(servers, index ->
        {
            try
            {
                Path source = Files.write(this.directory.resolve("parallel-" + index + ".bin"), contents.get(index));
                FileEntry entry = users.get(index).client().files().upload(source, "parallel.bin", "application/octet-stream", null);
                users.get(index).client().files().grant(entry.reference().fileUuid(),
                        users.stream().map(TestUser::address).filter(address -> !address.equals(users.get(index).address())).toList());
                return entry;
            }
            catch(IOException e)
            {
                throw new UncheckedIOException(e);
            }
        });

        parallel(servers * servers, pair ->
        {
            int downloader = pair / servers;
            int owner = pair % servers;
            if(downloader != owner)
            {
                assertArrayEquals(contents.get(owner), users.get(downloader).client().files().downloadBytes(entries.get(owner).reference()));
            }

            return null;
        });
    }
}
