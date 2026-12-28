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

package net.nosial.socialbox;

import java.nio.charset.StandardCharsets;

public final class Protocol
{
    /**
     * The protocol version carried in DNS records, hellos and envelope headers.
     */
    public static final String VERSION = "1.0";

    /**
     * The value of the "v" parameter of a Socialbox DNS TXT record.
     */
    public static final String DNS_VERSION = "sb";

    /**
     * The DNS name prefix under which the Socialbox TXT record of a domain is published.
     */
    public static final String DNS_PREFIX = "_socialbox.";

    /**
     * The preamble a raw TCP client sends right after connecting, used by the server to sniff the connection type.
     */
    public static final byte[] TCP_PREAMBLE = "SBX".getBytes(StandardCharsets.US_ASCII);

    /**
     * The HTTP path that is upgraded to a WebSocket connection.
     */
    public static final String WEBSOCKET_PATH = "/ws";

    /**
     * The WebSocket subprotocol negotiated by clients and servers.
     */
    public static final String WEBSOCKET_SUBPROTOCOL = "socialbox.sb";

    /**
     * The port of servers that use TLS when their DNS record names none: the standard HTTPS port, so an instance is
     * reached like any website, e.g. {@code https://socialbox.example.com/}.
     */
    public static final int HTTPS_PORT = 443;

    /**
     * The port of servers without TLS when their DNS record names none: the standard HTTP port.
     */
    public static final int HTTP_PORT = 80;

    /**
     * The content type of JSON bodies on the HTTP transport.
     */
    public static final String CONTENT_TYPE_JSON = "application/json";

    /**
     * The content type of a sealed envelope payload on the HTTP transport, whose header travels as
     * {@code Socialbox-*} HTTP headers.
     */
    public static final String CONTENT_TYPE_SEALED = "application/vnd.socialbox.sealed";

    /**
     * The username every server uses when it acts as a client of another server.
     */
    public static final String HOST_USERNAME = "host";

    /**
     * Returns whether a peer speaking another protocol version interoperates with this one; versions are
     * {@code major.minor}, and every minor of the same major interoperates both ways.
     *
     * @param version The other version.
     * @return True if the majors match.
     */
    public static boolean isCompatible(String version)
    {
        try
        {
            return parseVersion(version)[0] == parseVersion(VERSION)[0];
        }
        catch(IllegalArgumentException e)
        {
            return false;
        }
    }

    /**
     * Parses a "major.minor" protocol version into its two parts, each 0 to 255 (envelope headers carry them as one
     * byte each). Every version anywhere in the protocol is read with this.
     *
     * @param version The version, e.g. "1.0".
     * @return The major and minor version.
     * @throws IllegalArgumentException If the version is malformed or a part does not fit in a byte.
     */
    public static int[] parseVersion(String version)
    {
        // Parsed by hand, since it runs on every request: one to three ASCII digits, a dot, one to three ASCII digits
        int separator = version == null ? -1 : version.indexOf('.');
        int major = separator < 0 ? -1 : versionPart(version, 0, separator);
        int minor = separator < 0 ? -1 : versionPart(version, separator + 1, version.length());
        if(major < 0 || minor < 0)
        {
            throw new IllegalArgumentException(String.format("Invalid protocol version '%s'", version));
        }

        return new int[]{major, minor};
    }

    /**
     * Extracts and parses a numeric part of a version string between the specified indices.
     * The method validates that the substring contains only numeric characters, has a length
     * of 1 to 3 characters, and converts it to an integer, ensuring it fits within the range of 0 to 255.
     *
     * @param version The full version string to extract the part from.
     * @param from The starting index (inclusive) of the substring to parse.
     * @param to The ending index (exclusive) of the substring to parse.
     * @return The integer value of the parsed numeric part, or -1 if the substring is invalid or out of range.
     */
    private static int versionPart(String version, int from, int to)
    {
        if(to - from < 1 || to - from > 3)
        {
            return -1;
        }

        int value = 0;
        for(int i = from; i < to; i++)
        {
            char c = version.charAt(i);
            if(c < '0' || c > '9')
            {
                return -1;
            }

            value = value * 10 + (c - '0');
        }

        return value > 255 ? -1 : value;
    }
}
