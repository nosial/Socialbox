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

public enum FrameType implements CodedEnumInterface
{
    /**
     * Client hello, MessagePack payload.
     */
    HELLO(0x01),

    /**
     * Server hello, MessagePack payload.
     */
    HELLO_REPLY(0x02),

    /**
     * An encrypted envelope, binary payload.
     */
    ENVELOPE(0x03),

    /**
     * An unauthenticated transport error, MessagePack payload {@code {code, message, ref}}.
     */
    ERROR(0x04),

    /**
     * Keep-alive request, empty payload.
     */
    PING(0x05),

    /**
     * Keep-alive response, empty payload.
     */
    PONG(0x06),

    /**
     * Server information request, empty payload.
     */
    INFO(0x07),

    /**
     * SignedInterface server information, MessagePack payload.
     */
    INFO_REPLY(0x08);

    private final int code;

    FrameType(int code)
    {
        this.code = code;
    }

    /**
     * Returns the frame type byte.
     *
     * @return The frame type byte.
     */
    @Override
    public int getCode()
    {
        return this.code;
    }
}
