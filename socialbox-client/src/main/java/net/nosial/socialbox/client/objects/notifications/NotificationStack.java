package net.nosial.socialbox.client.objects.notifications;

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;
import java.util.List;

/**
 * The notifications of one thread of one sender, newest first. This is how clients show notifications, so a busy
 * discussion is one stack rather than many messages.
 *
 * @param threadUuid The thread (16 bytes).
 * @param sender The sender.
 * @param entries The notifications, newest first.
 * @param muted Whether the account unsubscribed from the thread.
 */
public record NotificationStack(UUID threadUuid, PeerAddress sender, List<NotificationEntry> entries, boolean muted)
{
    /**
     * Returns the newest notification, which the stack shows.
     *
     * @return The newest notification.
     */
    public NotificationEntry latest()
    {
        return this.entries.getFirst();
    }

    /**
     * Returns how many notifications of the stack are unread.
     *
     * @return The count.
     */
    public long unread()
    {
        return this.entries.stream().filter(entry -> !entry.read()).count();
    }

    /**
     * Returns the stack's key, made of sender and thread.
     *
     * @return The key.
     */
    public String key()
    {
        return this.sender + "/" + this.threadUuid;
    }
}
