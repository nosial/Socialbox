package net.nosial.socialbox.enums.p2p;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * How a direct call ended.
 */
public enum P2pCallOutcome implements NamedEnumInterface
{
    /**
     * A value this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * It was answered.
     */
    ANSWERED,

    /**
     * Nobody answered.
     */
    MISSED,

    /**
     * The peer declined it.
     */
    DECLINED,

    /**
     * The caller withdrew it.
     */
    CANCELLED,

    /**
     * It was answered but never connected.
     */
    FAILED
}
