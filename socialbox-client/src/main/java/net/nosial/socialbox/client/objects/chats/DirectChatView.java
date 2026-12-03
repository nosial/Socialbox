package net.nosial.socialbox.client.objects.chats;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.DirectChat;

import java.util.UUID;
import java.util.List;
import java.util.Map;

/**
 * A direct chat as this device holds it: the chat, its messages folded (oldest first), and the message each
 * participant read last.
 *
 * @param chat The chat.
 * @param messages The messages.
 * @param read The read markers by account.
 */
public record DirectChatView(DirectChat chat, List<ChatMessageView> messages, Map<PeerAddress, UUID> read)
{
}
