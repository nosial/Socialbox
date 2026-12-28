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

package net.nosial.socialbox.classes.protocol;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.enums.EnvelopeType;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.objects.protocol.EnvelopeHeader;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

public final class HttpEnvelopes
{
    /**
     * Returns the HTTP headers of an envelope header.
     *
     * @param header The envelope header.
     * @return The header names and values, in a stable order.
     */
    public static Map<String, String> toHeaders(EnvelopeHeader header)
    {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(HttpHeader.VERSION.getName(), header.version());
        headers.put(HttpHeader.ENVELOPE.getName(), typeName(header.type()));
        headers.put(HttpHeader.SESSION.getName(), header.sessionUuid().toString());
        headers.put(HttpHeader.SEQUENCE.getName(), Long.toString(header.seq()));
        headers.put(HttpHeader.TIMESTAMP.getName(), Long.toString(header.time()));
        return headers;
    }

    /**
     * Rebuilds an envelope header from HTTP headers.
     *
     * @param headers Looks up a header value by name, returning null if absent.
     * @return The envelope header.
     * @throws SocialboxException If a header is missing or malformed.
     */
    public static EnvelopeHeader fromHeaders(Function<String, String> headers)
    {
        String version = require(headers, HttpHeader.VERSION);
        EnvelopeType type = parseType(require(headers, HttpHeader.ENVELOPE));

        try
        {
            UUID session = UUID.fromString(require(headers, HttpHeader.SESSION));
            long seq = Long.parseUnsignedLong(require(headers, HttpHeader.SEQUENCE));
            long time = Long.parseLong(require(headers, HttpHeader.TIMESTAMP));
            if(seq < 0)
            {
                throw new IllegalArgumentException("Sequence numbers must be below 2^63");
            }

            EnvelopeHeader header = new EnvelopeHeader(version, type, session, seq, time);
            header.encode();
            return header;
        }
        catch(IllegalArgumentException e)
        {
            throw new IllegalArgumentException("Malformed envelope headers", e);
        }
    }

    /**
     * Returns a required header value.
     *
     * @param headers The header lookup.
     * @param header The header.
     * @return The trimmed value.
     * @throws SocialboxException If the header is missing or empty.
     */
    private static String require(Function<String, String> headers, HttpHeader header)
    {
        String value = headers.apply(header.getName());
        if(value == null || value.isBlank())
        {
            throw new IllegalArgumentException("Missing header " + header.getName());
        }

        return value.strip();
    }

    /**
     * Returns the header value of an envelope type: its lower case name.
     *
     * @param type The envelope type.
     * @return The value, e.g. {@code messages}.
     */
    private static String typeName(EnvelopeType type)
    {
        return type.name().toLowerCase(Locale.ROOT);
    }

    /**
     * Parses the header value of an envelope type.
     *
     * @param value The value.
     * @return The envelope type.
     * @throws SocialboxException If no type has the value.
     */
    private static EnvelopeType parseType(String value)
    {
        for(EnvelopeType type : EnvelopeType.values())
        {
            if(typeName(type).equals(value))
            {
                return type;
            }
        }

        throw new IllegalArgumentException("Unknown envelope type " + value);
    }
}
