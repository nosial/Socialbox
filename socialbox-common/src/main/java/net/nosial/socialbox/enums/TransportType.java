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

public enum TransportType implements NamedEnumInterface
{
    /**
     * Raw TCP with length prefixed frames, MessagePack bodies. Supports events and streaming.
     */
    TCP("tcp", Encoding.MSGPACK, true),

    /**
     * WebSocket binary frames, MessagePack bodies. Supports events and streaming.
     */
    WEBSOCKET("ws", Encoding.MSGPACK, true),

    /**
     * HTTP request/response, JSON bodies. Does not support events or streaming methods.
     */
    HTTP("http", Encoding.JSON, false),

    /**
     * The HTTP transport carried over HTTP/3 (QUIC) on the same port number over UDP. Its requests, headers and rules are
     * those of {@link #HTTP}, and each request is a stream of its own, so none waits behind another.
     */
    HTTP3("h3", Encoding.JSON, false);

    private final String name;
    private final Encoding encoding;
    private final boolean streaming;

    TransportType(String name, Encoding encoding, boolean streaming)
    {
        this.name = name;
        this.encoding = encoding;
        this.streaming = streaming;
    }

    /**
     * Returns the transport name as used in DNS records and server information.
     *
     * @return The transport name.
     */
    @Override
    public String getName()
    {
        return this.name;
    }

    /**
     * Returns the body encoding of the transport.
     *
     * @return The encoding.
     */
    public Encoding getEncoding()
    {
        return this.encoding;
    }

    /**
     * Returns whether the transport keeps a connection open and can carry server pushed events.
     *
     * @return True for streaming transports.
     */
    public boolean isStreaming()
    {
        return this.streaming;
    }
}
