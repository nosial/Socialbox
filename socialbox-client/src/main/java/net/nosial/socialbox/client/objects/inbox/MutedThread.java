package net.nosial.socialbox.client.objects.inbox;

import java.util.UUID;

import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * A notification thread the account unsubscribed from, a record of the sealed {@code inbox.mutes} collection named
 * by the thread id in hexadecimal. Every session drops new notifications of the thread on arrival, whatever the sender
 * does with the request to stop.
 *
 * @param threadUuid The thread (16 bytes).
 * @param sender Who sends it ({@code host@domain} or a bot).
 * @param muted When (ms).
 */
public record MutedThread(UUID threadUuid, PeerAddress sender, long muted)
{
}
