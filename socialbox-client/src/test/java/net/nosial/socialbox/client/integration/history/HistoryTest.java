package net.nosial.socialbox.client.integration.history;

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.LocalHistory;
import net.nosial.socialbox.client.classes.UpdateStream;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.interfaces.FileKey;
import net.nosial.socialbox.files.archive.ArchiveRecord;
import net.nosial.socialbox.files.archive.ArchiveSet;
import net.nosial.socialbox.objects.contacts.Contact;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class HistoryTest extends SocialboxTestCase
{
    @Test
    public void testHistoryCollectsAndExports(@TempDir Path directory, @TempDir Path exports) throws Exception
    {
        TestUser alice = this.register("alice", TestServers.COFFEE, TransportType.TCP);
        TestUser bob = this.register("bob", TestServers.COFFEE, TransportType.TCP);
        try(LocalHistory history = bob.client().openHistory(directory))
        {
            UpdateStream stream = history.follow();
            alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "One", "First"));
            alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Two", "Second"));
            eventually(() -> count(history.archive(UpdateStreams.INBOX)), count -> count >= 2);
            stream.close();
        }

        SocialboxClient laptop = this.signIn(bob.identity());
        try(LocalHistory history = laptop.openHistory(directory))
        {
            assertEquals(2, count(history.archive(UpdateStreams.INBOX)));
            assertTrue(history.getCursors().get(UpdateStreams.INBOX) > 0);
            String name = history.export(UpdateStreams.INBOX, exports, "export password");
            try(ArchiveSet exported = ArchiveSet.read(exports, name, FileKey.password("export password")))
            {
                assertEquals(2, count(exported));
            }

            assertCryptography(() -> ArchiveSet.read(exports, name, FileKey.password("wrong")));
        }
    }

    @Test
    public void testHistoryReopensAfterRestart(@TempDir Path directory, @TempDir Path exports) throws Exception
    {
        TestUser alice = this.register("alice", TestServers.COFFEE, TransportType.TCP);
        TestUser bob = this.register("bob", TestServers.COFFEE, TransportType.TCP);
        // A second device's session joined after the first generation, so it reads with the account's key box
        String space = "#" + uniqueName("lounge") + "@coffee.com";
        SocialboxClient laptop = this.signIn(bob.identity());
        try(LocalHistory history = laptop.openHistory(directory))
        {
            UpdateStream stream = history.follow();
            alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "One", "First"));
            eventually(() -> count(history.archive(UpdateStreams.INBOX)), count -> count >= 1);
            history.keep(space, "m1", 1000L, Map.of("text", "hello"));
            stream.close();
        }

        var saved = laptop.exportSession(false);
        laptop.close();
        SocialboxClient restarted = this.track(SocialboxClient.restore(saved, null));
        try(LocalHistory history = restarted.openHistory(directory))
        {
            assertEquals(null, history.getProblem());
            assertTrue(history.getCursors().get(UpdateStreams.INBOX) > 0);
            assertEquals(1, count(history.archive(UpdateStreams.INBOX)));
            assertTrue(history.has(space));
            assertTrue(!history.has("#" + uniqueName("empty") + "@coffee.com"));
            String name = history.export(space, exports, null);
            try(ArchiveSet exported = ArchiveSet.read(exports, name, (FileKey) null))
            {
                assertEquals(1, count(exported));
            }
        }
    }

    @Test
    public void testHistoryAfterKeyChangeOnAnotherDevice(@TempDir Path directory) throws Exception
    {
        TestUser bob = this.register("bob", TestServers.COFFEE, TransportType.TCP);
        String space = "#" + uniqueName("lounge") + "@coffee.com";
        SocialboxClient laptop = this.signIn(bob.identity());
        try(LocalHistory history = laptop.openHistory(directory))
        {
            history.keep(space, "m1", 1000L, Map.of("text", "before the change"));
        }

        var saved = laptop.exportSession(false);
        assertTrue(saved.archiveKeys() != null && !saved.archiveKeys().isEmpty());
        laptop.close();

        // The phone leaves the laptop out of a new generation
        bob.client().rotateRootSecret(List.of(laptop.getIdentityKeyPair().publicKey()));

        SocialboxClient restarted = this.track(SocialboxClient.restore(saved, null));
        assertVerification(VerificationException.Reason.SESSION_EXCLUDED, restarted::requireKeyRing);
        try(LocalHistory history = restarted.openHistory(directory))
        {
            assertTrue(history.isUnlocked());
            assertEquals(null, history.getSetAside());
            assertEquals("before the change", history.get(space, "m1", Map.class).get("text"));
            history.keep(space, "m2", 2000L, Map.of("text", "after the change"));
        }

        var newer = restarted.exportSession(false);
        restarted.close();
        // Without kept archive keys and outside the newest generation, nothing can open the files yet
        SocialboxClient old = this.track(SocialboxClient.restore(newer.withoutArchiveKeys(), null));
        try(LocalHistory history = old.openHistory(directory))
        {
            assertTrue(!history.isUnlocked());
            assertVerification(VerificationException.Reason.SESSION_EXCLUDED, () ->
            {
                throw history.getProblem();
            });
            assertTrue(Files.exists(directory.resolve("cursors.sbx")));
            assertEquals(null, history.getSetAside());

            old.useIdentity(bob.identity());
            assertTrue(history.unlock());
            assertEquals(null, history.getProblem());
            assertEquals("after the change", history.get(space, "m2", Map.class).get("text"));
        }
    }

    @Test
    public void testForeignHistoryIsSetAside(@TempDir Path directory) throws Exception
    {
        TestUser bob = this.register("bob", TestServers.COFFEE, TransportType.TCP);
        TestUser carol = this.register("carol", TestServers.COFFEE, TransportType.TCP);
        String space = "#" + uniqueName("lounge") + "@coffee.com";
        try(LocalHistory history = bob.client().openHistory(directory))
        {
            history.keep(space, "m1", 1000L, Map.of("text", "bob's"));
        }

        Path aside;
        try(LocalHistory history = carol.client().openHistory(directory))
        {
            assertTrue(history.isUnlocked());
            aside = history.getSetAside();
            assertTrue(aside != null && Files.exists(aside.resolve("cursors.sbx")));
            assertTrue(!history.has(space));
            history.keep(space, "c1", 1000L, Map.of("text", "carol's"));
            assertEquals("carol's", history.get(space, "c1", Map.class).get("text"));
        }

        try(LocalHistory history = bob.client().openHistory(aside))
        {
            assertEquals(null, history.getSetAside());
            assertEquals("bob's", history.get(space, "m1", Map.class).get("text"));
        }
    }

    @Test
    public void testContactFile()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        byte[] card = alice.client().contacts().exportCard(alice.address(), "pw");
        Contact contact = bob.client().contacts().importCard(card, "pw");
        assertEquals(alice.address(), contact.address());
    }

    /**
     * Counts the number of non-deleted records in the specified archive set.
     *
     * @param archive the archive set to scan
     * @return the number of archive records that are not marked as deleted
     */
    private static long count(ArchiveSet archive)
    {
        List<ArchiveRecord> records = new ArrayList<>();
        archive.scan().forEach(records::add);
        return records.stream().filter(record -> !record.deleted()).count();
    }
}
