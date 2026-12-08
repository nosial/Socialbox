package net.nosial.socialbox.objects.chats;

/**
 * A forwarded message, carrying the original signed message and its content so whoever reads the forward can check who
 * wrote it and that it was not altered.
 *
 * @param chat Where it was written (a group's address, or {@code direct} for a direct chat, which is not named).
 * @param original The original signed message.
 * @param content The original content.
 */
public record ChatForward(String chat, ChatMessage original, ChatContent content)
{
}
