package net.nosial.socialbox.enums.p2p;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum P2pControlType implements NamedEnumInterface
{
    /**
     * A value this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Stops the participant's microphone, camera and screen for everyone.
     */
    MUTE,

    /**
     * Lifts a mute.
     */
    UNMUTE,

    /**
     * Sets how loud everyone hears the participant.
     */
    VOLUME,

    /**
     * Takes the participant's devices out of the call.
     */
    REMOVE
}
