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

package net.nosial.socialbox.client.enums;

public enum PortableStatus
{
    /**
     * Every author's current log vouches for what the file holds.
     */
    CONFIRMED,

    /**
     * The file checks out by the logs it carries, and nothing newer could be had for at least one author, whose server did not
     * answer or whose account is gone.
     */
    OFFLINE,

    /**
     * An author's current log does not vouch for a session that signed, most likely because it was revoked.
     */
    REVOKED,

    /**
     * An author's server shows a log that contradicts the one in the file, and no recovery explains it.
     */
    FORKED
}
