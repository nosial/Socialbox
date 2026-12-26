package net.nosial.socialbox.enums.inbox;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum AliasRole implements NamedEnumInterface
{
    /**
     * A role of a newer protocol minor; left out.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Whom the message is from on the other network; the signed sender relays it.
     */
    FROM,

    /**
     * A recipient on the other network.
     */
    TO,

    /**
     * A copied recipient on the other network.
     */
    CC;
}
