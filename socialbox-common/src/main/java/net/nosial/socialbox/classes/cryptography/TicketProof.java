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

package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;

import java.util.Arrays;

public final class TicketProof
{
    public static final int ID_LENGTH = 16;
    private static final byte[] EMPTY_HASH = Cryptography.hash(new byte[0]);

    /**
     * Returns the identifier of a ticket.
     *
     * @param ticket The ticket.
     * @return The 16 byte identifier.
     */
    public static byte[] id(byte[] ticket)
    {
        return Arrays.copyOf(Cryptography.hash(LpWriter.label(DomainLabel.TICKET_ID).lp(ticket).toByteArray()), ID_LENGTH);
    }

    /**
     * Returns the hash of a request without a body.
     *
     * @return The hash of nothing.
     */
    public static byte[] emptyHash()
    {
        return EMPTY_HASH.clone();
    }

    /**
     * Computes the proof of a request.
     *
     * @param ticket The ticket.
     * @param method The HTTP method.
     * @param mode The mode, empty for none.
     * @param path The path.
     * @param number The number of the request, from 1.
     * @param chunk The chunk index, 0 for a tunneled request.
     * @param range The {@code Range} header as sent, null or empty for none.
     * @param length The body's length.
     * @param bodyHash The body's hash.
     * @return The 32 byte proof.
     */
    public static byte[] compute(byte[] ticket, String method, String mode, String path, long number, long chunk, String range, long length, byte[] bodyHash)
    {
        return Cryptography.hmac(ticket, LpWriter.label(DomainLabel.TICKET_REQUEST).str(method).str(mode == null ? "" : mode).str(path).integer(number).integer(chunk)
                .str(range == null ? "" : range).integer(length).lp(bodyHash).toByteArray());
    }
}
