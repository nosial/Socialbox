package net.nosial.socialbox.enums;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum PresenceStatus implements NamedEnumInterface
{
    /**
     * Available.
     */
    ONLINE,

    /**
     * Not available, or hiding.
     */
    OFFLINE,

    /**
     * Away for now.
     */
    AWAY,

    /**
     * Available but not to be disturbed.
     */
    BUSY
}
