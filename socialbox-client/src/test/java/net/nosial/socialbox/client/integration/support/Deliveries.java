package net.nosial.socialbox.client.integration.support;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SealCryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.InboxStamp;

import java.util.UUID;

public final class Deliveries
{
    /**
     * Seals already encoded summary and message bytes with a given stamp.
     *
     * @param recipient The recipient.
     * @param encryptionKey The recipient's encryption key.
     * @param generation Its generation.
     * @param deliveryUuid The delivery id.
     * @param summary The encoded summary.
     * @param body The encoded message.
     * @param stamp The stamp to put inside.
     * @return The delivery.
     */
    public static Delivery forge(PeerAddress recipient, TypedKey encryptionKey, int generation, UUID deliveryUuid, byte[] summary, byte[] body, InboxStamp stamp)
    {
        byte[] messageKey = Cryptography.randomBytes(32);
        SealedKey key = SealCryptography.seal(DomainLabel.INBOX_KEY, new LpWriter().str(recipient.toString()).uuid(deliveryUuid).integer(generation).toByteArray(),
                recipient, encryptionKey, messageKey);
        byte[] sealedSummary = Cryptography.seal(messageKey, SyncCryptography.pad(new LpWriter().lp(summary).lp(Codec.encode(Encoding.MSGPACK, stamp))
                .toByteArray()), LpWriter.label(DomainLabel.INBOX_SUMMARY).uuid(deliveryUuid).toByteArray());
        byte[] sealedBody = Cryptography.seal(messageKey, SyncCryptography.pad(body), LpWriter.label(DomainLabel.INBOX_BODY).uuid(deliveryUuid).toByteArray());
        return new Delivery(deliveryUuid, recipient, generation, key, sealedSummary, sealedBody, stamp == null || stamp.category() == null ?
                InboxCategory.MESSAGE : stamp.category(), false);
    }
}
