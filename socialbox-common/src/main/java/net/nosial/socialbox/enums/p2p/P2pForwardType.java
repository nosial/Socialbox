package net.nosial.socialbox.enums.p2p;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum P2pForwardType implements NamedEnumInterface
{
    /**
     * A value this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Asks for a stream.
     */
    SUBSCRIBE,

    /**
     * Serves the stream.
     */
    ACCEPT,

    /**
     * Has no room, and names the devices that forward the stream.
     */
    FULL,

    /**
     * Stops serving or receiving the stream.
     */
    CANCEL
}
