package net.nosial.socialbox.client.objects.contacts;

import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * A blocked account as the account's devices know it, kept as one record of the sealed {@code core.blocks} collection,
 * named by the address. The server holds only the tag, signed and chained in the account's block list.
 *
 * @param address The blocked account.
 * @param tag Its tag under the account's block salt.
 * @param blocked When it was blocked (ms).
 */
public record BlockedPeer(PeerAddress address, byte[] tag, long blocked)
{
}
