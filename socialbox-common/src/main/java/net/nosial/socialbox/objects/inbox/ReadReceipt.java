package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.classes.Uuids;

import java.util.UUID;

/**
 * The content of an {@code inbox.receipt} message, which tells the sender of mail that asked for one that a recipient
 * read it. A client sends one only when its user agrees.
 *
 * @param messageUuid The message read.
 * @param read When it was read (ms).
 */
public record ReadReceipt(UUID messageUuid, long read)
{
    /**
     * Returns whether the receipt is well formed.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return Uuids.isValid(this.messageUuid) && this.read > 0;
    }
}
