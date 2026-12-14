package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailFolder;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.client.objects.inbox.SendResult;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class InboxTest extends SocialboxTestCase
{
    @Test
    public void testLocalMail()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        SendResult sent = alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Lunch", "Lunch at noon?"));
        assertEquals(1, sent.results().size());
        assertEquals(DeliveryStatus.DELIVERED, sent.results().getFirst().status());
        assertTrue(sent.results().getFirst().receipt().verifySignature());

        List<MailboxEntry> received = bob.client().inbox().sync();
        assertEquals(1, received.size());
        MailboxEntry entry = received.getFirst();
        assertTrue(entry.verification().isVerified(), String.valueOf(entry.verification()));
        assertEquals(alice.address(), entry.summary().from());
        assertEquals("Lunch", entry.summary().subject());

        OpenedMessage opened = bob.client().inbox().open(entry);
        assertEquals("Lunch at noon?", opened.mail().text());
        assertEquals(sent.messageUuid(), opened.message().messageUuid());

        alice.client().inbox().sync();
        List<MailboxEntry> sentFolder = alice.client().inbox().listEntries(MailFolder.SENT);
        assertEquals(1, sentFolder.size());
        assertTrue(sentFolder.getFirst().verification().isVerified());
        assertTrue(alice.client().inbox().listEntries(MailFolder.INBOX).isEmpty());
    }

    @Test
    public void testFileShare() throws IOException
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        byte[] content = Cryptography.randomBytes(70_000);
        Path source = Files.createTempFile("share", ".bin");
        Files.write(source, content);
        FileEntry file = alice.client().files().upload(source, "photos.zip", "application/zip", null);
        alice.client().inbox().shareFiles(List.of(bob.address()), List.of(file.reference()), "Holiday photos");

        MailboxEntry entry = bob.client().inbox().sync().getFirst();
        assertEquals(InboxMessageType.SHARE, entry.summary().type());
        OpenedMessage opened = bob.client().inbox().open(entry);
        assertEquals("Holiday photos", opened.message().content().get("note"));
        assertArrayEquals(content, bob.client().files().downloadBytes(opened.attachments().getFirst()));
        Files.deleteIfExists(source);
    }

    @Test
    public void testIncomingSettings()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        InboxSettings settings = bob.client().inbox().setSettings(new InboxSettings(false, true, true, true));
        assertFalse(settings.message());
        assertFalse(this.signIn(bob.identity()).inbox().getSettings().message());

        SendResult result = alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hello", "Anyone there?"));
        assertEquals(DeliveryStatus.FAILED, result.results().getFirst().status());
        assertEquals(StandardError.RECIPIENT_REJECTED.getCode(), result.results().getFirst().error());

        bob.client().inbox().send(MailDraft.mail(List.of(alice.address()), "From me", "My own copy arrives"));
        bob.client().inbox().sync();
        assertEquals(1, bob.client().inbox().listEntries(MailFolder.SENT).size());
    }
}
