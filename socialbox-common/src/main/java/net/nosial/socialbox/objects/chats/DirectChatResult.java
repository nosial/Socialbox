package net.nosial.socialbox.objects.chats;

import java.util.UUID;

/**
 * The outcome of one envelope handed to another server with chatsDeliver.
 *
 * @param eventUuid The envelope's event.
 * @param delivered Whether the recipient's server stored it (or already had it).
 * @param error The error code when refused, 0 otherwise.
 * @param message The error's description, may be null.
 */
public record DirectChatResult(UUID eventUuid, boolean delivered, int error, String message)
{
}
