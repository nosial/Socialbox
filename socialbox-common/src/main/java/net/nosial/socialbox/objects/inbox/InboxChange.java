package net.nosial.socialbox.objects.inbox;

import java.util.UUID;

/**
 * A change of the mailbox, the data of {@code inbox.received} and {@code inbox.removed} events.
 *
 * @param itemUuid The item.
 * @param modseq Its new position in the mailbox's change sequence.
 */
public record InboxChange(UUID itemUuid, long modseq)
{
}
