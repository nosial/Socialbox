package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * The outcome of one delivery, as returned by inboxSend and inboxDeliver, listed by inboxListDeliveries, and carried by
 * {@code inbox.delivery} events.
 *
 * @param deliveryUuid The delivery.
 * @param recipient The recipient.
 * @param status The state.
 * @param error The error code of a failed (or, while queued, the last failed) attempt, 0 if none.
 * @param message A description of the error, null if none.
 * @param receipt The recipient server's signed receipt, once delivered.
 * @param updated When the state last changed (ms).
 */
public record DeliveryResult(UUID deliveryUuid, PeerAddress recipient, DeliveryStatus status, int error, String message, InboxReceipt receipt, long updated)
{
}
