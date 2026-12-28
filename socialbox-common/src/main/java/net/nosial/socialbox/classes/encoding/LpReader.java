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

package net.nosial.socialbox.classes.encoding;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public final class LpReader
{
    private final ByteBuffer buffer;

    /**
     * Creates a reader over the given bytes.
     *
     * @param data The bytes to read.
     */
    public LpReader(byte[] data)
    {
        this.buffer = ByteBuffer.wrap(data);
    }

    /**
     * Reads a length-prefixed byte string.
     *
     * @return The bytes read.
     * @throws IllegalArgumentException If the data is truncated.
     */
    public byte[] lp()
    {
        if(this.buffer.remaining() < 4)
        {
            throw new IllegalArgumentException("Truncated length prefix");
        }

        int length = this.buffer.getInt();
        if(length < 0 || length > this.buffer.remaining())
        {
            throw new IllegalArgumentException("Invalid length prefix");
        }

        byte[] value = new byte[length];
        this.buffer.get(value);
        return value;
    }

    /**
     * Reads a length-prefixed UTF-8 string.
     *
     * @return The string read.
     */
    public String str()
    {
        return new String(this.lp(), StandardCharsets.UTF_8);
    }

    /**
     * Reads a length-prefixed 64-bit integer.
     *
     * @return The integer read.
     */
    public long integer()
    {
        byte[] value = this.lp();
        if(value.length != 8)
        {
            throw new IllegalArgumentException("Invalid integer length");
        }

        return ByteBuffer.wrap(value).getLong();
    }

    /**
     * Returns whether there is unread data left.
     *
     * @return True if data remains.
     */
    public boolean hasRemaining()
    {
        return this.buffer.hasRemaining();
    }
}