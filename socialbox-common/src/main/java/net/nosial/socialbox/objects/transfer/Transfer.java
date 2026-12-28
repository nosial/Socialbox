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

package net.nosial.socialbox.objects.transfer;

import net.nosial.socialbox.enums.files.TransferMode;

/**
 * A data plane transfer. It is a ticket an RPC method issues, with which the session moves chunks over
 * {@code GET /data} or {@code PUT /data} on the same host, whichever transport its RPC uses. The ticket is a bearer
 * capability bound to the session, the resource and the mode; the server keeps only its hash and re-checks the session
 * and its access on every chunk. Chunks are sealed end to end, so the data plane adds no encryption of its own.
 *
 * @param ticket The 32 byte ticket, sent as {@code Socialbox-Ticket} (base64url).
 * @param mode What the ticket allows.
 * @param expires When the ticket expires (ms). A new one is asked for with the method that issued it.
 */
public record Transfer(byte[] ticket, TransferMode mode, long expires)
{
    /**
     * The length of a ticket.
     */
    public static final int TICKET_LENGTH = 32;
}
