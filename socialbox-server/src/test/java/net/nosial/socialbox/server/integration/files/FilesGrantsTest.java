package net.nosial.socialbox.server.integration.files;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileGrant;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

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
