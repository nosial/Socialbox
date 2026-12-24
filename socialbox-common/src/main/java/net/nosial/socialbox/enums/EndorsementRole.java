package net.nosial.socialbox.enums;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum EndorsementRole implements NamedEnumInterface
{
    /**
     * The key follows the one that signed the endorsement. Only this moves a pin.
     */
    SUCCESSOR,

    /**
     * The domain still vouches for what the key signed until it was replaced. Nothing new is accepted from it.
     */
    FORMER
}
