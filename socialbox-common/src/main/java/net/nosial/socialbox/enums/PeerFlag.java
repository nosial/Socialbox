package net.nosial.socialbox.enums;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum PeerFlag implements NamedEnumInterface
{
    /**
     * An administrator of the account's home server, set from the server's configuration (management function set).
     */
    ADMINISTRATOR,

    /**
     * A server moderator.
     */
    MODERATOR,

    /**
     * A verified account, set by its home server's administrators.
     */
    VERIFIED,

    /**
     * A bot account.
     */
    BOT
}
