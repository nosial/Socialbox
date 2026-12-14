package net.nosial.socialbox.server.enums;

import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum AccountStatus implements NamedEnumInterface
{
    /**
     * Registration started but hasn't been completed yet
     */
    PENDING,

    /**
     * Registered account -- Good standing.
     */
    ACTIVE,

    /**
     * Disabled by the server, cannot create sessions
     */
    DISABLED,

    /**
     * Moved to another domain. The log stays served, the username is never registered again and no session signs in.
     */
    MOVED;

    /**
     * Returns the standing status of the account, an indicator based off the internal account status
     *
     * @return The StandingStatus state derived from the AccountStatus
     */
    public StandingStatus toStandingStatus()
    {
        return switch(this)
        {
            case PENDING -> StandingStatus.NOT_FOUND;
            case ACTIVE -> StandingStatus.ACTIVE;
            case DISABLED -> StandingStatus.DISABLED;
            case MOVED -> StandingStatus.NOT_FOUND;
        };
    }
}
