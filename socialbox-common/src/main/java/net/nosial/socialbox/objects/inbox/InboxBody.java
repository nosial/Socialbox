package net.nosial.socialbox.objects.inbox;

import java.util.UUID;

/**
 * The sealed body of a mailbox item.
 *
 * @param itemUuid The item.
 * @param body The sealed body.
 */
public record InboxBody(UUID itemUuid, byte[] body)
{
}
