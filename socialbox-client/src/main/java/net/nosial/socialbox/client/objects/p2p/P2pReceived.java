package net.nosial.socialbox.client.objects.p2p;

import net.nosial.socialbox.objects.p2p.P2pEnvelope;
import net.nosial.socialbox.objects.p2p.P2pSignal;

/**
 * A call signal that opened and checked out. Its signature verified, its signer was a session of its
 * sender by the sender's account log, it named the scope and call it arrived in, it was current, and it was not seen
 * before.
 *
 * @param envelope The envelope it arrived in.
 * @param signal The signal.
 */
public record P2pReceived(P2pEnvelope envelope, P2pSignal signal)
{
}
