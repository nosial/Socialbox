package net.nosial.socialbox.client.objects.p2p;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.p2p.P2pCallSettings;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A scope's group call as this device checked it. Every join, setting and control in it was signed by a
 * session of its account and allowed by the scope's governance, whatever the origin said.
 *
 * @param scope The scope.
 * @param callUuid The call.
 * @param started When the origin saw it start (ms).
 * @param settings The current settings.
 * @param participants The devices in it.
 * @param muted The accounts a moderator muted.
 * @param volumes The volume a moderator set per account, in percent.
 * @param removed The accounts a moderator removed, whose devices nobody connects to.
 */
public record P2pCallView(String scope, UUID callUuid, long started, P2pCallSettings settings, List<P2pParticipant> participants,
                          Set<PeerAddress> muted, Map<PeerAddress, Integer> volumes, Set<PeerAddress> removed)
{
}
