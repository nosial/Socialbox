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

package net.nosial.socialbox.enums.management;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

public enum ManagementPermission implements NamedEnumInterface
{
    /**
     * A permission of a newer protocol minor.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Look at, disable, delete and correct the server's accounts and bots.
     */
    ACCOUNTS,

    /**
     * List the spaces the server hosts and withhold content.
     */
    CONTENT,

    /**
     * Block accounts and domains of other servers.
     */
    BLOCKS,

    /**
     * Receive and handle reports.
     */
    REPORTS,

    /**
     * Create invitations where administrators may, without the limits of other accounts, and end those of anyone.
     */
    INVITATIONS,

    /**
     * Look at the server's state, open and close registration, accept new host keys of other domains and announce.
     */
    SERVER,

    /**
     * Promote and demote administrators.
     */
    PROMOTE;

    /**
     * Every permission there is.
     */
    public static final Set<ManagementPermission> ALL = Collections.unmodifiableSet(EnumSet.complementOf(EnumSet.of(UNKNOWN)));
}
