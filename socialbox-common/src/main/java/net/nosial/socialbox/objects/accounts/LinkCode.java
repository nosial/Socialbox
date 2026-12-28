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

package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.classes.encoding.LpWriter;

import java.util.Arrays;
import java.util.UUID;

/**
 * The code a new install shows for a device of the account to scan. Written
 * {@code coffee.com?link=<base64url(mailbox || request_hash || secret)>}. Its secret never goes to a server.
 *
 * @param domain The home server's domain.
 * @param mailbox The mailbox that holds the request.
 * @param requestHash The hash of the request's bytes.
 * @param secret What only a device that scanned the code knows.
 */
public record LinkCode(String domain, UUID mailbox, byte[] requestHash, byte[] secret)
{
    private static final String SEPARATOR = "?link=";
    private static final int UUID_LENGTH = 16;

    /**
     * Parses a code.
     *
     * @param text The code.
     * @return The code.
     * @throws IllegalArgumentException If it is not a link code.
     */
    public static LinkCode parse(String text)
    {
        int at = text == null ? -1 : text.indexOf(SEPARATOR);
        byte[] value = at <= 0 ? null : Base64Url.decode(text.substring(at + SEPARATOR.length()));
        if(value == null || value.length != UUID_LENGTH + 2 * Cryptography.KEY_LENGTH || !Validate.domain(text.substring(0, at)))
        {
            throw new IllegalArgumentException("Not a link code");
        }

        return new LinkCode(text.substring(0, at), Uuids.of(Arrays.copyOf(value, UUID_LENGTH)), Arrays.copyOfRange(value, UUID_LENGTH, UUID_LENGTH +
                Cryptography.KEY_LENGTH), Arrays.copyOfRange(value, UUID_LENGTH + Cryptography.KEY_LENGTH, value.length));
    }

    /**
     * Returns the bytes an answer to this code is bound to.
     *
     * @param replyMailbox The mailbox the answer goes to.
     * @return The context of the seal.
     */
    public byte[] context(UUID replyMailbox)
    {
        return new LpWriter().uuid(replyMailbox).lp(this.secret).toByteArray();
    }

    @Override
    public String toString()
    {
        byte[] value = new byte[UUID_LENGTH + 2 * Cryptography.KEY_LENGTH];
        System.arraycopy(Uuids.bytes(this.mailbox), 0, value, 0, UUID_LENGTH);
        System.arraycopy(this.requestHash, 0, value, UUID_LENGTH, Cryptography.KEY_LENGTH);
        System.arraycopy(this.secret, 0, value, UUID_LENGTH + Cryptography.KEY_LENGTH, Cryptography.KEY_LENGTH);
        return this.domain + SEPARATOR + Base64Url.encode(value);
    }
}
