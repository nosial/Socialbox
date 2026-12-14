package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.inbox.SharedCategory;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ReachPass;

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
 * @param pass The sender's contact pass for this recipient, with its grant, on the first message the sender writes to
 *             it, so the recipient can resolve the sender and reply; null otherwise.
 */
public record MessageSummary(InboxMessageType type, PeerAddress from, String subject, long time, String snippet, int attachments, UUID threadUuid,
                             UUID messageUuid, SharedCategory shared, ReachPass pass)
{
    /**
     * Returns this summary carrying a contact pass.
     *
     * @param pass The pass, null for none.
     * @return The summary.
     */
    public MessageSummary withPass(ReachPass pass)
    {
        return new MessageSummary(this.type, this.from, this.subject, this.time, this.snippet, this.attachments, this.threadUuid, this.messageUuid,
                this.shared, pass);
    }
}
