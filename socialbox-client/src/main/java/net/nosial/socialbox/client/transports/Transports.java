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

package net.nosial.socialbox.client.transports;

import net.nosial.socialbox.client.interfaces.TransportInterface;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;

public final class Transports
{
    /**
     * Opens a transport to an endpoint.
     *
     * @param type The transport type.
     * @param endpoint The endpoint, as {@code DnsRecord.getEndpoint(type)} returns it.
     * @return The open transport.
     * @throws SocialboxException If the transport cannot be opened.
     */
    public static TransportInterface open(TransportType type, String endpoint)
    {
        return switch(type)
        {
            case TCP -> new TcpTransport(endpoint);
            case WEBSOCKET -> new WebSocketTransport(endpoint);
            case HTTP -> new HttpTransport(endpoint);
            case HTTP3 -> new HttpTransport(endpoint, null, TransportType.HTTP3);
        };
    }
}
