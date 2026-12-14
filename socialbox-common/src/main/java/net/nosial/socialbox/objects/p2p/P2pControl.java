package net.nosial.socialbox.objects.p2p;

import net.nosial.socialbox.enums.p2p.P2pControlType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * A moderator's action on a group call's participant.
 *
 * @param type What it does.
 * @param target The participant's account.
 * @param targetKey One device of the participant, null for all of them.
 * @param volume The volume everyone hears the participant at, in percent, for {@code volume}.
 */
public record P2pControl(P2pControlType type, PeerAddress target, TypedKey targetKey, int volume)
{
    public static final int MAX_VOLUME = 200;

    /**
     * Returns whether the control names a known action, a target, and a volume within bounds.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.type != null && this.type != P2pControlType.UNKNOWN && this.target != null && !this.target.isHost() &&
                this.volume >= 0 && this.volume <= MAX_VOLUME;
    }
}
