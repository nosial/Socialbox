package net.nosial.socialbox.client.integration.inbox;

import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.Witness;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.InboxCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.Deliveries;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.MessageVerification;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.inbox.InboxStamp;
import net.nosial.socialbox.objects.inbox.MailContent;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import net.nosial.socialbox.objects.shareables.Shareable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class InboxVerificationTest extends SocialboxTestCase
{
    @Test
    public void testForgedSender()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser mallory = this.register("mallory", this.home);
        TestUser bob = this.register("bob", this.home);

        Generation generation = mallory.client().resolveAccountState(bob.address()).getCurrentGeneration();
        UUID id = Uuids.generate();
        Message message = new Message(InboxMessageType.MAIL, id, id, alice.address(), List.of(bob.address()), null, null, "Wire money", 1, null, null,
                Codec.toMap(new MailContent("Urgent")), null, null);
        Delivery forged = InboxCryptography.seal(alice.address(), mallory.client().getIdentityKeyPair(), bob.address(), generation.encryptionKey(),
                generation.number(), new MessageSummary(InboxMessageType.MAIL, alice.address(), "Wire money", 1, "Urgent", 0, id, id, null, null), message, mallory.client().transparency().witness(bob.address(), null));
        assertEquals(DeliveryStatus.DELIVERED, mallory.client().inbox().send(List.of(forged)).getFirst().status());

        MailboxEntry entry = bob.client().inbox().sync().getFirst();
        assertEquals(MessageVerification.Status.INVALID, entry.verification().status());
    }

    @Test
    public void testForwardedAsOriginal()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.home);
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "For Bob only", "Secret"));
        MailboxEntry received = bob.client().inbox().sync().getFirst();
        InboxCryptography.OpenedSummary summary = InboxCryptography.openSummary(received.messageKey(), received.item().deliveryUuid(), received.item().summary());
        byte[] body = InboxCryptography.openBody(received.messageKey(), received.item().deliveryUuid(),
                bob.client().inbox().get(List.of(received.item().itemUuid())).getFirst().body()).encoded();

        Generation generation = bob.client().resolveAccountState(carol.address()).getCurrentGeneration();
        for(UUID deliveryUuid : List.of(received.item().deliveryUuid(), Uuids.generate()))
        {
            Delivery forwarded = Deliveries.forge(carol.address(), generation.encryptionKey(), generation.number(), deliveryUuid, summary.encoded(), body,
                    summary.stamp());
            bob.client().inbox().send(List.of(forwarded));
        }

        List<MailboxEntry> atCarol = carol.client().inbox().sync();
        assertEquals(2, atCarol.size());
        assertTrue(atCarol.stream().allMatch(entry -> entry.verification().status() == MessageVerification.Status.INVALID));
    }

    @Test
    public void testReplayAndTampering()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        Generation generation = alice.client().resolveAccountState(bob.address()).getCurrentGeneration();
        UUID id = Uuids.generate();
        Message message = new Message(InboxMessageType.MAIL, id, id, alice.address(), List.of(bob.address()), null, null, "Once", 5, null, null,
                Map.of(), null, null);
        MessageSummary summary = new MessageSummary(InboxMessageType.MAIL, alice.address(), "Once", 5, null, 0, id, id, null, null);
        Delivery delivery = InboxCryptography.seal(alice.address(), alice.client().getIdentityKeyPair(), bob.address(), generation.encryptionKey(),
                generation.number(), summary, message, alice.client().transparency().witness(bob.address(), null));
        DeliveryResult first = alice.client().inbox().send(List.of(delivery)).getFirst();
        DeliveryResult second = alice.client().inbox().send(List.of(delivery)).getFirst();
        assertEquals(first.receipt().received(), second.receipt().received());
        assertEquals(1, bob.client().inbox().sync().size());

        // A stamp over other summary bytes
        UUID deliveryUuid = Uuids.generate();
        byte[] summaryBytes = Codec.encode(Encoding.MSGPACK, summary);
        byte[] bodyBytes = Codec.encode(Encoding.MSGPACK, message);
        SigningKeyPair session = alice.client().getIdentityKeyPair();
        InboxStamp stamp = InboxStamp.create(alice.address(), bob.address(), deliveryUuid, id, InboxCategory.MESSAGE, Cryptography.hash(new byte[]{1}),
                Cryptography.hash(bodyBytes), 5, alice.client().transparency().witness(bob.address(), null), session);
        alice.client().inbox().send(List.of(Deliveries.forge(bob.address(), generation.encryptionKey(), generation.number(), deliveryUuid, summaryBytes, bodyBytes, stamp)));
        List<MailboxEntry> latest = bob.client().inbox().sync();
        assertEquals(MessageVerification.Status.INVALID, latest.getFirst().verification().status());
    }

    @Test
    public void testForeignAttachmentHosts()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        FileReference elsewhere = new FileReference("carol@" + this.remote, UUID.randomUUID(), new byte[32], "x", "text/plain", 1, 262144, new byte[32]);
        assertThrows(IllegalArgumentException.class, () -> alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "x", "x").withAttachments(List.of(elsewhere))));

        Generation generation = alice.client().resolveAccountState(bob.address()).getCurrentGeneration();
        UUID id = Uuids.generate();
        Message message = new Message(InboxMessageType.MAIL, id, id, alice.address(), List.of(bob.address()), null, null, "x", System.currentTimeMillis(), null, null,
                Codec.toMap(new MailContent("x")), Shareable.files(List.of(elsewhere)), null);
        alice.client().inbox().send(List.of(InboxCryptography.seal(alice.address(), alice.client().getIdentityKeyPair(), bob.address(),
                generation.encryptionKey(), generation.number(), new MessageSummary(InboxMessageType.MAIL, alice.address(), "x", message.time(), "x", 1, id, id, null, null),
                message, alice.client().transparency().witness(bob.address(), null))));
        MailboxEntry entry = bob.client().inbox().sync().getFirst();
        assertTrue(entry.verification().isVerified(), String.valueOf(entry.verification()));
        assertTrue(bob.client().inbox().open(entry).attachments().isEmpty());
    }

    @Test
    public void testWitnessRevealsSplitView()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hi", "Genuine"));
        // Bob may be on another domain, where the mail arrives through the outbox
        MailboxEntry genuine = eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty()).getFirst();
        assertEquals(MessageVerification.Status.VERIFIED, genuine.verification().status());

        AccountState state = alice.client().resolveAccountState(bob.address());
        Generation generation = state.getCurrentGeneration();
        UUID id = Uuids.generate();
        Message message = new Message(InboxMessageType.MAIL, id, id, alice.address(), List.of(bob.address()), null, null, "Hello", System.currentTimeMillis(), null, null,
                Codec.toMap(new MailContent("Hello")), null, null);
        Witness honest = alice.client().transparency().witness(bob.address(), state);
        Witness split = new Witness(honest.author(), new AccountLogHead(state.getSeq(), Cryptography.hash(new byte[]{7})), honest.authorSize(),
                honest.authorRoot(), honest.peerSize(), honest.peerRoot());
        Delivery delivery = InboxCryptography.seal(alice.address(), alice.client().getIdentityKeyPair(), bob.address(), generation.encryptionKey(),
                generation.number(), new MessageSummary(InboxMessageType.MAIL, alice.address(), "Hello", message.time(), "Hello", 0, id, id, null, null), message, split);
        List<DeliveryResult> results = alice.client().inbox().send(List.of(delivery));
        assertTrue(results.stream().noneMatch(result -> result.status() == DeliveryStatus.FAILED), results.toString());

        List<MailboxEntry> seen = new ArrayList<>();
        MailboxEntry forked = eventually(() ->
        {
            seen.addAll(bob.client().inbox().sync());
            return seen.stream().filter(entry -> entry.item().deliveryUuid().equals(delivery.deliveryUuid())).findFirst().orElse(null);
        }, entry -> entry != null);
        assertTrue(forked.summary() != null, "The forked mail does not open: " + forked.verification());
        assertEquals(MessageVerification.Status.WITNESS_INVALID, forked.verification().status(), forked.verification().toString());
    }

    @Test
    public void testMailDatedBeforeARevocation()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser mallory = this.register("mallory", this.home);
        SocialboxClient retired = this.signIn(alice.identity());
        SocialboxClient stolen = this.signIn(alice.identity());
        Generation generation = alice.client().resolveAccountState(bob.address()).getCurrentGeneration();
        Witness witness = alice.client().transparency().witness(bob.address(), null);
        long signed = System.currentTimeMillis();

        alice.client().revokeSession(alice.identity(), retired.getIdentityKeyPair().publicKey(), false);
        alice.client().revokeSession(alice.identity(), stolen.getIdentityKeyPair().publicKey(), true);
        Delivery fromRetired = signedAs(alice, retired.getIdentityKeyPair(), bob, generation, signed, witness);
        Delivery fromStolen = signedAs(alice, stolen.getIdentityKeyPair(), bob, generation, signed, witness);
        mallory.client().inbox().send(List.of(fromRetired, fromStolen));

        List<MailboxEntry> entries = bob.client().inbox().sync();
        MailboxEntry kept = entries.stream().filter(entry -> entry.item().deliveryUuid().equals(fromRetired.deliveryUuid())).findFirst().orElseThrow();
        MailboxEntry forged = entries.stream().filter(entry -> entry.item().deliveryUuid().equals(fromStolen.deliveryUuid())).findFirst().orElseThrow();
        assertTrue(kept.verification().isVerified(), "A retired session's mail counts up to its revocation: " + kept.verification());
        assertFalse(forged.verification().isVerified(), "A thief chooses the time, so a compromised session's mail never counts for a device that " +
                "learns of the revocation first: " + forged.verification());
    }

    private static Delivery signedAs(TestUser author, SigningKeyPair session, TestUser recipient, Generation generation, long time, Witness witness)
    {
        UUID id = Uuids.generate();
        Message message = new Message(InboxMessageType.MAIL, id, id, author.address(), List.of(recipient.address()), null, null, "Dated", time, null, null,
                Codec.toMap(new MailContent("Dated")), null, null);
        return InboxCryptography.seal(author.address(), session, recipient.address(), generation.encryptionKey(), generation.number(),
                new MessageSummary(InboxMessageType.MAIL, author.address(), "Dated", time, "Dated", 0, id, id, null, null), message, witness);
    }
}
