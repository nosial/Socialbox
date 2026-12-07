package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.shareables.Shareable;
import net.nosial.socialbox.objects.inbox.MailContent;
import net.nosial.socialbox.objects.inbox.Message;

import java.util.List;

/**
 * An opened message, with the entry, the verified message, and its attachments that may be fetched.
 *
 * @param entry The mailbox entry.
 * @param message The message.
 * @param mail The mail content for {@code inbox.mail}, null for other types.
 * @param attachments The files of {@code items}.
 * @param items What the message shares, checked to be well formed, with every file on the sender's own server (others
 *              are dropped, since a client fetches files only from the sender's domain).
 */
public record OpenedMessage(MailboxEntry entry, Message message, MailContent mail, List<FileReference> attachments, List<Shareable> items)
{
}
