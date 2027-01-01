package net.nosial.socialbox.server.integration.files;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileGrant;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FilesGrantsTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testGrantsAreSets() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        UUID file = this.upload(alice).reference().fileUuid();
        alice.client().files().grant(file, List.of(bob.address(), bob.address(), alice.address()));
        alice.client().files().grant(file, List.of(bob.address()));
        assertEquals(List.of(bob.address()), alice.client().files().listGrants(file).stream().map(FileGrant::grantee).toList());

        assertTrue(alice.client().files().revoke(file, List.of(randomAddress("nobody", this.third))));
        alice.client().files().revoke(file, List.of(bob.address()));
        alice.client().files().revoke(file, List.of(bob.address()));
        assertTrue(alice.client().files().listGrants(file).isEmpty());
    }

    @Test
    public void testParallelGrantsShareOneLimit() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        UUID file = this.upload(alice).reference().fileUuid();
        // Either half fits files_max_grants (1000), both together do not
        List<Boolean> granted = parallel(2, index ->
        {
            List<PeerAddress> peers = Stream.generate(() -> randomAddress("peer", this.remote)).limit(600).toList();
            try
            {
                return alice.client().files().grant(file, peers);
            }
            catch(SocialboxException e)
            {
                assertEquals(StandardError.LIMIT_EXCEEDED, e.getError());
                return false;
            }
        });
        assertEquals(1, granted.stream().filter(done -> done).count());
        assertEquals(600, alice.client().files().listGrants(file).size());
    }

    @Test
    public void testOnlyTheOwnerGrants() throws IOException
    {
        TestUser alice = this.register("alice", this.third);
        TestUser bob = this.register("bob", this.third);
        TestUser mallory = this.register("mallory", this.fourth);
        FileEntry entry = this.upload(alice);
        UUID file = entry.reference().fileUuid();
        alice.client().files().grant(file, List.of(bob.address()));

        for(var caller : List.of(bob.client(), mallory.client().forDomain(this.third)))
        {
            assertError(StandardError.NOT_FOUND, () -> caller.files().grant(file, List.of(mallory.address())));
            assertError(StandardError.NOT_FOUND, () -> caller.files().revoke(file, List.of(bob.address())));
            assertError(StandardError.NOT_FOUND, () -> caller.files().listGrants(file));
        }

        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().files().grant(file, List.of(PeerAddress.host(this.fourth))));
        assertEquals(List.of(bob.address()), alice.client().files().listGrants(file).stream().map(FileGrant::grantee).toList());
        assertArrayEquals(Files.readAllBytes(this.directory.resolve("granted")), bob.client().files().downloadBytes(entry.reference()));
        assertNoAccountRefusal(() -> this.anonymous(this.third, TransportType.TCP).files().listGrants(file));
    }

    @Test
    public void testExpiringGrants() throws IOException, InterruptedException
    {
        TestUser alice = this.register("alice", this.remote);
        TestUser bob = this.register("bob", this.fourth);
        FileEntry entry = this.upload(alice);
        UUID file = entry.reference().fileUuid();
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> grant(alice, file, bob.address(), System.currentTimeMillis() - 1_000));

        long expires = System.currentTimeMillis() + 3_000;
        grant(alice, file, bob.address(), expires);
        assertEquals(expires, alice.client().files().listGrants(file).getFirst().expires());
        bob.client().forDomain(this.remote).files().open(file);
        waitUntil(expires + 1_000);
        assertError(StandardError.NOT_FOUND, () -> bob.client().forDomain(this.remote).files().open(file));
    }

    @Test
    @Servers({FunctionSet.INBOX, FunctionSet.CHATS})
    public void testSpaceFilesAreNotGranted() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.remote);
        ChatAddress chat = alice.client().chats().create(uniqueName("grants"), ChatSettings.group("Grants", null)).chat();
        bob.client().chats().join(chat);
        Path source = this.directory.resolve("space");
        Files.write(source, Cryptography.randomBytes(900));
        FileReference spaceFile = bob.client().chats().uploadFile(chat, source, "space", "application/octet-stream");
        assertError(StandardError.FORBIDDEN, () -> bob.client().forDomain(this.home).files().grant(spaceFile.fileUuid(), List.of(carol.address())));
        assertError(StandardError.NOT_FOUND, () -> carol.client().forDomain(this.home).files().open(spaceFile.fileUuid()));

        UUID direct = alice.client().chats().startDirect(carol.address()).chatUuid();
        FileReference directFile = alice.client().chats().uploadDirectFile(direct, source, "direct", "application/octet-stream");
        assertTrue(alice.client().files().grant(directFile.fileUuid(), List.of(bob.address())));
        assertArrayEquals(Files.readAllBytes(source), bob.client().files().downloadBytes(directFile));
    }

    @Test
    @Servers({FunctionSet.INBOX, FunctionSet.CHATS})
    public void testExpiringGrantsOnContainerFiles() throws IOException, InterruptedException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.remote);
        UUID direct = alice.client().chats().startDirect(bob.address()).chatUuid();
        Path source = this.directory.resolve("direct");
        Files.write(source, Cryptography.randomBytes(900));
        FileReference file = alice.client().chats().uploadDirectFile(direct, source, "direct", "application/octet-stream");

        grant(alice, file.fileUuid(), carol.address(), System.currentTimeMillis() + 60_000);
        long first = alice.client().files().listGrants(file.fileUuid()).getFirst().created();
        Thread.sleep(20);
        long expires = System.currentTimeMillis() + 3_000;
        grant(alice, file.fileUuid(), carol.address(), expires);
        FileGrant regranted = alice.client().files().listGrants(file.fileUuid()).getFirst();
        assertEquals(expires, regranted.expires());
        assertTrue(regranted.created() > first);

        carol.client().forDomain(this.home).files().open(file.fileUuid());
        carol.client().forDomain(this.home).files().getInfo(file.fileUuid());
        waitUntil(expires + 1_000);
        assertError(StandardError.NOT_FOUND, () -> carol.client().forDomain(this.home).files().open(file.fileUuid()));
    }

    private static void grant(TestUser owner, UUID file, PeerAddress grantee, long expires)
    {
        owner.client().call(StandardMethod.FILES_GRANT, AbstractMethods.parameters("file_uuid", file, "grantees", List.of(grantee), "expires", expires),
                Boolean.class);
    }

    private FileEntry upload(TestUser user) throws IOException
    {
        Path source = this.directory.resolve("granted");
        Files.write(source, Cryptography.randomBytes(700));
        return user.client().files().upload(source, "granted", "application/octet-stream", null);
    }
}
