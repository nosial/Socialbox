package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * The receipt a recipient's server signs with its host key when it accepts a delivery, in the form below.
 * <pre>
 *     inbox-receipt(a host key of the recipient's domain) = {recipient: str, delivery_uuid: bytes, received: int}
 * </pre>
 * The sender checks it against the recipient's domain, so its own server cannot claim a delivery that never happened.
 *
 * @param recipient The recipient.
 * @param deliveryUuid The delivery.
 * @param received When it was accepted (ms).
 * @param hostKey The host key that signed it.
 * @param signature The signature.
 */
public record InboxReceipt(PeerAddress recipient, UUID deliveryUuid, long received, TypedKey hostKey, byte[] signature) implements SignedInterface
{
    /**
     * Creates a signed receipt.
     *
     * @param recipient The recipient.
     * @param deliveryUuid The delivery.
     * @param received When it was accepted (ms).
     * @param hostKeyPair The host key pair.
     * @return The receipt.
     */
    public static InboxReceipt create(PeerAddress recipient, UUID deliveryUuid, long received, SigningKeyPair hostKeyPair)
    {
        InboxReceipt unsigned = new InboxReceipt(recipient, deliveryUuid, received, hostKeyPair.publicKey(), new byte[0]);
        return new InboxReceipt(recipient, deliveryUuid, received, hostKeyPair.publicKey(), hostKeyPair.sign(unsigned.tbs()));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.INBOX_RECEIPT)
                .str(this.recipient == null ? null : this.recipient.toString())
                .uuid(this.deliveryUuid)
                .integer(this.received)
                .key(this.hostKey)
                .toByteArray();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isWellFormed()
    {
        return this.recipient != null && Uuids.isValid(this.deliveryUuid);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public TypedKey signer()
    {
        return this.hostKey;
    }
}
