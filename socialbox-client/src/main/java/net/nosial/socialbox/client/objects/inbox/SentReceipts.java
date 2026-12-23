package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The read receipts of a sent message that asked for them, a record of the sealed {@code inbox.receipts} collection
 * named by the message id, so every session shows who read it. The sender writes it before sending, so no receipt
 * arrives before it.
 *
 * @param messageUuid The message.
 * @param sent When it was sent (ms); no receipt says it was read before.
 * @param recipients Everyone it was sent to except the sender, the only accounts whose receipts count.
 * @param read When each recipient read it (ms), by address.
 */
public record SentReceipts(UUID messageUuid, long sent, List<PeerAddress> recipients, Map<String, Long> read)
{
    /**
     * Normalizes the collections.
     */
    public SentReceipts
    {
        recipients = recipients == null ? List.of() : List.copyOf(recipients);
        read = read == null ? Map.of() : Map.copyOf(read);
    }
}
