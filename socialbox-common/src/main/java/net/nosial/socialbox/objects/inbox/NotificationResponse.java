package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.Uuids;

import java.util.UUID;

/**
 * The content of an {@code inbox.response} message, the answer to a bot's notification. It names which action the
 * recipient chose, or {@link #UNSUBSCRIBE} to stop the notification's thread. Hosts take no responses; their threads
 * are muted with {@code notificationsMute} on their own server instead.
 *
 * @param messageUuid The notification answered (16 bytes).
 * @param threadUuid Its thread (16 bytes).
 * @param action The chosen action's identifier, or {@link #UNSUBSCRIBE}.
 */
public record NotificationResponse(UUID messageUuid, UUID threadUuid, String action)
{
    public static final String UNSUBSCRIBE = "unsubscribe";

    /**
     * Returns whether the response is well formed.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return Uuids.isValid(this.messageUuid) && Uuids.isValid(this.threadUuid) && Validate.text(this.action, NotificationAction.MAX_ID);
    }
}
