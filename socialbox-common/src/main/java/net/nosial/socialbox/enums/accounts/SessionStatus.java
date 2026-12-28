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

package net.nosial.socialbox.enums.accounts;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum SessionStatus implements NamedEnumInterface
{
    /**
     * Added to the account log, not revoked and not expired.
     */
    ACTIVE,

    /**
     * Revoked by the account log; revocation is final.
     */
    REVOKED,

    /**
     * Added to the account log, but past its expiry.
     */
    EXPIRED,

    /**
     * Not in the account log.
     */
    NOT_FOUND
}
