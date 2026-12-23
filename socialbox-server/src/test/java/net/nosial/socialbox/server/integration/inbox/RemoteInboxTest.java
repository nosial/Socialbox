package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.client.objects.inbox.SendResult;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

@Servers(FunctionSet.INBOX)
public class RemoteInboxTest extends SocialboxTestCase
{
    @TempDir
    Path directory;

    @Test
    public void testAcrossDomains() throws IOException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        TestUser carol = this.register("carol", this.remote);
        byte[] content = Cryptography.randomBytes(2 * 65536 + 5);
        Path source = this.directory.resolve("plan.pdf");
        Files.write(source, content);
        FileEntry file = alice.client().files().upload(source, "plan.pdf", "application/pdf", null);

        MailDraft draft = MailDraft.mail(List.of(john.address()), "The plan", "See attached").withRecipients(List.of(john.address()), null,
                List.of(carol.address())).withAttachments(List.of(file.reference()));
        SendResult sent = alice.client().inbox().send(draft);
        assertTrue(sent.results().stream().allMatch(result -> result.status() == DeliveryStatus.QUEUED));

        MailboxEntry atJohn = eventually(() -> john.client().inbox().sync(), entries -> !entries.isEmpty()).getFirst();
        assertTrue(atJohn.verification().isVerified(), String.valueOf(atJohn.verification()));
        assertEquals(this.home, atJohn.item().origin());
        OpenedMessage forJohn = john.client().inbox().open(atJohn);
        assertTrue(forJohn.message().bcc().isEmpty());
        assertEquals(1, forJohn.attachments().size());
        FileReference attachment = forJohn.attachments().getFirst();
        assertArrayEquals(content, john.client().files().downloadBytes(attachment));

        MailboxEntry atCarol = eventually(() -> carol.client().inbox().sync(), entries -> !entries.isEmpty()).getFirst();
        OpenedMessage forCarol = carol.client().inbox().open(atCarol);
        assertEquals(List.of(carol.address()), forCarol.message().bcc());
        assertArrayEquals(content, carol.client().files().downloadBytes(forCarol.attachments().getFirst()));

        List<UUID> ids = sent.results().stream().map(DeliveryResult::deliveryUuid).toList();
        List<DeliveryResult> outcomes = eventually(() -> alice.client().inbox().listDeliveries(ids),
                results -> results.size() == 2 && results.stream().allMatch(result -> result.status() == DeliveryStatus.DELIVERED));
        for(DeliveryResult outcome : outcomes)
        {
            assertTrue(outcome.receipt().verifySignature());
            assertTrue(alice.client().getResolver().isTrustedKey(this.remote, outcome.receipt().hostKey()));
        }

        alice.client().files().deleteEntry(file);
        assertError(StandardError.NOT_FOUND, () -> john.client().files().downloadBytes(attachment));
    }

    @Test
    public void testEveryServerPair()
    {
        int servers = this.servers.size();
        List<TestUser> senders = parallel(servers, index -> this.register("sender", this.servers.get(index)));
        List<TestUser> recipients = parallel(servers, index -> this.register("recipient", this.servers.get(index)));

        List<SendResult> sent = parallel(servers, index ->
        {
            List<TestUser> foreign = recipients.stream().filter(recipient -> !recipient.address().domain().equals(this.servers.get(index))).toList();
            return senders.get(index).client().inbox().send(MailDraft.mail(foreign.stream().map(TestUser::address).toList(), "Hello", "From " + this.servers.get(index)));
        });

        parallel(servers, index ->
        {
            TestUser recipient = recipients.get(index);
            List<MailboxEntry> entries = eventually(() -> recipient.client().inbox().sync(), all -> all.size() >= servers - 1, 30_000L);
            assertEquals(servers - 1, entries.size());
            assertTrue(entries.stream().allMatch(entry -> entry.verification().isVerified()));
            assertEquals(this.servers.stream().filter(domain -> !domain.equals(this.servers.get(index))).sorted().toList(),
                    entries.stream().map(entry -> entry.item().origin()).sorted().toList());
            return null;
        });

        parallel(servers, index ->
        {
            TestUser sender = senders.get(index);
            List<UUID> ids = sent.get(index).results().stream().map(DeliveryResult::deliveryUuid).toList();
            List<DeliveryResult> outcomes = eventually(() -> sender.client().inbox().listDeliveries(ids),
                    results -> results.size() == servers - 1 && results.stream().allMatch(result -> result.status() == DeliveryStatus.DELIVERED), 30_000L);
            for(DeliveryResult outcome : outcomes)
            {
                assertTrue(outcome.receipt().verifySignature());
            }

            return null;
        });
    }

    @Test
    public void testReadReceiptAcrossDomains()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        SendResult sent = alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Read me", "Please").withReadReceipt(true));

        MailboxEntry atBob = eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).getFirst();
        assertTrue(bob.client().inbox().sendReadReceipt(bob.client().inbox().open(atBob)));
        assertFalse(bob.client().inbox().sendReadReceipt(bob.client().inbox().open(atBob)));

        MailboxEntry own = eventually(() -> alice.client().inbox().sync().stream().filter(entry -> sent.sentDeliveryUuid().equals(entry.item().deliveryUuid()))
                .findFirst().orElse(null), entry -> entry != null);
        eventually(() ->
        {
            alice.client().inbox().sync();
            return alice.client().inbox().getReadReceipts(own).read();
        }, read -> read.containsKey(bob.address().toString()));
    }

    @Test
    public void testUnknownRecipient()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        SendResult sent = alice.client().inbox().send(MailDraft.mail(List.of(john.address()), "Hi", "Hello"));
        eventually(() -> alice.client().inbox().listDeliveries(List.of(sent.results().getFirst().deliveryUuid())),
                results -> results.getFirst().status() == DeliveryStatus.DELIVERED);

        assertError(StandardError.PEER_NOT_FOUND, () -> alice.client().inbox().send(MailDraft.mail(List.of(randomAddress("ghost", this.remote)),
                "Hi", "Anyone?")));
    }
}
