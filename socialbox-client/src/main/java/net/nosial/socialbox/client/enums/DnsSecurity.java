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

public enum DnsSecurity
{
    /**
     * Signed all the way from the DNS root.
     */
    SIGNED,

    /**
     * The domain, or one above it, is not signed, which the signed zone above that proves.
     */
    UNSIGNED,

    /**
     * Nothing can be said, because the network's DNS server leaves signatures out or did not answer in time.
     */
    UNCHECKED,

    /**
     *  The domain is signed and this answer is not what it signed, so somebody changed it or the domain is misconfigured.
     */
    BOGUS
}
