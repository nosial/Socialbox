package net.nosial.socialbox.enums.spaces;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * How accounts become members of a space (a board or a group chat).
 */
public enum SpaceJoin implements NamedEnumInterface
{
    /**
     * Only invited accounts join (unknown values count as this).
     */
    @JsonEnumDefaultValue
    INVITE,

    /**
     * Anyone may join.
     */
    OPEN
}
