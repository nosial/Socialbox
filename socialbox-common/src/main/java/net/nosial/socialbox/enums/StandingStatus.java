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

package net.nosial.socialbox.enums;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum StandingStatus implements NamedEnumInterface
{
    /**
     * The account is active
     */
    ACTIVE,

    /**
     * The account is disabled
     */
    DISABLED,

    /**
     * The account wasn't found in the server
     */
    NOT_FOUND,

    /**
     * The account is active, but the session key the standing was asked for is not served any more: it was not used
     * within the server's session lifetime
     */
    SESSION_EXPIRED
}
