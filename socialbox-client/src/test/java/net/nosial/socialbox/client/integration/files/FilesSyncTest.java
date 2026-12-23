package net.nosial.socialbox.client.integration.files;

import java.nio.charset.StandardCharsets;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.FilesMethods;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.Folder;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileGrant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.FILES)
public class FilesSyncTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testEmptyTrashKeepsRestoredFiles() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        SocialboxClient tablet = this.signIn(alice.identity());
        Path source = this.write("kept", 2_000);
        FileEntry entry = alice.client().files().upload(source, "kept", "application/octet-stream", null);
        FileEntry other = alice.client().files().upload(this.write("gone", 500), "gone", "application/octet-stream", null);
        alice.client().files().setTrashed(entry, true);
        alice.client().files().setTrashed(other, true);
        assertEquals(2, alice.client().files().listTrash().size());

        tablet.files().setTrashed(tablet.files().getEntry(this.home, entry.reference().fileUuid()), false);
        assertEquals(1, alice.client().files().emptyTrash());

        FileEntry restored = alice.client().files().getEntry(this.home, entry.reference().fileUuid());
        assertNotNull(restored);
        assertFalse(restored.isTrashed());
        assertArrayEquals(Files.readAllBytes(source), alice.client().files().downloadBytes(entry.reference()));
        assertNull(tablet.files().getEntry(this.home, other.reference().fileUuid()));
        assertTrue(alice.client().files().list(1, null).items().stream().noneMatch(file -> file.fileUuid().equals(other.reference().fileUuid())));
    }

    @Test
    public void testReconcile() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        FileEntry kept = alice.client().files().upload(this.write("kept", 700), "kept", "application/octet-stream", null);
        FileEntry deleted = alice.client().files().upload(this.write("deleted", 700), "deleted", "application/octet-stream", null);
        FileEntry unnamed = alice.client().files().upload(this.write("unnamed", 700), "unnamed", "application/octet-stream", null);
        alice.client().files().delete(List.of(deleted.reference().fileUuid()));
        alice.client().sync().delete(FilesMethods.ENTRIES, this.home + "/" + unnamed.reference().fileUuid());

        FilesMethods.Reconciliation found = alice.client().files().reconcile();
        assertEquals(List.of(deleted.reference().fileUuid()), found.missing().stream().map(entry -> entry.reference().fileUuid()).toList());
        assertEquals(List.of(unnamed.reference().fileUuid()), found.unnamed().stream().map(file -> file.fileUuid()).toList());
        assertNotNull(alice.client().files().getEntry(this.home, deleted.reference().fileUuid()));
        assertNotNull(alice.client().files().getEntry(this.home, kept.reference().fileUuid()));
        assertEquals(1, alice.client().files().reconcile().missing().size());
    }

    @Test
    public void testDeleteFolderTrashesEverything() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        SocialboxClient tablet = this.signIn(alice.identity());
        Folder outer = alice.client().files().createFolder("Outer", null);
        Folder inner = alice.client().files().createFolder("Inner", outer.folderUuid());
        FileEntry top = alice.client().files().upload(this.write("top", 300), "top", "application/octet-stream", null);
        FileEntry first = alice.client().files().upload(this.write("first", 300), "first", "application/octet-stream", outer.folderUuid());
        FileEntry second = alice.client().files().upload(this.write("second", 300), "second", "application/octet-stream", inner.folderUuid());

        alice.client().files().deleteFolder(outer);
        assertTrue(tablet.files().listFolders().isEmpty());
        for(FileEntry entry : List.of(first, second))
        {
            FileEntry seen = tablet.files().getEntry(this.home, entry.reference().fileUuid());
            assertTrue(seen.isTrashed());
            assertNull(seen.folderUuid());
        }

        assertFalse(tablet.files().getEntry(this.home, top.reference().fileUuid()).isTrashed());
        assertEquals(List.of(top.reference().fileUuid()), tablet.files().listEntries(null).stream().map(entry -> entry.reference().fileUuid()).toList());
    }

    @Test
    @Servers(value = FunctionSet.INBOX, home = FunctionSet.FILES)
    public void testKeepersRefuseWhoseAccessWasTakenBack() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.home);
        Path source = this.write("shared", 2_000);
        FileEntry entry = alice.client().files().upload(source, "shared", "application/octet-stream", null);
        UUID file = entry.reference().fileUuid();
        List.of(bob, carol).forEach(peer -> alice.client().contacts().remember(peer.address()));
        alice.client().files().grant(file, List.of(bob.address(), carol.address()));
        alice.client().files().revoke(file, List.of(bob.address()));
        SocialboxClient keeper = this.signIn(alice.identity());
        keeper.files().keep(this.directory.resolve("copies"));
        assertTrue(keeper.files().updateCopies().isEmpty());

        bob.client().files().request(entry.reference());
        carol.client().files().request(entry.reference());
        eventually(() ->
        {
            keeper.inbox().sync();
            return keeper.inbox().listEntries();
        }, entries -> entries.stream().noneMatch(mail -> mail.summary() != null && mail.summary().type() == InboxMessageType.FILE_REQUEST));
        assertEquals(List.of(carol.address()), alice.client().files().listGrants(file).stream().map(FileGrant::grantee).toList());

        alice.client().files().grant(file, List.of(bob.address()));
        assertTrue(alice.client().files().getEntry(this.home, file).refused().isEmpty());
        assertArrayEquals(Files.readAllBytes(source), bob.client().files().downloadBytes(entry.reference()));
    }

    @Test
    public void testKeepersHoldEveryFile() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        Path copies = this.directory.resolve("copies");
        Path source = this.write("precious", 70_000);
        FileEntry entry = alice.client().files().upload(source, "precious", "application/octet-stream", null);
        FileEntry deleted = alice.client().files().upload(this.write("junk", 300), "junk", "application/octet-stream", null);
        SocialboxClient phone = this.signIn(alice.identity());
        phone.maintainSessions();
        assertFalse(phone.hasKeeper());

        alice.client().files().keep(copies);
        assertTrue(alice.client().files().updateCopies().isEmpty());
        alice.client().maintainSessions();
        assertTrue(eventually(phone::hasKeeper, held -> held));

        Path target = this.directory.resolve("restored");
        assertTrue(alice.client().files().restoreCopy(entry.reference(), target));
        assertArrayEquals(Files.readAllBytes(source), Files.readAllBytes(target));
        for(byte[] copy : contents(copies))
        {
            assertFalse(new String(copy, StandardCharsets.ISO_8859_1).contains(new String(Files.readAllBytes(source), 0, 64, StandardCharsets.ISO_8859_1)));
        }

        bob.client().files().keep(copies);
        assertTrue(bob.client().files().updateCopies().isEmpty());
        assertEquals(2, contents(copies).size());

        alice.client().files().setTrashed(deleted, true);
        assertTrue(alice.client().files().updateCopies().isEmpty());
        assertEquals(2, contents(copies).size());
        alice.client().files().emptyTrash();
        assertTrue(alice.client().files().updateCopies().isEmpty());
        assertEquals(1, contents(copies).size());

        Path copy = files(copies).getFirst();
        byte[] damaged = Files.readAllBytes(copy);
        damaged[damaged.length / 2] ^= 1;
        Files.write(copy, damaged);
        assertFalse(alice.client().files().restoreCopy(entry.reference(), target));
        assertFalse(Files.exists(target));
        assertTrue(alice.client().files().updateCopies().isEmpty());
        assertTrue(alice.client().files().restoreCopy(entry.reference(), target));
    }

    private static List<Path> files(Path directory) throws IOException
    {
        try(var paths = Files.walk(directory))
        {
            return paths.filter(Files::isRegularFile).toList();
        }
    }

    private static List<byte[]> contents(Path directory) throws IOException
    {
        List<byte[]> contents = new java.util.ArrayList<>();
        for(Path path : files(directory))
        {
            contents.add(Files.readAllBytes(path));
        }

        return contents;
    }

    private Path write(String name, int size) throws IOException
    {
        Path path = this.directory.resolve(name);
        Files.write(path, Cryptography.randomBytes(size));
        return path;
    }
}
