package net.nosial.socialbox.enums.p2p;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum P2pMediaType implements NamedEnumInterface
{
    /**
     * A value this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * A microphone.
     */
    AUDIO,

    /**
     * A camera.
     */
    VIDEO,

    /**
     * A shared screen.
     */
    SCREEN,

    /**
     * A data channel.
     */
    DATA
}
