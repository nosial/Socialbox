package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SealedKey;

import java.util.UUID;

/**
 * One message sealed for one recipient, as servers carry and store it. Everything a server can see is here, and none
 * of it says who sent the message or what it holds beyond its coarse category. Every recipient, Bcc recipients and the
 * sender's own copy included, gets its own delivery with its own random {@code delivery_uuid} and message key, so
 * servers cannot link the copies of one message.
 *
 * @param deliveryUuid 32 random bytes; servers use it to deduplicate.
 * @param recipient The recipient.
 * @param generation The root secret generation of the recipient's encryption key it is sealed to.
 * @param key The sealed message key.
 * @param summary The sealed summary and the sender's stamp.
 * @param body The sealed message.
 * @param category The category of message, which the recipient's server applies the account's incoming settings to; signed in the
 *             stamp and checked against the sealed type by the recipient.
 * @param bot Whether the sender is a bot, in the clear so the recipient\'s server applies the account\'s bot setting;
 *            the sender\'s server checks it against the sender, and the recipient checks it against the signed stamp.
 */
public record Delivery(UUID deliveryUuid, PeerAddress recipient, long generation, SealedKey key, byte[] summary, byte[] body, InboxCategory category, boolean bot)
{

    /**
     * The length of a sealed message key: the 32 byte key and the AEAD tag.
     */
    public static final int SEALED_KEY_LENGTH = Cryptography.KEY_LENGTH +
            Cryptography.TAG_LENGTH;

    /**
     * Returns the number of bytes the delivery occupies, as counted against quotas.
     *
     * @return The size.
     */
    public long size()
    {
        return (this.summary == null ? 0 : this.summary.length) + (this.body == null ? 0 : this.body.length) + SEALED_KEY_LENGTH +
                Algorithm.X25519_MLKEM768.getOutputLength() + 64;
    }
}
