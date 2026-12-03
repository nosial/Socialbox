package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.inbox.SharedCategory;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * The small part of a message a mailbox lists without loading bodies, sealed with the stamp in every delivery.
 *
 * @param type The message type.
 * @param from The sender.
 * @param subject The subject, may be null.
 * @param time When it was sent (ms), equal to the stamp's time.
 * @param snippet The start of the text, may be null.
 * @param attachments The number of attachments.
 * @param threadUuid The thread the message belongs to (16 bytes), the message id of its first message.
 * @param messageUuid The message (16 bytes).
 * @param shared What the message mainly shares (its first shareable), so clients file it under Shared before
 *               opening the body; null if it shares nothing.
 */
public record MessageSummary(InboxMessageType type, PeerAddress from, String subject, long time, String snippet, int attachments, UUID threadUuid,
                             UUID messageUuid, SharedCategory shared)
{
}
