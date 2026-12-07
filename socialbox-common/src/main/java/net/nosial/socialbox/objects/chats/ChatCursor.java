package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.objects.addresses.ChatAddress;

/**
 * Where a reader of a public group chat stands.
 *
 * @param chat The chat.
 * @param after The position after which to read.
 */
public record ChatCursor(ChatAddress chat, long after)
{
}
