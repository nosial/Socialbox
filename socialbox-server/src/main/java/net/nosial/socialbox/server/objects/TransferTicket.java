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

import net.nosial.socialbox.enums.files.TransferMode;

import java.util.UUID;

/**
 * A stored data plane ticket.
 *
 * @param id The ticket's identifier.
 * @param sealed The ticket, encrypted under the server's internal key. Requests prove it, so its hash would not be enough.
 * @param target The transfer target's name.
 * @param resource The resource of the target.
 * @param sessionUuid The session the ticket was issued to.
 * @param mode What the ticket allows.
 * @param expires When it expires (ms).
 */
public record TransferTicket(byte[] id, byte[] sealed, String target, String resource, UUID sessionUuid, TransferMode mode, long expires)
{

    /**
     * Returns whether the ticket has expired.
     *
     * @param now The current time (ms).
     * @return True if expired.
     */
    public boolean isExpired(long now)
    {
        return now >= this.expires;
    }
}
