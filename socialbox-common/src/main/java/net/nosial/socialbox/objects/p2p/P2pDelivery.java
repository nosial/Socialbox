package net.nosial.socialbox.objects.p2p;

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * A direct chat's envelope handed from the sender's server to the recipient's server with {@code p2pDeliverSignals}
 *
 * @param sender The sending account, of the delivering domain.
 * @param recipient The receiving account, of the receiving server.
 * @param chatUuid The direct chat.
 * @param envelope The envelope.
 */
public record P2pDelivery(PeerAddress sender, PeerAddress recipient, UUID chatUuid, P2pEnvelope envelope)
{
    public static final int MAX_PER_CALL = 256;
}
