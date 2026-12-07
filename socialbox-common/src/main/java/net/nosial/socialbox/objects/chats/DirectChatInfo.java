package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * A direct chat registered on the account's own server, holding what the server needs to route it and nothing else.
 *
 * @param chatUuid The chat (16 bytes).
 * @param peer The other account.
 * @param created When it was registered (ms).
 */
public record DirectChatInfo(UUID chatUuid, PeerAddress peer, long created)
{
}
