/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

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
