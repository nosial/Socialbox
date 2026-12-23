package net.nosial.socialbox.classes.cryptography;

import static net.nosial.socialbox.ErrorAssert.assertCryptography;

import net.nosial.socialbox.objects.shareables.Shareable;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.contacts.ReachPassType;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.InboxReceipt;
import net.nosial.socialbox.objects.inbox.InboxStamp;
import net.nosial.socialbox.objects.inbox.MailContent;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.Witness;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class InboxCryptographyTest
{
    private static final Witness WITNESS = new Witness(new AccountLogHead(0, new byte[32]), null, 0, null, 0, null);
    private static final PeerAddress ALICE = PeerAddress.parse("alice@coffee.com");
    private static final PeerAddress JOHN = PeerAddress.parse("john@teapot.com");
    private static final PeerAddress CAROL = PeerAddress.parse("carol@teapot.com");

    @Test
    public void testRoundTrip()
    {
        SigningKeyPair session = SigningKeyPair.generate();
        KeyExchangeKeyPair john = KeyExchangeKeyPair.generate();
        Message message = message();
        Delivery delivery = InboxCryptography.seal(ALICE, session, JOHN, john.publicKey(), 3, summary(message), message, WITNESS);

        assertEquals(Delivery.SEALED_KEY_LENGTH, delivery.key().wrappedKey().length);
        assertTrue(SyncCryptography.isWellFormedSealedValue(delivery.summary().length, 64 * 1024));
        assertTrue(SyncCryptography.isWellFormedSealedValue(delivery.body().length, 1024 * 1024));

        byte[] key = InboxCryptography.openKey(JOHN, delivery.deliveryUuid(), 3, delivery.key(), john);
        InboxCryptography.OpenedSummary summary = InboxCryptography.openSummary(key, delivery.deliveryUuid(), delivery.summary());
        InboxStamp stamp = summary.stamp();
        assertTrue(stamp.verifySignature());
        assertEquals(ALICE, stamp.sender());
        assertEquals(JOHN, stamp.recipient());
        assertEquals(session.publicKey(), stamp.signer());
        assertEquals(delivery.deliveryUuid(), stamp.deliveryUuid());
        assertArrayEquals(Cryptography.hash(summary.encoded()), stamp.summarySha256());

        InboxCryptography.OpenedBody body = InboxCryptography.openBody(key, delivery.deliveryUuid(), delivery.body());
        assertArrayEquals(Cryptography.hash(body.encoded()), stamp.bodySha256());
        assertEquals("Hello", Codec.convert(body.message().content(), MailContent.class).text());
        assertEquals(1, body.message().attachments().size());
    }

    @Test
    public void testLargestSummaryFits()
    {
        SigningKeyPair session = SigningKeyPair.generate();
        String label = "a".repeat(63) + ".";
        String domain = label + label + label + "a".repeat(61);
        PeerAddress sender = PeerAddress.parse("a".repeat(32) + "@" + domain);
        PeerAddress recipient = PeerAddress.parse("b".repeat(32) + "@" + domain);
        TrustGrant grant = TrustGrant.create(sender, recipient, List.of(TrustScope.values()), Long.MAX_VALUE, session);
        ReachPass pass = ReachPass.create(Cryptography.randomBytes(32), ReachPassType.CONTACT, grant.grantUuid(), grant);
        AccountLogHead head = new AccountLogHead(4_095, Cryptography.randomBytes(32));
        Witness witness = new Witness(head, head, Long.MAX_VALUE, Cryptography.randomBytes(32), Long.MAX_VALUE, Cryptography.randomBytes(32));
        UUID id = Uuids.generate();
        Message message = new Message(InboxMessageType.MAIL, id, id, sender, List.of(recipient), null, null, null, 1234, null, null,
                Codec.toMap(new MailContent("Hello")), null, null);
        // The longest subject and snippet a client puts in a summary, of characters that take the most bytes
        MessageSummary summary = new MessageSummary(InboxMessageType.MAIL, sender, "\u6f22".repeat(500), 1234, "\u6f22".repeat(160), 50, id, id, null, pass);
        Delivery delivery = InboxCryptography.seal(sender, session, recipient, KeyExchangeKeyPair.generate().publicKey(), 1, summary, message, witness);
        assertTrue(delivery.summary().length <= ProtocolConstant.INBOX_MAX_SUMMARY_SIZE.getValue(), delivery.summary().length + " bytes");
    }

    @Test
    public void testOnlyForTheRecipient()
    {
        SigningKeyPair session = SigningKeyPair.generate();
        KeyExchangeKeyPair john = KeyExchangeKeyPair.generate();
        Message message = message();
        Delivery first = InboxCryptography.seal(ALICE, session, JOHN, john.publicKey(), 1, summary(message), message, WITNESS);
        Delivery second = InboxCryptography.seal(ALICE, session, JOHN, john.publicKey(), 1, summary(message), message, WITNESS);

        assertCryptography(() -> InboxCryptography.openKey(JOHN, first.deliveryUuid(), 1, first.key(), KeyExchangeKeyPair.generate()));
        assertCryptography(() -> InboxCryptography.openKey(JOHN, first.deliveryUuid(), 2, first.key(), john));
        assertCryptography(() -> InboxCryptography.openKey(JOHN, second.deliveryUuid(), 1, first.key(), john));
        assertCryptography(() -> InboxCryptography.openKey(CAROL, first.deliveryUuid(), 1, first.key(), john));

        byte[] key = InboxCryptography.openKey(JOHN, first.deliveryUuid(), 1, first.key(), john);
        assertCryptography(() -> InboxCryptography.openSummary(key, second.deliveryUuid(), first.summary()));
        assertCryptography(() -> InboxCryptography.openBody(key, first.deliveryUuid(), second.body()));
    }

    @Test
    public void testForwardingAsOriginalFails()
    {
        SigningKeyPair session = SigningKeyPair.generate();
        KeyExchangeKeyPair john = KeyExchangeKeyPair.generate();
        Message message = message();
        Delivery delivery = InboxCryptography.seal(ALICE, session, JOHN, john.publicKey(), 1, summary(message), message, WITNESS);
        byte[] key = InboxCryptography.openKey(JOHN, delivery.deliveryUuid(), 1, delivery.key(), john);
        InboxStamp opened = InboxCryptography.openSummary(key, delivery.deliveryUuid(), delivery.summary()).stamp();
        InboxStamp stamp = Codec.decode(Encoding.MSGPACK, Codec.encode(Encoding.MSGPACK, opened), InboxStamp.class);
        assertTrue(stamp.verifySignature());

        InboxStamp redirected = new InboxStamp(stamp.sender(), CAROL, stamp.deliveryUuid(), stamp.messageUuid(), stamp.category(), stamp.summarySha256(),
                stamp.bodySha256(), stamp.time(), stamp.witness(), stamp.signer(), stamp.signature());
        assertFalse(redirected.verifySignature());

        UUID otherId = Uuids.generate();
        InboxStamp moved = new InboxStamp(stamp.sender(), stamp.recipient(), otherId, stamp.messageUuid(), stamp.category(), stamp.summarySha256(),
                stamp.bodySha256(), stamp.time(), stamp.witness(), stamp.signer(), stamp.signature());
        assertFalse(moved.verifySignature());
    }

    @Test
    public void testCategoryIsSigned()
    {
        SigningKeyPair session = SigningKeyPair.generate();
        KeyExchangeKeyPair john = KeyExchangeKeyPair.generate();
        Message message = message();
        Delivery delivery = InboxCryptography.seal(ALICE, session, JOHN, john.publicKey(), 1, summary(message), message, WITNESS);
        assertEquals(InboxCategory.MESSAGE, delivery.category());

        byte[] key = InboxCryptography.openKey(JOHN, delivery.deliveryUuid(), 1, delivery.key(), john);
        InboxStamp stamp = InboxCryptography.openSummary(key, delivery.deliveryUuid(), delivery.summary()).stamp();
        assertEquals(InboxCategory.MESSAGE, stamp.category());
        assertTrue(stamp.verifySignature());

        InboxStamp moved = new InboxStamp(stamp.sender(), stamp.recipient(), stamp.deliveryUuid(), stamp.messageUuid(), InboxCategory.NOTIFICATION,
                stamp.summarySha256(), stamp.bodySha256(), stamp.time(), stamp.witness(), stamp.signer(), stamp.signature());
        assertFalse(moved.verifySignature());
    }

    @Test
    public void testHostStampsOnlyNotifications()
    {
        SigningKeyPair host = SigningKeyPair.generate();
        PeerAddress sender = PeerAddress.host("example.com");
        byte[] hash = new byte[32];
        InboxStamp notification = InboxStamp.create(sender, JOHN, Uuids.generate(), Uuids.generate(), InboxCategory.NOTIFICATION,
                hash, hash, 1000, null, host);
        assertTrue(notification.isWellFormed() && notification.verifySignature() && notification.isFromHost());

        InboxStamp mail = InboxStamp.create(sender, JOHN, Uuids.generate(), Uuids.generate(), InboxCategory.MESSAGE, hash, hash,
                1000, null, host);
        assertFalse(mail.isWellFormed());
    }

    @Test
    public void testReceipt()
    {
        SigningKeyPair host = SigningKeyPair.generate();
        UUID deliveryUuid = Uuids.generate();
        InboxReceipt receipt = InboxReceipt.create(JOHN, deliveryUuid, 1000, host);
        assertTrue(receipt.verifySignature());
        assertTrue(receipt.path().isEmpty());
        assertFalse(moved(receipt, CAROL, deliveryUuid, 1000).verifySignature());
        assertFalse(moved(receipt, JOHN, Uuids.generate(), 1000).verifySignature());
        assertFalse(moved(receipt, JOHN, deliveryUuid, 1001).verifySignature());
    }

    @Test
    public void testReceiptBatches()
    {
        SigningKeyPair host = SigningKeyPair.generate();
        for(int size : new int[]{1, 2, 5, 17})
        {
            List<InboxReceipt.Entry> entries = new java.util.ArrayList<>();
            for(int i = 0; i < size; i++)
            {
                entries.add(new InboxReceipt.Entry(i % 2 == 0 ? JOHN : CAROL, Uuids.generate(), 1000 + i));
            }

            List<InboxReceipt> receipts = InboxReceipt.createAll(entries, host);
            assertEquals(size, receipts.size());
            for(int i = 0; i < size; i++)
            {
                InboxReceipt receipt = receipts.get(i);
                assertTrue(receipt.verifySignature(), size + "/" + i);
                assertArrayEquals(receipts.getFirst().signature(), receipt.signature());
                assertFalse(moved(receipt, receipt.recipient().equals(JOHN) ? CAROL : JOHN, receipt.deliveryUuid(), receipt.received()).verifySignature());
                if(size > 1)
                {
                    // Another receipt's place, or a wrong path, does not prove this one
                    InboxReceipt other = receipts.get((i + 1) % size);
                    assertFalse(new InboxReceipt(receipt.recipient(), receipt.deliveryUuid(), receipt.received(), other.index(), size, receipt.root(),
                            receipt.path(), receipt.hostKey(), receipt.signature()).verifySignature());
                    assertFalse(new InboxReceipt(receipt.recipient(), receipt.deliveryUuid(), receipt.received(), receipt.index(), size, receipt.root(),
                            other.path().size() == receipt.path().size() && other.index() != receipt.index() ? other.path() : List.of(new byte[32]),
                            receipt.hostKey(), receipt.signature()).verifySignature());
                }
            }

            // A root signed for another size does not check
            InboxReceipt first = receipts.getFirst();
            assertFalse(new InboxReceipt(first.recipient(), first.deliveryUuid(), first.received(), first.index(), size + 1, first.root(), first.path(),
                    first.hostKey(), first.signature()).verifySignature());
        }
    }

    private static InboxReceipt moved(InboxReceipt receipt, PeerAddress recipient, UUID deliveryUuid, long received)
    {
        return new InboxReceipt(recipient, deliveryUuid, received, receipt.index(), receipt.size(), receipt.root(), receipt.path(), receipt.hostKey(),
                receipt.signature());
    }

    private static Message message()
    {
        UUID id = Uuids.generate();
        FileReference attachment = new FileReference(ALICE.toString(), UUID.randomUUID(), FileCryptography.generateKey(), "a.txt", "text/plain", 10, 262144, new byte[32]);
        return new Message(InboxMessageType.MAIL, id, id, ALICE, List.of(JOHN), null, null, "Hi", 1234, null, null,
                Codec.toMap(new MailContent("Hello")), Shareable.files(List.of(attachment)), null);
    }

    private static MessageSummary summary(Message message)
    {
        return new MessageSummary(message.type(), message.from(), message.subject(), message.time(), "Hello", message.attachments().size(),
                message.threadUuid(), message.messageUuid(), null, null);
    }
}
