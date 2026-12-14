package net.nosial.socialbox.enums.p2p;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum P2pEnvelopeType implements NamedEnumInterface
{
    /**
     * A value this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * A ring of a direct call.
     */
    RING,

    /**
     * A join of a group call.
     */
    JOIN,

    /**
     * A heartbeat of a group call.
     */
    HEARTBEAT,

    /**
     * A leave of a group call.
     */
    LEAVE,

    /**
     * A group call's new settings.
     */
    SETTINGS,

    /**
     * A moderator's control of a group call.
     */
    CONTROL,

    /**
     * Any other signal.
     */
    SIGNAL
}
