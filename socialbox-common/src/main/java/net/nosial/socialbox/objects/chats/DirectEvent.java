package net.nosial.socialbox.objects.chats;

/**
 * What a direct chat envelope seals: one signed message and its content.
 *
 * @param message The signed message ({@code chat} is {@code direct:<hex chat id>}).
 * @param content Its content, null for deletions and read markers.
 */
public record DirectEvent(ChatMessage message, ChatContent content)
{
}
