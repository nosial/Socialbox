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

public enum HttpHeader implements NamedEnumInterface
{
    /**
     * The protocol version of the envelope, e.g. {@code 1.0}.
     */
    VERSION("Socialbox-Version"),

    /**
     * The envelope type by its wire name: {@code request}, {@code response}, {@code event} or {@code finish}.
     */
    ENVELOPE("Socialbox-Envelope"),

    /**
     * The session identifier.
     */
    SESSION("Socialbox-Session"),

    /**
     * The sequence number of the envelope in its direction.
     */
    SEQUENCE("Socialbox-Sequence"),

    /**
     * The mode of a request to {@code /}: {@code rpc}, {@code data} or {@code proxy}.
     */
    MODE("Socialbox-Mode"),

    /**
     * How long, in milliseconds, an RPC request may wait for the session's pushes when nothing waits yet.
     */
    WAIT("Socialbox-Wait"),

    /**
     * The mode a proxied request to {@code /} has at the target, as {@code Socialbox-Mode} names the proxy itself.
     */
    PROXY_MODE("Socialbox-Proxy-Mode"),

    /**
     * When the envelope was sealed, in milliseconds.
     */
    TIMESTAMP("Socialbox-Timestamp"),

    /**
     * The numeric error code of a request that failed outside a sealed response.
     */
    ERROR("Socialbox-Error"),

    /**
     * The standard header telling a rate limited client how many seconds to wait.
     */
    RETRY_AFTER("Retry-After"),

    /**
     * The standard content type header.
     */
    CONTENT_TYPE("Content-Type"),

    /**
     * The identifier of the transfer ticket of a data plane request (base64url). The ticket itself is never sent.
     */
    TICKET("Socialbox-Ticket"),

    /**
     * The number of a data plane request, which the server takes once for its ticket.
     */
    REQUEST("Socialbox-Request"),

    /**
     * The hash of an uploaded chunk (base64url).
     */
    BODY_HASH("Socialbox-Body-Hash"),

    /**
     * The proof that a data plane request comes from the holder of its ticket (base64url).
     */
    PROOF("Socialbox-Proof"),

    /**
     * The chunk index of a data plane request.
     */
    CHUNK("Socialbox-Chunk"),

    /**
     * The identifier of the proxy ticket a tunneled request travels with (proxy).
     */
    PROXY_TICKET("Socialbox-Proxy-Ticket"),

    /**
     * The number of a tunneled request, which the home server takes once for its ticket (proxy).
     */
    PROXY_REQUEST("Socialbox-Proxy-Request"),

    /**
     * The hash of a tunneled request's body (proxy).
     */
    PROXY_BODY_HASH("Socialbox-Proxy-Body-Hash"),

    /**
     * The proof that a tunneled request comes from the holder of its ticket (proxy).
     */
    PROXY_PROOF("Socialbox-Proxy-Proof"),

    /**
     * The target server's path a tunneled request is for (proxy).
     */
    PROXY_PATH("Socialbox-Proxy-Path"),

    /**
     * A peer server's attestation that it forwards the request for one of its users
     */
    PEER("Socialbox-Peer");

    private final String name;

    HttpHeader(String name)
    {
        this.name = name;
    }

    /**
     * Returns the header name.
     *
     * @return The header name.
     */
    @Override
    public String getName()
    {
        return this.name;
    }

    /**
     * Returns whether a header is one of the protocol's own: its name starts with {@code Socialbox-} (any case).
     *
     * @param name The header name.
     * @return True for the protocol's headers.
     */
    public static boolean isProtocolHeader(String name)
    {
        return name != null && name.regionMatches(true, 0, "Socialbox-", 0, "Socialbox-".length());
    }
}
