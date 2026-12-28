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

import java.util.Base64;

public final class Base64Url
{
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private Base64Url()
    {
    }

    /**
     * Encodes the given bytes as base64url without padding.
     *
     * @param data The bytes to encode.
     * @return The encoded string.
     */
    public static String encode(byte[] data)
    {
        return ENCODER.encodeToString(data);
    }

    /**
     * Decodes a canonical base64url string: no padding, only the URL-safe alphabet, and unused trailing bits set to
     * zero. Every value therefore has exactly one accepted encoding, as in libsodium's
     * {@code sodium_base642bin(..., sodium_base64_VARIANT_URLSAFE_NO_PADDING)}.
     *
     * @param data The string to decode.
     * @return The decoded bytes.
     * @throws IllegalArgumentException If the string is not canonical base64url.
     */
    public static byte[] decode(String data)
    {
        if(data == null)
        {
            throw new IllegalArgumentException("Base64url data cannot be null");
        }

        if(data.indexOf('=') >= 0)
        {
            throw new IllegalArgumentException("Base64url data must not be padded");
        }

        byte[] decoded = DECODER.decode(data);
        if(!ENCODER.encodeToString(decoded).equals(data))
        {
            throw new IllegalArgumentException("Base64url data is not canonical");
        }

        return decoded;
    }
}
