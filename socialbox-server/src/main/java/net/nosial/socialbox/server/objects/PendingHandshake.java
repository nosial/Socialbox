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

package net.nosial.socialbox.server.objects;

import net.nosial.socialbox.objects.protocol.ClientFinish;
import net.nosial.socialbox.objects.protocol.SessionKeys;

import java.net.InetAddress;
import java.util.UUID;

/**
 * A handshake waiting for the client's finish. Pending handshakes only live in memory; nothing is stored before the
 * client proved possession of its identity key.
 *
 * @param sessionUuid The session identifier.
 * @param transcript The transcript hash.
 * @param keys The derived session keys.
 * @param remote The client's network address, null if unknown.
 * @param finish Who the client is, null until its finish was opened.
 */
public record PendingHandshake(UUID sessionUuid, byte[] transcript, SessionKeys keys, InetAddress remote, ClientFinish finish)
{
    /**
     * Returns this handshake with the client's finish.
     *
     * @param finish The finish.
     * @return The handshake.
     */
    public PendingHandshake finished(ClientFinish finish)
    {
        return new PendingHandshake(this.sessionUuid, this.transcript, this.keys, this.remote, finish);
    }
}
