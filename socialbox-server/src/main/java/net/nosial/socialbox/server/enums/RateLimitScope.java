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

public enum RateLimitScope
{
    /**
     * Each session has its own budget.
     */
    SESSION,

    /**
     * Each address, whether a local account or a remote user, shares one budget across all its sessions.
     * Anonymous sessions fall back to their network address. Servers (host sessions) relay for all of their users and
     * are only held to {@link #DOMAIN} limits.
     */
    ACCOUNT,

    /**
     * Each domain shares one budget across all its users and its host, so one domain cannot exhaust a resource for
     * everyone else. Local and anonymous sessions fall back to their account and network address.
     */
    DOMAIN,

    /**
     * Each network (IP) address has its own budget.
     */
    NETWORK
}
