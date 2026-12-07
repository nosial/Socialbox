package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.objects.inbox.DeliveryResult;

import java.util.UUID;
import java.util.List;

/**
 * The outcome of sending a message.
 *
 * @param messageUuid The message.
 * @param sentDeliveryUuid The delivery of the sender's own copy.
 * @param results The outcome of every delivery to a recipient (deliveries to other domains are queued at first).
 */
public record SendResult(UUID messageUuid, UUID sentDeliveryUuid, List<DeliveryResult> results)
{
}
