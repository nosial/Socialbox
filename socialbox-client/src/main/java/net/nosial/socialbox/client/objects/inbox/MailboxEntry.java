package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.objects.inbox.InboxStamp;
import net.nosial.socialbox.objects.inbox.MessageSummary;

/**
 * A mailbox item as this client sees it: the server's item, its opened summary and stamp, and how it verified.
 *
 * @param item The server's item.
 * @param summary The opened summary, null if it did not open.
 * @param stamp The sender's stamp, null if it did not open.
 * @param messageKey The message key, null if it did not open.
 * @param verification How it verified.
 */
public record MailboxEntry(InboxItem item, MessageSummary summary, InboxStamp stamp, byte[] messageKey, MessageVerification verification)
{
    /**
     * Returns the name of the item's state record: the hexadecimal delivery id.
     *
     * @return The name.
     */
    public String stateName()
    {
        return String.valueOf(this.item.deliveryUuid());
    }
}
