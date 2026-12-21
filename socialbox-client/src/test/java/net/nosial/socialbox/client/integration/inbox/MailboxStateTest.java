package net.nosial.socialbox.client.integration.inbox;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.InboxMethods;
import net.nosial.socialbox.client.objects.inbox.ContactRule;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailFolder;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.MailboxState;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.Folder;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.portable.MailFileInterface;
import net.nosial.socialbox.objects.shareables.Shareable;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class MailboxStateTest extends SocialboxTestCase
{
    @Test
    public void testEverySession()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        SocialboxClient laptop = this.signIn(bob.identity());
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Report", "Attached soon"));

        MailboxEntry onPhone = bob.client().inbox().sync().getFirst();
        MailboxEntry onLaptop = laptop.inbox().sync().getFirst();
        assertEquals(onPhone.item().deliveryUuid(), onLaptop.item().deliveryUuid());
        assertTrue(onLaptop.verification().isVerified());

        Folder projects = bob.client().inbox().createFolder("Projects", null);
        bob.client().inbox().move(onPhone, projects.folderUuid());
        bob.client().inbox().setFlag(onPhone, MailFolder.FLAG_SEEN, true);
        MailboxState state = laptop.inbox().getState(onLaptop);
        assertEquals(projects.folderUuid(), state.folderUuid());
        assertTrue(state.hasFlag(MailFolder.FLAG_SEEN));
        assertEquals(1, laptop.inbox().listEntries(projects.folderUuid()).size());

        laptop.inbox().deleteForGood(List.of(onLaptop));
        bob.client().inbox().sync();
        assertTrue(bob.client().inbox().listEntries().isEmpty());
    }

    @Test
    public void testRoutingAndBlocks() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        Path source = Files.createTempFile("route", ".bin");
        Files.write(source, Cryptography.randomBytes(1_000));
        FileEntry file = alice.client().files().upload(source, "notes.bin", "application/octet-stream", null);
        alice.client().inbox().shareFiles(List.of(bob.address()), List.of(file.reference()), null);
        MailboxEntry shared = bob.client().inbox().sync().getFirst();
        assertEquals(List.of(shared), bob.client().inbox().listEntries(MailFolder.SHARED));

        bob.client().inbox().setRoute(InboxCategory.SHARE, MailFolder.ARCHIVE);
        SocialboxClient laptop = this.signIn(bob.identity());
        laptop.inbox().sync();
        assertEquals(1, laptop.inbox().listEntries(MailFolder.ARCHIVE).size());

        bob.client().inbox().setContactRule(new ContactRule(alice.address(), List.of(InboxCategory.MESSAGE), null));
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Spam", "Buy now"));
        assertTrue(bob.client().inbox().sync().isEmpty());
        assertTrue(bob.client().inbox().listEntries(MailFolder.INBOX).isEmpty());
        Files.deleteIfExists(source);
    }

    @Test
    public void testMailFile() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        Path source = Files.createTempFile("mailfile", ".bin");
        byte[] content = Cryptography.randomBytes(2_000);
        Files.write(source, content);
        FileEntry file = alice.client().files().upload(source, "notes.bin", "application/octet-stream", null);
        alice.client().inbox().send(new MailDraft(InboxMessageType.MAIL, List.of(bob.address()), null, null, "Keep this", "Archive me", null,
                Shareable.files(List.of(file.reference())), null, null, null, null));
        MailboxEntry entry = bob.client().inbox().sync().getFirst();

        byte[] exported = bob.client().inbox().exportMessage(entry, true, "correct horse");
        MailFileInterface opened = InboxMethods.importMessage(exported, "correct horse");
        assertEquals("Archive me", opened.decodeMessage().content().get("text"));
        assertArrayEquals(content, opened.files().getFirst().data());
        assertTrue(opened.verified());
        assertCryptography(() -> InboxMethods.importMessage(exported, "wrong"));

        byte[] plain = bob.client().inbox().exportMessage(entry, false, null);
        MailFileInterface clear = MailFileInterface.fromBytes(plain, null);
        byte[] altered = clear.message().clone();
        altered[altered.length - 1] ^= 1;
        assertFalse(new MailFileInterface(clear.recipient(), clear.origin(), clear.received(), clear.summary(), clear.stamp(), altered, clear.verified(),
                clear.exported(), clear.files(), clear.authors()).check());
        Files.deleteIfExists(source);
    }

    @Test
    public void testDrafts()
    {
        TestUser bob = this.register("bob", this.home);
        String id = bob.client().inbox().saveDraft(null, MailDraft.mail(List.of(bob.address()), "Note", "Remember the milk"));
        SocialboxClient laptop = this.signIn(bob.identity());
        assertEquals("Remember the milk", laptop.inbox().listDrafts().get(id).text());
        assertTrue(laptop.inbox().deleteDraft(id));
        assertNull(bob.client().inbox().listDrafts().get(id));
    }
}
