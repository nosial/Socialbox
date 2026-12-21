package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import java.util.Set;
import java.util.stream.Collectors;

@Servers(FunctionSet.INBOX)
public class InboxTest extends SocialboxTestCase
{
    @Test
    public void testLocalMail()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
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
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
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
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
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

    @Test
    public void testBlockingStrangers()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        bob.client().contacts().block(alice.address());
        assertNull(bob.client().contacts().get(alice.address()));
        assertTrue(bob.client().contacts().isBlocked(alice.address()));
        assertTrue(bob.client().contacts().blocked().contains(alice.address()));

        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Spam", "Buy now"));
        bob.client().inbox().sync();
        assertTrue(bob.client().inbox().listEntries().isEmpty());

        bob.client().contacts().unblock(alice.address());
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hello", "Sorry"));
        assertTrue(eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).stream().anyMatch(entry ->
                "Hello".equals(entry.summary().subject())));
        assertFalse(bob.client().contacts().isBlocked(alice.address()));
    }

    private static final int SENDERS = 8;
    private static final int MESSAGES = 5;

    @Test
    public void testParallelSenders()
    {
        TestUser recipient = this.register("busy", this.remote);
        List<TestUser> senders = this.registerAcross("sender", SENDERS);

        parallel(SENDERS, index ->
        {
            for(int i = 0; i < MESSAGES; i++)
            {
                senders.get(index).client().inbox().send(MailDraft.mail(List.of(recipient.address()), "Message " + i, "Body " + i));
            }

            return null;
        });

        List<MailboxEntry> entries = eventually(() ->
        {
            recipient.client().inbox().sync();
            return recipient.client().inbox().listEntries();
        }, all -> all.size() >= SENDERS * MESSAGES, 30_000L);
        assertEquals(SENDERS * MESSAGES, entries.size());
        assertTrue(entries.stream().allMatch(entry -> entry.verification().isVerified()));
        Set<String> messages = entries.stream().map(entry -> String.valueOf(entry.summary().messageUuid())).collect(Collectors.toSet());
        assertEquals(SENDERS * MESSAGES, messages.size());
    }
}
