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

package net.nosial.socialbox.objects.protocol;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;

public record SessionKeys(byte[] clientToServer, byte[] serverToClient)
{
    /**
     * Derives the session keys.
     *
     * @param transcript The transcript hash.
     * @param sharedSecret The ephemeral key agreement result.
     * @return The session keys.
     */
    public static SessionKeys derive(byte[] transcript, byte[] sharedSecret)
    {
        byte[] prk = Cryptography.hkdfExtract(transcript, sharedSecret);
        return new SessionKeys(
                Cryptography.hkdfExpand(prk, LpWriter.label(DomainLabel.SESSION_CLIENT_TO_SERVER).toByteArray(), Cryptography.KEY_LENGTH),
                Cryptography.hkdfExpand(prk, LpWriter.label(DomainLabel.SESSION_SERVER_TO_CLIENT).toByteArray(), Cryptography.KEY_LENGTH));
    }
}
