package net.nosial.socialbox.client.objects.p2p;

import net.nosial.socialbox.enums.p2p.P2pMediaType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.p2p.P2pCapacity;

import java.util.List;
import java.util.UUID;

/**
 * A device in a group call, as its own signed join says.
 *
 * @param account The account.
 * @param deviceKey The device's session key, which signs its signals and which directed signals name.
 * @param callKey The device's call key, which directed signals are sealed to.
 * @param route The device's session at the origin, which routes directed signals to it.
 * @param media The media it said it sends.
 * @param capacity What it sends and forwards.
 */
public record P2pParticipant(PeerAddress account, TypedKey deviceKey, TypedKey callKey, UUID route, List<P2pMediaType> media, P2pCapacity capacity)
{
}
