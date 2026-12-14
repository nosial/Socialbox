package net.nosial.socialbox.objects.p2p;

import java.util.List;
import java.util.UUID;

/**
 * A scope's current group call. A public scope's envelopes carry their signals in the clear, checked
 * by the origin and again by every reader. A private scope's envelopes are sealed, and members open and check them.
 *
 * @param scope The scope.
 * @param callUuid The call.
 * @param started When the origin saw it start (ms).
 * @param settings The envelopes holding the call's settings, newest first. In a public scope that is the one current
 *                 envelope. In a private scope it is each session's latest settings signal, followed by the join that
 *                 started the call, since the origin cannot tell which of them the space's rules allow.
 * @param participants Each device's latest join.
 * @param controls The call's controls, oldest first.
 */
public record P2pCall(String scope, UUID callUuid, long started, List<P2pEnvelope> settings, List<P2pEnvelope> participants, List<P2pEnvelope> controls)
{
    /**
     * Normalizes the lists.
     */
    public P2pCall
    {
        settings = settings == null ? List.of() : List.copyOf(settings);
        participants = participants == null ? List.of() : List.copyOf(participants);
        controls = controls == null ? List.of() : List.copyOf(controls);
    }
}
