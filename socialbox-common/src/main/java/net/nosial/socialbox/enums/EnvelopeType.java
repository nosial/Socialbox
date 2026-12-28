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

import net.nosial.socialbox.interfaces.CodedEnumInterface;

public enum EnvelopeType implements CodedEnumInterface
{
    /**
     * Cap'n Proto RPC messages, in either direction. A client's are signed by the session identity.
     */
    MESSAGES(1),

    /**
     * The client's handshake finish, proving possession of the identity key.
     */
    FINISH(2);

    private final int code;

    EnvelopeType(int code)
    {
        this.code = code;
    }

    /**
     * Returns the type byte.
     *
     * @return The type byte.
     */
    @Override
    public int getCode()
    {
        return this.code;
    }
}
