package net.nosial.socialbox.enums.p2p;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum P2pPolicy implements NamedEnumInterface
{
    /**
     * A value this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Every participant.
     */
    EVERYONE,

    /**
     * The owner and administrators.
     */
    ADMINS,

    /**
     * Nobody.
     */
    OFF
}
