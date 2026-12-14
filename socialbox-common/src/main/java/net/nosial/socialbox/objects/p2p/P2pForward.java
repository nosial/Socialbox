package net.nosial.socialbox.objects.p2p;

import net.nosial.socialbox.enums.p2p.P2pForwardType;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * A step of asking for a forwarded stream.
 *
 * @param type The step.
 * @param senderKey The device whose stream it is about.
 * @param forwarders With {@code full}, the devices that forward the stream now.
 */
public record P2pForward(P2pForwardType type, TypedKey senderKey, List<TypedKey> forwarders)
{
    public static final int MAX_FORWARDERS = 64;

    /**
     * Normalizes the list.
     */
    public P2pForward
    {
        forwarders = forwarders == null ? List.of() : List.copyOf(forwarders);
    }

    /**
     * Returns whether the step is known, names a stream, and lists at most {@value #MAX_FORWARDERS} forwarders.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.type != null && this.type != P2pForwardType.UNKNOWN && this.senderKey != null && this.forwarders.size() <= MAX_FORWARDERS;
    }
}
