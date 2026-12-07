package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * One direct chat envelope handed from the sender's server to the recipient's server with chatsDeliver. The
 * recipient's server stores it only if the recipient registered the chat with this sender.
 *
 * @param recipient The recipient, an account of the receiving server.
 * @param sender The sender, an account of the delivering server.
 * @param envelope The sealed envelope.
 */
public record DirectDelivery(PeerAddress recipient, PeerAddress sender, ChatEnvelope envelope)
{
}
