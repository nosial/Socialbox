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

package net.nosial.socialbox.objects.server;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.exceptions.SocialboxException;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import net.nosial.socialbox.objects.cryptography.TypedKey;

public record HostKey(TypedKey key, long expires)
{
    /**
     * Parses a host key from its DNS form.
     *
     * @param value The value, e.g. "ml-dsa-65:abc/1798761600" or "ml-dsa-65:abc" (never expires).
     * @return The host key.
     * @throws SocialboxException If the key is malformed.
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static HostKey parse(String value)
    {
        int separator = value.lastIndexOf('/');
        if(separator < 0)
        {
            return new HostKey(TypedKey.parse(value.trim()), 0);
        }

        try
        {
            return new HostKey(TypedKey.parse(value.substring(0, separator).trim()), Long.parseLong(value.substring(separator + 1).trim()));
        }
        catch(NumberFormatException e)
        {
            throw new CryptographyException("Invalid host key expiry", e);
        }
    }

    /**
     * Returns whether the key has expired.
     *
     * @param nowMillis The current time in milliseconds.
     * @return True if expired.
     */
    public boolean isExpired(long nowMillis)
    {
        return this.expires != 0 && this.expires * 1000L <= nowMillis;
    }

    /**
     * Returns the DNS form of the host key.
     *
     * @return The host key string.
     */
    @JsonValue
    @Override
    public String toString()
    {
        return this.key + "/" + this.expires;
    }
}
