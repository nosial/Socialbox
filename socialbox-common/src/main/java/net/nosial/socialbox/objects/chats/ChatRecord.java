package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.interfaces.SpaceRecordInterface;

/**
 * What one sealed record of a private group chat holds: one signed log entry, or one signed message with its content.
 *
 * @param entry A log entry, may be null.
 * @param message A message, may be null.
 * @param content The message's content, may be null.
 */
public record ChatRecord(ChatEntry entry, ChatMessage message, ChatContent content) implements SpaceRecordInterface
{
}
