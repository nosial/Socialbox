package net.nosial.socialbox.enums.inbox;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum Importance implements NamedEnumInterface
{
    /**
     * A value of a newer protocol minor; shown as normal.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    LOW,

    NORMAL,

    HIGH
}
